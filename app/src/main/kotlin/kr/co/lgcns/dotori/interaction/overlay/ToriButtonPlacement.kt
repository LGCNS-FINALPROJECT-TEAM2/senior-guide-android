package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.max
import kotlin.math.roundToInt

/** 토리 버튼 창의 왼쪽 위 좌표(px). WindowManager.LayoutParams의 x, y에 그대로 넣는다. */
data class ToriSpot(val x: Int, val y: Int)

/**
 * 201 토리 버튼 자리 계산. 화면 명세 확정본(12/17) 공통 규칙을 따른다.
 *
 * - 크기 60dp. 처음 자리는 오른쪽 끝에서 8dp, 버튼 윗변이 화면 높이의 40%.
 * - 끄는 동안에는 손가락을 따라가되 화면 밖으로 나가지 않는다.
 * - 손을 떼면 버튼 가운데가 있는 쪽의 옆 가장자리(왼쪽 또는 오른쪽 8dp)에 붙는다.
 * - 위아래는 가장자리에서 8dp 안쪽에 머문다. 키보드가 올라와 있으면 키보드 위쪽에서만 움직인다.
 *
 * Android에 의존하지 않아 단위 테스트로 확인한다. 화면 크기와 키보드 위치는 부르는 쪽이 px로 넘긴다.
 */
object ToriButtonPlacement {
    fun sizePx(density: Float): Int = (DotoriTokens.TORI_BUTTON_DP * density).roundToInt()

    private fun marginPx(density: Float): Int = (DotoriTokens.TORI_EDGE_MARGIN_DP * density).roundToInt()

    fun start(screenWidth: Int, screenHeight: Int, density: Float): ToriSpot {
        val size = sizePx(density)
        val margin = marginPx(density)
        val y = (screenHeight * DotoriTokens.TORI_START_Y_RATIO).roundToInt()
        return ToriSpot(rightX(screenWidth, size, margin), clampY(y, screenHeight, size, margin, null))
    }

    /** 끄는 동안의 자리. 가장자리에 붙이지 않고 화면 안에만 둔다. */
    fun follow(
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        keyboardTop: Int? = null,
    ): ToriSpot {
        val size = sizePx(density)
        val margin = marginPx(density)
        return ToriSpot(x.coerceIn(0, max(0, screenWidth - size)), clampY(y, screenHeight, size, margin, keyboardTop))
    }

    /** 손을 뗐을 때의 자리. 가까운 옆 가장자리에 붙인다. */
    fun settle(
        x: Int,
        y: Int,
        screenWidth: Int,
        screenHeight: Int,
        density: Float,
        keyboardTop: Int? = null,
    ): ToriSpot {
        val size = sizePx(density)
        val margin = marginPx(density)
        val center = x + size / 2
        val newX = if (center < screenWidth / 2) margin else rightX(screenWidth, size, margin)
        return ToriSpot(newX, clampY(y, screenHeight, size, margin, keyboardTop))
    }

    private fun rightX(screenWidth: Int, size: Int, margin: Int): Int = max(0, screenWidth - size - margin)

    private fun clampY(y: Int, screenHeight: Int, size: Int, margin: Int, keyboardTop: Int?): Int {
        val bottomLimit = keyboardTop?.coerceAtMost(screenHeight) ?: screenHeight
        val maxY = max(margin, bottomLimit - size - margin)
        return y.coerceIn(margin, maxY)
    }
}
