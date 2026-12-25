package kr.co.lgcns.dotori

import android.app.Application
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
import kr.co.lgcns.dotori.guide.input.InputMode
import kr.co.lgcns.dotori.guide.input.InputSession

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

    open fun bookingEvent(owner: CharSequence?, window: Int) {}
    open fun suspendBooking() {}
    open val bookingWindow: Int? get() = null

    protected var guideService: android.accessibilityservice.AccessibilityService? = null
        private set

    protected var railReader: SafeRailReader? = null
        private set
    protected open fun stable(targets: kr.co.lgcns.dotori.perception.resolver.RailTargets?) {}
    open val receivesGuideTaps = false
    open fun tap(bounds: android.graphics.Rect) {}

    protected open fun moving(value: Boolean) {}
    protected val currentSwapBounds get() = tracker?.keepClear.orEmpty()
    protected val latestHome: RailFrame? get() = tracker?.latestHome

    fun serviceChanged(
        reader: SafeRailReader?, service: android.accessibilityservice.AccessibilityService? = null,
        timer: RetryTimer? = null,
    ) {
        closeGuide()
        railReader = reader
        guideService = service
        connected = reader != null
        tracker = reader?.let {
            RailScreenTracker({ connected && activeSource != null }, it::readScreen, requireNotNull(timer)) { screen ->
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
        }

    /**
     * 안내 중 토리 버튼을 누르면 306 열기 요청이 여기로 온다(3.2.1.1).
     * 306 화면(3.2.1.3)은 이 값이 늘어나는 것을 보고 메뉴를 연다. 안내 중이 아니면 받지 않는다.
     */
    var menuRequests by mutableStateOf(0)
        private set

    open fun requestMenu(): Boolean {
        if (!GuideMenu.accepts(connected, activeSource)) return false
        menuRequests += 1
        return true
    }

    /**
     * 말하기 · 글자 입력으로 받은 목표 문장이 여기로 온다(3.2.1.2). 안내가 시작된 뒤 요청마다 한 번만 받는다.
     * Debug에서만 사용자가 연결을 설정하고 전송한다. 안내를 닫으면 문장을 지운다.
     */
    var goal by mutableStateOf<Goal?>(null)
        private set

    /** 202 · 203 입력 단계. Activity가 다시 만들어져도 남도록 여기에 둔다. */
    val input = InputSession()

    fun submitGoal(text: String, mode: InputMode): Boolean {
        if (!connected || activeSource == null || goal != null) return false
        goal = Goal(text, mode)
        return true
    }

    open fun closeGuide() {
        tracker?.clear()
        tracker?.setGuideWaiting(false)
        complete?.invoke()
        complete = null
        activeSource = null
        goal = null
        input.clear()
    }

    data class Goal(val text: String, val mode: InputMode)
}
