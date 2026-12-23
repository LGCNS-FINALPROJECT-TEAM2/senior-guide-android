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
        onScreenInvalidated()
        return tracker?.changed(packageName, windowId, ::onHomeReady)
    }

    fun windowChanged(id: Int, boundsChanged: Boolean, removed: Boolean, activeWindow: () -> Int?): (() -> Unit)? {
        onScreenInvalidated()
        return tracker?.windowChanged(id, boundsChanged, removed, ::onHomeReady, activeWindow)
    }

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

    open fun closeGuide() {
        tracker?.clear()
        complete?.invoke()
        complete = null
        activeSource = null
    }
}
