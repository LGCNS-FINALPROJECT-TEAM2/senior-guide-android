package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.design.DotoriTokens

/** 화면 좌표(px)의 사각형. android.graphics에 기대지 않아 JVM 단위 시험에서 쓸 수 있다. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width get() = right - left
    val height get() = bottom - top

    fun expand(by: Float) = Box(left - by, top - by, right + by, bottom + by)

    fun moved(x: Float, y: Float) = Box(left + x, top + y, right + x, bottom + y)
}

/** 테두리 한 벌을 그릴 위치. 각 사각형은 해당 선의 중심선이다. */
data class HighlightShape(
    val stroke: Box,
    val strokeWidth: Float,
    val outer: Box,
    val outerWidth: Float,
)

/**
 * 강조 테두리 위치 계산. 그리는 코드(View)와 나눠 두어 모양이 바뀌어도 계산은 그대로 쓴다.
 *
 * 테두리 안쪽 가장자리는 대상보다 사방 10dp 바깥에 둔다. 테두리가 대상 글자를 가리지 않게 하려는 확정 규칙이다.
 * 테두리가 차지하는 자리는 6dp와 그 바깥의 1dp다. 화면을 넘으면 화면 안쪽으로 줄인다. 그 자리에 무엇을 그릴지는 [HighlightLook]이 정한다.
 */
object HighlightGeometry {
    fun shape(
        target: Box, density: Float, screenWidth: Float, screenHeight: Float,
        insetDp: Float = DotoriTokens.HIGHLIGHT_INSET_DP,
    ): HighlightShape {
        val inset = insetDp * density
        val stroke = DotoriTokens.HIGHLIGHT_STROKE_DP * density
        val outer = DotoriTokens.HIGHLIGHT_OUTER_LINE_DP * density
        val reach = stroke + outer
        val inner = target.expand(inset)
        val clamped = Box(
            left = inner.left.coerceAtLeast(reach),
            top = inner.top.coerceAtLeast(reach),
            right = inner.right.coerceAtMost(screenWidth - reach),
            bottom = inner.bottom.coerceAtMost(screenHeight - reach),
        )
        return HighlightShape(
            stroke = clamped.expand(stroke / 2),
            strokeWidth = stroke,
            outer = clamped.expand(stroke + outer / 2),
            outerWidth = outer,
        )
    }
}
