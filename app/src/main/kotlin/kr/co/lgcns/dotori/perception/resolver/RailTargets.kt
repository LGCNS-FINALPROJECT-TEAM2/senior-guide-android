package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.*
import kr.co.lgcns.dotori.perception.privacy.RailControl

// The owner is a traversal-local ordinal of the closest clickable ancestor.
// Several label nodes can belong to one owner. Equal rectangles do not imply equal owners.
internal data class ButtonHit(
    val control: RailControl, val owner: Int, val bounds: PixelBox,
    val visible: Boolean = true, val list: ScrollArea? = null,
    val child: PixelBox? = null,
)

// Local only. Never attach these labels to RailFrame or the network payload.
internal data class LocalLabel(
    val text: String, val button: PixelBox?, val owner: Int? = null,
    val list: ScrollArea? = null,
) {
    override fun toString() = "LocalLabel(redacted)"
}

internal data class RailTargets(
    val window: Int, val viewport: PixelBox, val hits: List<ButtonHit>,
    val covers: List<PixelBox> = emptyList(), val scrolling: Boolean = false,
    val station: Boolean = false,
    val visibleList: kr.co.lgcns.dotori.perception.scroll.ScrollFrame? = null,
    val labels: List<LocalLabel> = emptyList(),
    val swapBounds: List<PixelBox> = emptyList(),
    val choices: RailChoices = RailChoices(),
    val stationSearchBounds: PixelBox? = null,
    val trainListBounds: List<PixelBox> = emptyList(),
    val visibleTrainCards: List<PixelBox> = emptyList(),
) {
    fun resolve(control: RailControl, expectedWindow: Int): Position {
        if (station || window != expectedWindow) return Position.Hold.STALE
        if (scrolling) return Position.Hold.SCROLLING
        val matches = hits.filter { it.control == control }
        val first = matches.firstOrNull() ?: return Position.Hold.MISSING
        if (matches.any { it.owner != first.owner || it.bounds != first.bounds || it.list != first.list })
            return Position.Hold.AMBIGUOUS
        if (matches.any { it.child != null && (!it.child.valid || !it.bounds.contains(it.child)) })
            return Position.Hold.INVALID
        if (matches.filter { it.visible }.mapNotNull { it.child }.distinct().size > 1)
            return Position.Hold.AMBIGUOUS
        if (hits.any { it.control != control && it.visible && it.bounds.overlaps(first.bounds) })
            return Position.Hold.AMBIGUOUS
        return locate(first.bounds, matches.any { it.visible }, viewport, first.list, covers)
    }
}

/** Called only after request/snapshot validation. Parent-linked text uses the local +100 index. */
internal fun RailTargets.guidePosition(target: C1Target, expectedWindow: Int): Position {
    val control = RailControl.entries.singleOrNull { button ->
        button.idx == target.idx ||
            (button.idx + 100 == target.idx && hits.any { it.control == button && it.visible && it.child != null })
    } ?: return Position.Hold.MISSING
    if (!target.text.isNullOrBlank() && target.text != control.label) return Position.Hold.STALE
    return resolve(control, expectedWindow)
}
