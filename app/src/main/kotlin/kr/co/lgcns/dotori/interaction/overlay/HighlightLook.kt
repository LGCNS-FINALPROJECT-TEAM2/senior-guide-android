package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.design.DotoriTokens

/** 밝힌 곳 하나를 그릴 모양. [line]과 [halo]는 선의 가운데이고, 값은 모두 px다. */
internal data class Bright(
    /** 딤을 걷는 자리. */
    val hole: Box,
    val corner: Float,
    /** 구멍 바로 바깥의 흰 선. */
    val line: Box,
    val lineWidth: Float,
    /** 흰 선 바깥의 옅은 테. */
    val halo: Box,
    val haloWidth: Float,
)

/**
 * 강조의 모양: 누를 곳만 딤을 걷고, 구멍 바로 바깥에 흰 선, 그 바깥에 옅은 테. Android에 기대지 않아 단위 시험으로 확인한다.
 * 구멍의 자리는 [HighlightGeometry] · [HighlightFit]의 확정된 계산을 그대로 쓴다: 대상에서 10 바깥, 이웃이 붙어 있으면 흰 선까지 대상 안쪽.
 * 안쪽에 그릴 때도 옅은 테는 대상 바깥에 둔다. 흰 화면에서는 흰 선만으로 테두리가 보이지 않아 볼 곳과 구분되지 않는다. 테는 옅어서
 * 이웃의 글을 가리지 않는다.
 */
internal object HighlightLook {
    /** @param many 여러 곳을 함께 밝히면 true. 선과 테가 가늘어진다. */
    fun of(target: Box, side: HighlightSide, many: Boolean, density: Float, screenWidth: Float, screenHeight: Float): Bright {
        val line = (if (many) DotoriTokens.HIGHLIGHT_LINE_MANY_DP else DotoriTokens.HIGHLIGHT_LINE_DP) * density
        val halo = (if (many) DotoriTokens.HIGHLIGHT_HALO_MANY_DP else DotoriTokens.HIGHLIGHT_HALO_DP) * density
        val inside = side == HighlightSide.INSIDE
        val edge = if (inside) {
            HighlightFit.inside(target, density).let { it.outer.expand(it.outerWidth / 2) }
        } else if (side == HighlightSide.EDGE) {
            target.expand(line)
        } else {
            HighlightGeometry.shape(target, density, screenWidth, screenHeight).let { it.stroke.expand(-it.strokeWidth / 2) }.expand(line)
        }
        val hole = edge.expand(-line)
        val corner = (if (side != HighlightSide.OUTSIDE) DotoriTokens.HIGHLIGHT_ROW_CORNER_DP else DotoriTokens.HIGHLIGHT_CORNER_DP) * density
        return Bright(
            hole = hole,
            corner = minOf(corner, hole.width / 2, hole.height / 2).coerceAtLeast(0f),
            line = hole.expand(line / 2),
            lineWidth = line,
            halo = edge.expand(halo / 2),
            haloWidth = halo,
        )
    }

    /** 강조가 차지한 곳. 말풍선과 토리 버튼이 비킬 때 쓴다. */
    fun reach(target: Box, side: HighlightSide, density: Float): Box =
        if (side == HighlightSide.INSIDE) target else HighlightFit.outsideReach(target, density)
}

/** [boxes]를 모두 감싸는 사각형. */
internal fun around(boxes: List<Box>): Box =
    Box(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
