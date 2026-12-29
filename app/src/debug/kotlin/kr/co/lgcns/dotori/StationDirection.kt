package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import kr.co.lgcns.dotori.perception.bounds.locate
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.scroll.RailItemKeys

/** Only for the embedded arrival list. Never use a projected rectangle to highlight a row. */
internal class StationDirection {
    private val keys by lazy { RailItemKeys() }
    private data class Frame(
        val window: Int, val viewport: PixelBox, val list: ScrollArea, val rows: Map<Long, PixelBox>,
    )
    private data class Anchor(val frame: Frame, val target: PixelBox)
    private var anchor: Anchor? = null

    fun reset() { anchor = null }

    private fun frame(screen: RailTargets): Frame? {
        val labels = screen.labels.filter {
            val list = it.list ?: return@filter false
            val box = it.button ?: return@filter false
            (list.up || list.down) && box.valid && list.bounds.contains(box) &&
                screen.viewport.contains(box) && screen.covers.none(box::overlaps)
        }
        val list = labels.mapNotNull { it.list }.distinct().singleOrNull() ?: return null
        // Never retain station labels or traversal-local owner ordinals between reads.
        val rows = labels.groupBy { keys.key(it.text) }.mapNotNull { (key, matches) ->
            matches.mapNotNull { it.button }.distinct().singleOrNull()?.let { key to it }
        }.toMap()
        return Frame(screen.window, screen.viewport, list, rows)
    }

    fun remember(screen: RailTargets, target: PixelBox?) {
        reset()
        val current = frame(screen) ?: return
        if (target != null && target in current.rows.values) anchor = Anchor(current, target)
    }

    fun resolve(screen: RailTargets): ScrollDirection {
        val previous = anchor
        reset()
        val current = frame(screen) ?: return ScrollDirection.UNKNOWN
        val list = current.list
        // At the top the only possible search direction is NEXT. In the middle it is ambiguous.
        if (!list.up && list.down) return ScrollDirection.DOWN
        val old = previous?.frame ?: return ScrollDirection.UNKNOWN
        if (old.window != current.window || old.viewport != current.viewport ||
            old.list.bounds != list.bounds) return ScrollDirection.UNKNOWN

        // Require at least two distinct rows moving together, not a finger gesture or one label.
        val shifts = old.rows.mapNotNull { (key, before) ->
            val after = current.rows[key] ?: return@mapNotNull null
            val dy = after.top - before.top
            if (before.shift(dy) != after) return ScrollDirection.UNKNOWN
            before to dy
        }.distinct()
        if (shifts.size < 2) return ScrollDirection.UNKNOWN
        val dy = shifts.map { it.second }.distinct().singleOrNull() ?: return ScrollDirection.UNKNOWN
        val target = previous.target.shift(dy)
        val position = locate(target, false, current.viewport, list, screen.covers)
        val direction = when (position) {
            Position.Direction.ABOVE -> ScrollDirection.UP
            Position.Direction.BELOW -> ScrollDirection.DOWN
            else -> return ScrollDirection.UNKNOWN
        }
        anchor = Anchor(current, target)
        return direction
    }

    private fun PixelBox.shift(dy: Int) = copy(top = top + dy, bottom = bottom + dy)
}
