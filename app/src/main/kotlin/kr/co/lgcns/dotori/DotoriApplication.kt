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
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.scroll.ScrollOutcome
import kr.co.lgcns.dotori.perception.scroll.ScrollFrame
import kr.co.lgcns.dotori.guide.engine.ContinuousGuide
import kr.co.lgcns.dotori.guide.engine.ScrollRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kr.co.lgcns.dotori.data.remote.GuideTransport
import kr.co.lgcns.dotori.data.remote.BaeminTestClicks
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

    // Call on the main thread for the active request only. Resume on a validated new guide.
    fun setGuideWaiting(waiting: Boolean) {
        tracker?.setGuideWaiting(waiting)
    }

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

    open fun bookingEvent(owner: CharSequence?, window: Int) {}

    /** 접근성 서비스 연결 · 해제 시각을 debug에서 기록한다(서비스 재생성 진단, 12/29 석주님 요청). 기본은 아무 일도 안 한다. */
    open fun serviceLifecycle(event: String, service: Any) {}
    open fun suspendBooking() {}
    open val bookingWindow: Int? get() = null

    protected var guideService: android.accessibilityservice.AccessibilityService? = null
        private set

    protected var railReader: SafeRailReader? = null
        private set
    protected open fun stable(targets: kr.co.lgcns.dotori.perception.resolver.RailTargets?) {}
    open val receivesGuideTaps = false
    open val baeminTestClicks: BaeminTestClicks? get() = null
    open fun tap(bounds: android.graphics.Rect) {}

    protected open fun moving(value: Boolean) {}
    protected val currentSwapBounds get() = tracker?.keepClear.orEmpty()
    protected val latestHome: RailFrame? get() = tracker?.latestHome

    fun serviceChanged(
        reader: SafeRailReader?, service: android.accessibilityservice.AccessibilityService? = null,
        timer: RetryTimer? = null,
        factory: (() -> GuideMenuSession)? = null,
    ) {
        closeGuide()
        createMenu = factory
        railReader = reader
        guideService = service
        connected = reader != null
        tracker = reader?.let {
            RailScreenTracker({ canReadScreen && !protecting }, it::readScreen, requireNotNull(timer)) { screen ->
                railScreen = screen
            }.also { tracker ->
                tracker.onStable = ::stable
                tracker.onMoving = ::moving
            }
        }
    }

    fun screenChanged(packageName: CharSequence?, windowId: Int): (() -> Unit)? {
        if (packageName?.toString() == kr.co.lgcns.dotori.perception.privacy.PrivacyGuard.RAIL &&
            samePendingHome(windowId)) return null
        onScreenInvalidated()
        return tracker?.changed(packageName, windowId, ::onHomeReady)
    }

    open fun routeScrollEvent(owner: CharSequence?, window: Int, scrolled: Boolean, content: Boolean) =
        tracker?.routeScrollEvent(owner, window, scrolled, content) == true

    fun scheduleRefresh(update: () -> Unit) = tracker?.scheduleRefresh(update)

    internal open fun localHomeContent(owner: CharSequence?, window: Int, activeWindow: Int?) = false

    internal open fun localHomeBounds(window: Int, activeWindow: Int?) = false

    internal open fun railProtectionEvent() = false

    /** 배민을 안내하는 동안 true. 이때 화면 변경은 아래 네 함수로만 전한다. */
    internal open val guidesBaemin = false
    internal open fun baeminWindowChanged() {}
    internal open fun baeminChanged() {}
    internal open fun baeminScrolled() {}
    internal open fun baeminClicked() {}

    protected fun refreshHomeContent(window: Int) = tracker?.refreshHomeContent(window, ::onHomeReady) == true

    // 3.5.1.3 calls this once after the server-directed gesture. No network work here.
    fun observeServerScroll(expected: RailFrame, snapshotId: String, result: (ScrollOutcome) -> Unit) =
        tracker?.observeServerScroll(expected, snapshotId, result) == true

    fun readScrollList(): ScrollFrame? = tracker?.readScrollList()

    // For USER orders the accessibility service starts the timer on the first real scroll.
    // When a gesture has already been executed, measure even if no event arrived.
    fun observeServerScroll(
        expected: ScrollFrame, snapshotId: String, requestId: String,
        guide: ContinuousGuide, waitForGesture: Boolean, onRequest: (ScrollRequest) -> Unit,
    ) = tracker?.observeServerScroll(expected, snapshotId, requestId, guide, waitForGesture, onRequest) == true

    fun windowChanged(id: Int, boundsChanged: Boolean, removed: Boolean, activeWindow: () -> Int?): (() -> Unit)? {
        if (boundsChanged && !removed && id == trackedRailWindow && samePendingHome(id)) return null
        onScreenInvalidated()
        return tracker?.windowChanged(id, boundsChanged, removed, ::onHomeReady, activeWindow)
    }

    protected open fun samePendingHome(window: Int) = false
    protected open fun onScreenInvalidated() {}
    protected open fun onHomeReady(frame: RailFrame) {}
    @androidx.compose.runtime.Composable
    open fun GuideControls() {}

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

    open fun requestMenu(): Boolean {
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
            if (canEditRequest) {
                goal = null
                input.flow.begin(false, false)
                input.moveTo(input.flow.chooseTyping())
                menu?.stepChanged("203", getString(R.string.menu_input_help))
            }
            MainActivity.openFromTori(this)
        }
        onMenuEffect(effect)
        if (effect == GuideEffect.Closed) closeGuide()
    }

    /** 메뉴의 「수정하기」로 말하기 · 글자 입력을 다시 열어도 되는지. 되묻기 한도에 닿으면 후보 버튼만 받는다. */
    protected open val canEditRequest: Boolean get() = true

    protected open fun onMenuEffect(effect: GuideEffect) {}

    /**
     * 말하기 · 글자 입력으로 받은 목표 문장이 여기로 온다(3.2.1.2). 안내가 시작된 뒤 요청마다 한 번만 받는다.
     * Debug에서만 사용자가 연결을 설정하고 전송한다. 안내를 닫으면 문장을 지운다.
     */
    var goal by mutableStateOf<Goal?>(null)
        private set

    /** 202 · 203 입력 단계. Activity가 다시 만들어져도 남도록 여기에 둔다. */
    val input = InputSession()

    open fun submitGoal(text: String, mode: InputMode): Boolean {
        if (!canReadScreen || menu?.waiting == true || goal != null) return false
        goal = Goal(text, mode)
        menu?.stepChanged("request", getString(R.string.guide_ready))
        return true
    }

    protected fun reopenVoiceInput() {
        cancelListening?.invoke()
        goal = null
        val micGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val next = input.flow.begin(micGranted, kr.co.lgcns.dotori.interaction.voice.SpeechInput(this).isAvailable())
        input.moveTo(next)
        if (next is InputStep.Listen) menu?.stepChanged("202", getString(R.string.text_hint))
        else menu?.stepChanged("203", getString(R.string.menu_input_help))
    }

    open fun closeGuide() {
        menu?.dispose()
        menu = null
        menuAction = null
        cancelListening?.invoke()
        tracker?.clear()
        tracker?.setGuideWaiting(false)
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
