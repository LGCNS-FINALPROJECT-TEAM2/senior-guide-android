package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.roundToInt

/**
 * 토리 버튼의 그림이 차지하는 자리. 너비는 버튼과 같은 60이고 높이는 70이라 정사각형보다 아래로 10 길다.
 * 자리 규칙([ToriButtonPlacement] · [ToriAvoidance])은 정사각형으로 셈하므로, 화면의 바닥과 강조의 윗변을 그만큼 당겨서 넘긴다.
 */
internal object ToriPicture {
    fun heightPx(density: Float): Int = (DotoriTokens.TORI_BUTTON_HEIGHT_DP * density).roundToInt()

    /** 정사각형보다 긴 만큼. */
    fun extraPx(density: Float): Int = heightPx(density) - ToriButtonPlacement.sizePx(density)

    fun box(spot: ToriSpot, density: Float): Box = Box(
        spot.x.toFloat(), spot.y.toFloat(),
        (spot.x + ToriButtonPlacement.sizePx(density)).toFloat(), (spot.y + heightPx(density)).toFloat(),
    )

    /** [ToriAvoidance.decide]와 같은 규칙으로 그림 전체가 [areas]를 비킬 자리. */
    fun decide(home: ToriSpot, screenWidth: Int, screenHeight: Int, density: Float, areas: List<Box>): ToriMove {
        val extra = extraPx(density)
        return ToriAvoidance.decide(home, screenWidth, screenHeight - extra, density, areas.map { it.copy(top = it.top - extra) })
    }
}
