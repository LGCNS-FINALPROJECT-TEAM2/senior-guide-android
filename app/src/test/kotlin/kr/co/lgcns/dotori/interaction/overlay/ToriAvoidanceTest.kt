package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1080 × 2340, density 2.75 기준. 토리 버튼 60dp = 165px, 여백 8dp = 22px. */
class ToriAvoidanceTest {
    private val w = 1080
    private val h = 2340
    private val d = 2.75f
    private val size = 165
    private val home = ToriSpot(w - size - 22, 936) // 오른쪽 끝, 높이 40%

    private fun decide(vararg areas: Box) = ToriAvoidance.decide(home, w, h, d, areas.toList())

    @Test fun staysHomeWhenNothingOverlaps() {
        assertEquals(ToriMove.Home, decide(Box(40f, 400f, 1040f, 600f)))
    }

    @Test fun movesUpFirst() {
        val row = Box(40f, 1000f, 1040f, 1160f)
        val move = decide(row) as ToriMove.Aside
        assertEquals(ToriWay.UP, move.way)
        assertEquals(home.x, move.spot.x)
        assertTrue("강조 위쪽", move.spot.y + size <= row.top)
    }

    @Test fun goesToTheLeftEdgeWhenUpIsTaken() {
        val row = Box(700f, 1000f, 1040f, 1160f) // 오른쪽에 붙은 버튼
        val bubbleAbove = Box(700f, 780f, 1080f, 930f) // 강조 위 말풍선: 토리 원래 자리와는 안 겹침
        val move = decide(row, bubbleAbove) as ToriMove.Aside
        assertEquals(ToriWay.LEFT, move.way)
        assertEquals(ToriSpot(22, home.y), move.spot)
    }

    @Test fun goesDownWhenUpAndLeftAreTaken() {
        val row = Box(0f, 900f, 1080f, 1160f) // 화면 너비 전체라 왼쪽 끝도 겹친다
        val bubbleAbove = Box(0f, 600f, 1080f, 890f)
        val move = decide(row, bubbleAbove) as ToriMove.Aside
        assertEquals(ToriWay.DOWN, move.way)
        assertTrue("강조 아래쪽", move.spot.y >= row.bottom)
    }

    @Test fun hidesWhenEveryPlaceOverlaps() {
        assertEquals(ToriMove.Hidden, decide(Box(0f, 0f, 1080f, 2340f)))
    }

    @Test fun neverLeavesTheScreen() {
        // 화면 맨 위 강조: 위로 가면 화면 밖이라 다음 순서를 쓴다
        val top = ToriAvoidance.decide(ToriSpot(home.x, 22), w, h, d, listOf(Box(300f, 0f, 1080f, 300f)))
        assertTrue(top is ToriMove.Aside && top.way != ToriWay.UP)
    }

    @Test fun comesBackHomeOnceTheOverlapIsGone() {
        assertTrue(decide(Box(40f, 1000f, 1040f, 1160f)) is ToriMove.Aside)
        assertEquals(ToriMove.Home, decide())
    }
}
