package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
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
    /** 이 후보를 담은 가장 가까운 세로 목록. 목록 밖이면 null. */
    val list: ScrollArea? = null,
    /** 보이는 크기가 원래 크기보다 작으면 true(목록 · 화면에 잘림), 같으면 false, 원래 크기를 모르면 null. */
    val cut: Boolean? = null,
    /**
     * 같은 자리 · 같은 번호에 다른 메뉴가 떴는지 가리기 위한 글자 지문. 메모리 안에서 같음 비교에만 쓰고
     * 서버 · 기록으로 보내지 않는다. 글자가 없으면 0.
     */
    val labelKey: Int = 0,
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
        when (button.cut) {
            true -> return Position.Hold.CLIPPED
            // 원래 크기와 같으면 목록 가장자리에 딱 맞닿아도 행 전체가 보인다.
            false -> Unit
            null -> if (clippedAtListEdge(button.bounds, button.list)) return Position.Hold.CLIPPED
        }
        return locate(button.bounds, button.visible, viewport, button.list, covers)
    }

    /**
     * 원래 크기를 모를 때만 쓰는 대체 판정.
     * 접근성 좌표는 보이는 부분만 준다. 그래서 목록 끝에 걸쳐 잘린 줄도 목록 안에 들어온 것처럼 보인다.
     * 그 방향으로 더 스크롤할 수 있는 목록의 가장자리에 닿은 줄은 잘린 것으로 보고 보류한다.
     * 더 스크롤할 수 없으면(목록의 처음 · 끝) 가장자리에 닿아도 줄 전체가 보이는 것이라 강조한다.
     */
    private fun clippedAtListEdge(box: PixelBox, list: ScrollArea?): Boolean {
        if (list == null) return false
        val area = list.bounds.intersect(viewport)
        if (!area.valid) return false
        return list.down && box.bottom >= area.bottom || list.up && box.top <= area.top
    }
}
