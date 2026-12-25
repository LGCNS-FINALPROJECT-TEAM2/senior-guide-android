package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.RailFrame
import kr.co.lgcns.dotori.perception.privacy.homeFrame
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.guidePosition

internal enum class RailScreen { NONE, HOME, STATION }

/** Main thread only. A window ID can survive navigation, so invalidate before scheduling a read. */
internal class RailScreenTracker(
    private val active: () -> Boolean,
    private val read: () -> RailTargets?,
    private val publish: (RailScreen) -> Unit,
) {
    var onStable: (RailTargets?) -> Unit = {}
    private var current: RailFrame? = null
    private var railWindow: Int? = null
    private var generation = 0L
    private var dismiss: (() -> Unit)? = null
    val trackedWindow: Int? get() = current?.window ?: railWindow

    private fun invalidateDisplay() {
        val remove = dismiss
        dismiss = null
        remove?.invoke()
    }

    fun clear() {
        railWindow = null
        invalidateFrame()
    }

    private fun invalidateFrame() {
        generation++
        current = null
        invalidateDisplay()
        publish(RailScreen.NONE)
    }

    fun changed(
        packageName: CharSequence?, windowId: Int = -1, onHome: (RailFrame) -> Unit = {},
    ): (() -> Unit)? {
        clear()
        if (!active() || packageName?.toString() != PrivacyGuard.RAIL) return null
        railWindow = windowId.takeIf { it >= 0 }
        return pendingRead(onHome)
    }

    // Android can report the final window bounds without an app package.
    // Never use such an event to establish a new owner or reuse an old frame.
    fun windowChanged(
        id: Int, boundsChanged: Boolean, removed: Boolean,
        onHome: (RailFrame) -> Unit = {}, activeWindow: () -> Int?,
    ): (() -> Unit)? {
        invalidateFrame()
        if (!active() || removed && id == railWindow) {
            railWindow = null
            return null
        }
        if (!boundsChanged || id != railWindow) return null
        return pendingRead(onHome) { activeWindow() == id }
    }

    private fun pendingRead(onHome: (RailFrame) -> Unit, allowed: () -> Boolean = { true }): () -> Unit {
        val expected = generation
        return {
            if (expected == generation && active() && allowed()) {
                val targets = refresh()
                if (expected == generation && active()) current?.let(onHome)
                if (expected == generation && active()) onStable(targets)
            }
        }
    }

    private fun refresh(): RailTargets? {
        val targets = if (active()) read() else null
        val home = targets?.takeUnless { it.station }?.homeFrame()
        if (current != home) {
            current = home
            invalidateDisplay()
        }
        publish(when {
            home != null -> RailScreen.HOME
            targets?.station == true -> RailScreen.STATION
            else -> RailScreen.NONE
        })
        return targets
    }

    fun readHome(): RailFrame? {
        refresh()
        // A direct first read may precede the first window event.
        current?.let { railWindow = it.window }
        return current
    }

    // Only the exact frame handed to the request owner may authorize a later highlight.
    fun resolve(target: C1Target, expected: RailFrame): Position {
        if (current !== expected) return Position.Hold.STALE
        val latest = refresh() ?: return Position.Hold.STALE
        if (current !== expected) return Position.Hold.STALE
        return latest.guidePosition(target, expected.window)
    }

    // A bubble without a target still belongs to one verified screen, never just a window ID.
    fun showBubble(expected: RailFrame, show: () -> Unit, hide: () -> Unit): Boolean {
        if (current !== expected) return false
        invalidateDisplay()
        refresh()
        if (current !== expected) return false
        dismiss = hide
        show()
        return true
    }

    /** Bind the border and speech bubble to the verified frame, independently of the Tori button. */
    fun showHighlight(
        target: C1Target, expected: RailFrame, show: (Position.Highlight) -> Unit, hide: () -> Unit,
    ): Position {
        if (current !== expected) return Position.Hold.STALE
        invalidateDisplay()
        val position = resolve(target, expected)
        if (position is Position.Highlight) {
            dismiss = hide
            show(position)
        }
        return position
    }
}
