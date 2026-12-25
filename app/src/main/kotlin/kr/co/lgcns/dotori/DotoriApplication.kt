package kr.co.lgcns.dotori

import android.app.Application
import androidx.core.content.edit
import androidx.compose.runtime.mutableIntStateOf
import kr.co.lgcns.dotori.perception.privacy.RailFrame
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kr.co.lgcns.dotori.data.remote.GuideTransport
import kr.co.lgcns.dotori.guide.input.InputMode
import kr.co.lgcns.dotori.guide.input.InputSession
import kr.co.lgcns.dotori.guide.input.InputStep
import kr.co.lgcns.dotori.guide.menu.GuideEffect
import kr.co.lgcns.dotori.guide.menu.GuideMenuSession
import kr.co.lgcns.dotori.guide.menu.MenuEngineLink

/** Process scope: a recreated Activity and the service share a single entry point. */
internal open class DotoriApplication : Application() {
    val runtime = GuideRuntime()
    val transport by lazy { GuideTransport { connection() } }
    protected open fun connection(): GuideTransport.Connection? = null

    var connected by mutableStateOf(false)
        private set
    var activeSource by mutableStateOf<GuideSource?>(null)
        private set
    var interrupted by mutableStateOf(false)
        private set
    var protecting by mutableStateOf(false)
        private set
    val canReadScreen get() = connected && activeSource != null && !interrupted
    private var complete: (() -> Unit)? = null
    // Identity changes even when a new request uses the same entry point.
    val guideIdentity: Any? get() = complete.takeIf { connected && activeSource != null }

    private var tracker: RailScreenTracker? = null
    var railScreen by mutableStateOf(RailScreen.NONE)
        private set

    fun readCurrentHome(): RailFrame? = tracker?.readHome()
    val trackedRailWindow: Int? get() = tracker?.trackedWindow

    fun showCurrentBubble(expected: RailFrame, show: () -> Unit, hide: () -> Unit): Boolean =
        tracker?.showBubble(expected, show, hide) ?: false

    fun resolveCurrentTarget(target: C1Target, expected: RailFrame): Position =
        tracker?.resolve(target, expected) ?: Position.Hold.STALE

    fun showCurrentHighlight(
        target: C1Target, expected: RailFrame, show: (Position.Highlight) -> Unit, hide: () -> Unit,
    ): Position = tracker?.showHighlight(target, expected, show, hide) ?: Position.Hold.STALE

    private var createMenu: (() -> GuideMenuSession)? = null
    var menu: GuideMenuSession? = null
        private set
    var menuAction: MenuEngineLink<*>? = null
    private val preferences by lazy { getSharedPreferences("guide", MODE_PRIVATE) }
    var soundOn by mutableStateOf(false)
        private set

    override fun onCreate() {
        super.onCreate()
        soundOn = preferences.getBoolean("sound", false)
    }

    fun changeSound(enabled: Boolean) {
        soundOn = enabled
        if (!enabled) menu?.silence()
        preferences.edit { putBoolean("sound", enabled) }
    }

    fun serviceChanged(reader: SafeRailReader?, factory: (() -> GuideMenuSession)? = null) {
        closeGuide()
        createMenu = factory
        connected = reader != null
        tracker = reader?.let {
            RailScreenTracker({ canReadScreen }, it::readScreen) { screen ->
                railScreen = screen
            }
        }
    }

    fun screenChanged(packageName: CharSequence?, windowId: Int) = tracker?.changed(packageName, windowId)

    fun windowChanged(id: Int, boundsChanged: Boolean, removed: Boolean, activeWindow: () -> Int?) =
        tracker?.windowChanged(id, boundsChanged, removed, activeWindow)

    // Engine handoff point. Starting the UI alone must never open a network session.
    fun startGuide(source: GuideSource): Boolean =
        connected && runtime.dispatch(source) { event, finish ->
            complete = finish
            activeSource = event
            menu = createMenu?.invoke()
            menu?.stepChanged("202", getString(R.string.text_hint))
        }

    /** 202에서 마이크가 재생 음성을 다시 듣지 않도록 입력부터 글자로 전환한다. */
    var cancelListening: (() -> Unit)? = null
    var menuRequests by mutableIntStateOf(0)
        private set

    fun requestMenu(): Boolean {
        if (!GuideMenu.accepts(connected, activeSource)) return false
        if (input.step is InputStep.Listen) {
            cancelListening?.invoke()
            input.moveTo(input.flow.chooseTyping())
            menu?.stepChanged("203", getString(R.string.menu_input_help))
        }
        if (menu?.open() != true) return false
        menuRequests += 1
        return true
    }

    fun handleMenu(effect: GuideEffect) {
        when (effect) {
            GuideEffect.Interrupted -> {
                interrupted = true
                cancelListening?.invoke()
                tracker?.clear()
            }
            GuideEffect.Resumed -> interrupted = false
            is GuideEffect.Waiting -> {
                protecting = true
                cancelListening?.invoke()
                tracker?.clear()
            }
            GuideEffect.WaitingOver -> protecting = false
            else -> Unit
        }
        val handler = menuAction
        if (handler != null) handler(effect)
        else if (effect is GuideEffect.OpenExplain) menu?.explainCurrent()
        else if (effect == GuideEffect.OpenEdit) {
            goal = null
            input.flow.begin(false, false)
            input.moveTo(input.flow.chooseTyping())
            menu?.stepChanged("203", getString(R.string.menu_input_help))
            MainActivity.openFromTori(this)
        }
        if (effect == GuideEffect.Closed) closeGuide()
    }

    /**
     * 말하기 · 글자 입력으로 받은 목표 문장이 여기로 온다(3.2.1.2). 안내가 시작된 뒤 요청마다 한 번만 받는다.
     * 서버 intent 전송은 아직 잇지 않았다(일반 앱에는 연결 설정 [connection]이 없다). 안내를 닫으면 문장을 지운다.
     */
    var goal by mutableStateOf<Goal?>(null)
        private set

    /** 202 · 203 입력 단계. Activity가 다시 만들어져도 남도록 여기에 둔다. */
    val input = InputSession()

    fun submitGoal(text: String, mode: InputMode): Boolean {
        if (!canReadScreen || menu?.waiting == true || goal != null) return false
        goal = Goal(text, mode)
        menu?.stepChanged("request", getString(R.string.guide_ready))
        return true
    }

    fun closeGuide() {
        menu?.dispose()
        menu = null
        menuAction = null
        cancelListening?.invoke()
        tracker?.clear()
        complete?.invoke()
        complete = null
        activeSource = null
        interrupted = false
        protecting = false
        goal = null
        input.clear()
    }

    data class Goal(val text: String, val mode: InputMode)
}
