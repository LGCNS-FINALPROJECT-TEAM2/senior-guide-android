package kr.co.lgcns.dotori.perception.bounds

/** Screen pixels. Right and bottom edges are exclusive, as in Android Rect. */
internal data class PixelBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val valid get() = left < right && top < bottom
    fun contains(box: PixelBox) = left <= box.left && top <= box.top &&
        right >= box.right && bottom >= box.bottom
    fun overlaps(box: PixelBox) = left < box.right && right > box.left &&
        top < box.bottom && bottom > box.top
    fun intersect(box: PixelBox) = PixelBox(maxOf(left, box.left), maxOf(top, box.top),
        minOf(right, box.right), minOf(bottom, box.bottom))
    fun pixels() = listOf(left, top, right, bottom)
}

internal sealed interface Position {
    data class Highlight(val bounds: PixelBox) : Position
    enum class Direction : Position { ABOVE, BELOW }
    enum class Hold : Position { STALE, SCROLLING, MISSING, AMBIGUOUS, INVALID, COVERED, CLIPPED, NOT_VISIBLE }
}

internal data class ScrollArea(val bounds: PixelBox, val up: Boolean, val down: Boolean)

internal fun locate(
    box: PixelBox, visible: Boolean, viewport: PixelBox, list: ScrollArea?, covers: List<PixelBox>,
): Position {
    val area = list?.bounds?.intersect(viewport) ?: viewport
    if (!area.valid || !box.valid) return Position.Hold.INVALID
    if (box.left < area.left || box.right > area.right) return Position.Hold.CLIPPED
    // Direction describes where the target is, never an automatic swipe.
    if (box.bottom <= area.top && list?.up == true) return Position.Direction.ABOVE
    if (box.top >= area.bottom && list?.down == true) return Position.Direction.BELOW
    if (!area.contains(box)) return Position.Hold.CLIPPED
    if (!visible) return Position.Hold.NOT_VISIBLE
    if (covers.any { !it.valid || it.overlaps(box) }) return Position.Hold.COVERED
    return Position.Highlight(box)
}
