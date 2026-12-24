package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** 토리 버튼이 비켜 간 쪽. */
enum class ToriWay { UP, LEFT, DOWN }

/** 강조와 겹쳤을 때 토리 버튼을 어디에 둘지. */
sealed interface ToriMove {
    /** 겹치지 않는다. 사용자가 둔 원래 자리. */
    data object Home : ToriMove

    /** 잠시 [spot]으로 비켜 준다. */
    data class Aside(val spot: ToriSpot, val way: ToriWay) : ToriMove

    /** 어디로 옮겨도 겹친다. 잠시 숨기고 터치도 받지 않는다. */
    data object Hidden : ToriMove
}

/**
 * 강조선 · 말풍선과 토리 버튼이 겹칠 때 토리 버튼이 비켜 줄 자리(3.4.1.3, 기능 명세 APP-06-04 처리 단계 ④, 화면 명세 6-2).
 *
 * 강조 대상의 위치는 그대로 두고 토리 버튼만 옮긴다. 순서는 1) 위쪽 2) 왼쪽 끝 3) 아래쪽이고, 모두 겹치면 숨긴다.
 * 겹침이 풀리면 [ToriMove.Home]으로 원래 자리로 돌아간다. 자리만 옮기므로 음성 · 진동은 내지 않는다.
 * 가장자리 여백은 [ToriButtonPlacement]와 같은 8dp다. Android에 의존하지 않아 단위 테스트로 확인한다.
 *
 * @param home 사용자가 둔(손을 뗀) 자리.
 * @param areas 강조가 차지한 곳(테두리 바깥 끝, 말풍선). 화면 기준 px.
 */
object ToriAvoidance {
    fun decide(home: ToriSpot, screenWidth: Int, screenHeight: Int, density: Float, areas: List<Box>): ToriMove {
        val size = ToriButtonPlacement.sizePx(density)
        val margin = (DotoriTokens.TORI_EDGE_MARGIN_DP * density).roundToInt()
        fun box(spot: ToriSpot) = Box(spot.x.toFloat(), spot.y.toFloat(), (spot.x + size).toFloat(), (spot.y + size).toFloat())
        fun free(spot: ToriSpot) = areas.none { it.overlaps(box(spot)) }
        fun fits(spot: ToriSpot) = spot.x >= 0 && spot.x + size <= screenWidth &&
            spot.y >= margin && spot.y + size <= screenHeight - margin

        if (free(home)) return ToriMove.Home
        val hit = areas.filter { it.overlaps(box(home)) }
        val up = ToriSpot(home.x, floor(hit.minOf { it.top }).toInt() - margin - size)
        val left = ToriSpot(margin, home.y)
        val down = ToriSpot(home.x, ceil(hit.maxOf { it.bottom }).toInt() + margin)
        listOf(up to ToriWay.UP, left to ToriWay.LEFT, down to ToriWay.DOWN).forEach { (spot, way) ->
            if (spot != home && fits(spot) && free(spot)) return ToriMove.Aside(spot, way)
        }
        return ToriMove.Hidden
    }
}
