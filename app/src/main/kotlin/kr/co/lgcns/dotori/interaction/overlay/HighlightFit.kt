package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.design.DotoriTokens

/** 테두리를 대상 바깥에 그릴지, 대상 안쪽에 그릴지. */
enum class HighlightSide {
    /** 기본: 대상보다 사방 10dp 바깥(확정 규칙). */
    OUTSIDE,

    /** 이웃 항목과 바깥 테두리가 겹칠 때: 대상 사각형 안쪽에 그린다(12/22 석주님 협의, 실기기 확인 대상). */
    INSIDE,

    /** 열차 카드: 대상의 가장자리에서 시작해 바깥으로 그린다. 카드 안의 글자에 닿지 않는다(3.4.1.5). */
    EDGE,
}

/**
 * 붙어 있는 열차 · 좌석 목록처럼 이웃 항목이 가까울 때 테두리 그릴 자리를 정한다(3.4.1.3).
 *
 * 바깥 테두리(10dp 여백 + 테두리 자리 6dp + 1dp)가 이웃 항목을 덮으면, 이웃 항목을 강조한 것처럼 보이거나
 * 이웃 글자를 가린다. 그때는 테두리를 대상 안쪽에 그린다. 안쪽 테두리는 대상의 가장자리에서 시작해 안으로 들어온다.
 */
object HighlightFit {
    /** 바깥 테두리가 차지하는 영역(흰 줄 바깥 끝까지). */
    fun outsideReach(target: Box, density: Float): Box {
        val reach = (DotoriTokens.HIGHLIGHT_INSET_DP + DotoriTokens.HIGHLIGHT_STROKE_DP + DotoriTokens.HIGHLIGHT_OUTER_LINE_DP) * density
        return target.expand(reach)
    }

    fun side(target: Box, neighbors: List<Box>, density: Float): HighlightSide {
        val reach = outsideReach(target, density)
        val blocked = neighbors.any { it != target && it.overlaps(reach) }
        return if (blocked) HighlightSide.INSIDE else HighlightSide.OUTSIDE
    }

    /** 안쪽 테두리 위치. 각 사각형은 해당 선의 중심선이다([HighlightShape]와 같은 약속). */
    fun inside(target: Box, density: Float): HighlightShape {
        val stroke = DotoriTokens.HIGHLIGHT_STROKE_DP * density
        val outer = DotoriTokens.HIGHLIGHT_OUTER_LINE_DP * density
        return HighlightShape(
            stroke = target.expand(-(outer + stroke / 2)),
            strokeWidth = stroke,
            outer = target.expand(-(outer / 2)),
            outerWidth = outer,
        )
    }
}

/** 두 사각형이 넓이가 있게 겹치면 true. 변이 맞닿기만 하면 겹치지 않은 것으로 본다. */
fun Box.overlaps(other: Box): Boolean =
    left < other.right && other.left < right && top < other.bottom && other.top < bottom

/** 겹친 부분의 넓이. 겹치지 않으면 0. */
fun Box.overlapArea(other: Box): Float {
    val w = minOf(right, other.right) - maxOf(left, other.left)
    val h = minOf(bottom, other.bottom) - maxOf(top, other.top)
    return if (w > 0f && h > 0f) w * h else 0f
}
