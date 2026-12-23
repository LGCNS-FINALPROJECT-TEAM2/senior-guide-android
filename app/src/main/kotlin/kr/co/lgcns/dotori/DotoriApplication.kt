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

    fun serviceChanged(reader: SafeRailReader?, timer: RetryTimer? = null) {
        closeGuide()
        connected = reader != null
        tracker = reader?.let {
            RailScreenTracker({ connected && activeSource != null }, it::readScreen, requireNotNull(timer)) { screen ->
                railScreen = screen
            }
        }
    }

    fun screenChanged(packageName: CharSequence?, windowId: Int) = tracker?.changed(packageName, windowId)

    fun routeScrollEvent(owner: CharSequence?, window: Int, scrolled: Boolean, content: Boolean) =
        tracker?.routeScrollEvent(owner, window, scrolled, content) == true

    fun scheduleRefresh(update: () -> Unit) = tracker?.scheduleRefresh(update)

    // 3.5.1.3 calls this once after the server-directed gesture. No network work here.
    fun observeServerScroll(expected: RailFrame, snapshotId: String, result: (ScrollOutcome) -> Unit) =
        tracker?.observeServerScroll(expected, snapshotId, result) == true

    fun windowChanged(id: Int, boundsChanged: Boolean, removed: Boolean, activeWindow: () -> Int?) =
        tracker?.windowChanged(id, boundsChanged, removed, activeWindow)

    // Engine handoff point. Starting the UI alone must never open a network session.
    fun startGuide(source: GuideSource): Boolean =
        connected && runtime.dispatch(source) { event, finish ->
            complete = finish
            activeSource = event
        }

    fun closeGuide() {
        tracker?.clear()
        complete?.invoke()
        complete = null
        activeSource = null
    }
}
