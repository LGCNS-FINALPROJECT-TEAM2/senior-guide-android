package kr.co.lgcns.dotori

import android.app.Application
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

/** Process scope: a recreated Activity and the service share a single entry point. */
internal open class DotoriApplication : Application() {
    val runtime = GuideRuntime()
    val transport by lazy { GuideTransport { connection() } }
    protected open fun connection(): GuideTransport.Connection? = null

    var connected by mutableStateOf(false)
        private set
    var activeSource by mutableStateOf<GuideSource?>(null)
        private set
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

    protected var guideService: android.accessibilityservice.AccessibilityService? = null
        private set

    fun serviceChanged(reader: SafeRailReader?, service: android.accessibilityservice.AccessibilityService? = null) {
        closeGuide()
        guideService = service
        connected = reader != null
        tracker = reader?.let {
            RailScreenTracker({ connected && activeSource != null }, it::readScreen) { screen ->
                railScreen = screen
            }
        }
    }

    fun screenChanged(packageName: CharSequence?, windowId: Int): (() -> Unit)? {
        if (packageName?.toString() == kr.co.lgcns.dotori.perception.privacy.PrivacyGuard.RAIL &&
            samePendingHome(windowId)) return null
        onScreenInvalidated()
        return tracker?.changed(packageName, windowId, ::onHomeReady)
    }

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
        }

    /**
     * 안내 중 토리 버튼을 누르면 306 열기 요청이 여기로 온다(3.2.1.1).
     * 306 화면(3.2.1.3)은 이 값이 늘어나는 것을 보고 메뉴를 연다. 안내 중이 아니면 받지 않는다.
     */
    var menuRequests by mutableStateOf(0)
        private set

    fun requestMenu(): Boolean {
        if (!GuideMenu.accepts(connected, activeSource)) return false
        menuRequests += 1
        return true
    }

    open fun closeGuide() {
        tracker?.clear()
        complete?.invoke()
        complete = null
        activeSource = null
    }
}
