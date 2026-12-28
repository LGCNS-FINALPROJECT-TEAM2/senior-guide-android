package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.locate

internal data class BaeminCandidate(
    val idx: Int,
    val bounds: PixelBox,
    val clickable: Boolean,
    val parentIdx: Int? = null,
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val isPopup: Boolean? = null,
    val coveredOnScreen: Boolean = false,
)

/** Current screen and the exact candidate numbers assigned for its request. */
internal class BaeminTargets(
    private val snapshotId: String,
    private val viewport: PixelBox,
    candidates: List<BaeminCandidate>,
    private val scrolling: Boolean = false,
    private val covers: List<PixelBox> = emptyList(),
) {
    private val candidatesByIndex = candidates.groupBy { it.idx }

    /** The caller replaces this screen when its contents change, even in the same window. */
    fun guidePosition(target: C1Target, responseSnapshotId: String): Position {
        if (snapshotId.isBlank() || responseSnapshotId != snapshotId) return Position.Hold.STALE
        if (scrolling) return Position.Hold.SCROLLING

        val matches = candidatesByIndex[target.idx]
        if (target.idx < 0 || matches == null) return Position.Hold.MISSING
        val candidate = matches.singleOrNull() ?: return Position.Hold.AMBIGUOUS
        if (!candidate.enabled) return Position.Hold.INVALID
        if (!candidate.visible) return Position.Hold.NOT_VISIBLE

        val button = if (candidate.clickable) {
            candidate
        } else {
            val parentIdx = candidate.parentIdx ?: return Position.Hold.MISSING
            val parents = candidatesByIndex[parentIdx]
            if (parentIdx < 0 || parents == null) return Position.Hold.MISSING
            val parent = parents.singleOrNull() ?: return Position.Hold.AMBIGUOUS
            if (!parent.clickable || !parent.enabled ||
                !candidate.bounds.valid || !parent.bounds.contains(candidate.bounds)
            ) return Position.Hold.INVALID
            parent
        }
        if (button.coveredOnScreen) return Position.Hold.COVERED
        return locate(button.bounds, button.visible, viewport, list = null, covers = covers)
    }
}
