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
    private var current: RailFrame? = null
    private var generation = 0L
    private var dismiss: (() -> Unit)? = null

    private fun invalidateDisplay() {
        val remove = dismiss
        dismiss = null
        remove?.invoke()
    }

    fun clear() {
        generation++
        current = null
        invalidateDisplay()
        publish(RailScreen.NONE)
    }

    fun changed(packageName: CharSequence?, onHome: (RailFrame) -> Unit = {}): (() -> Unit)? {
        clear()
        if (!active() || packageName?.toString() != PrivacyGuard.RAIL) return null
        val expected = generation
        return {
            if (expected == generation && active()) {
                refresh()
                current?.let(onHome)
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
        return current
    }

    // Only the exact frame handed to the request owner may authorize a later highlight.
    fun resolve(target: C1Target, expected: RailFrame): Position {
        if (current !== expected) return Position.Hold.STALE
        val latest = refresh() ?: return Position.Hold.STALE
        if (current !== expected) return Position.Hold.STALE
        return latest.guidePosition(target, expected.window)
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
