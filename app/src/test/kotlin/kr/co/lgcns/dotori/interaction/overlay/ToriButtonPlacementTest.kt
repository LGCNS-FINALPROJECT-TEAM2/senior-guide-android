package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class ToriButtonPlacementTest {
    // density 2: 버튼 60dp = 120px, 가장자리 8dp = 16px
    private val w = 1080
    private val h = 2340
    private val d = 2f

    @Test fun startsAtRightEdgeAndFortyPercentHeight() {
        assertEquals(120, ToriButtonPlacement.sizePx(d))
        assertEquals(ToriSpot(1080 - 120 - 16, 936), ToriButtonPlacement.start(w, h, d))
    }

    @Test fun usesTheSameDpOnTheReferencePhone() {
        // SM-S948N 450dpi: 1dp = 2.8125px
        assertEquals(169, ToriButtonPlacement.sizePx(2.8125f))
    }

    @Test fun dropSnapsToTheNearerSideEdge() {
        assertEquals(16, ToriButtonPlacement.settle(300, 900, w, h, d).x)
        assertEquals(944, ToriButtonPlacement.settle(700, 900, w, h, d).x)
        // 버튼 가운데가 정확히 화면 가운데이면 오른쪽에 붙는다
        assertEquals(944, ToriButtonPlacement.settle(540 - 60, 900, w, h, d).x)
        assertEquals(900, ToriButtonPlacement.settle(700, 900, w, h, d).y)
    }

    @Test fun staysInsideTheScreenVertically() {
        assertEquals(16, ToriButtonPlacement.settle(0, -500, w, h, d).y)
        assertEquals(h - 120 - 16, ToriButtonPlacement.settle(0, 5000, w, h, d).y)
    }

    @Test fun staysAboveTheKeyboard() {
        val keyboardTop = 1500
        assertEquals(keyboardTop - 120 - 16, ToriButtonPlacement.settle(900, 1800, w, h, d, keyboardTop).y)
        assertEquals(400, ToriButtonPlacement.settle(900, 400, w, h, d, keyboardTop).y)
    }

    @Test fun followsTheFingerWithoutLeavingTheScreen() {
        assertEquals(ToriSpot(500, 1200), ToriButtonPlacement.follow(500, 1200, w, h, d))
        assertEquals(ToriSpot(0, 16), ToriButtonPlacement.follow(-80, -80, w, h, d))
        assertEquals(ToriSpot(w - 120, h - 120 - 16), ToriButtonPlacement.follow(5000, 5000, w, h, d))
    }
}
