package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightFitTest {
    private val density = 2.75f

    @Test fun lonelyButtonGetsTheOutsideBorder() {
        val departure = Box(101f, 496f, 472f, 631f)
        val arrival = Box(608f, 496f, 979f, 631f)
        assertEquals(HighlightSide.OUTSIDE, HighlightFit.side(departure, listOf(departure, arrival), density))
    }

    @Test fun stackedTrainRowsGetTheInsideBorder() {
        // 열차 목록처럼 위아래로 붙은 항목: 바깥 테두리(17dp ≈ 47px)가 이웃 줄을 덮는다.
        val first = Box(40f, 700f, 1040f, 880f)
        val second = Box(40f, 890f, 1040f, 1070f)
        assertEquals(HighlightSide.INSIDE, HighlightFit.side(first, listOf(first, second), density))
    }

    @Test fun insideBorderStaysWithinTheTarget() {
        val target = Box(40f, 700f, 1040f, 880f)
        val shape = HighlightFit.inside(target, density)
        assertTrue(shape.outer.left - shape.outerWidth / 2 >= target.left - 0.01f)
        assertTrue(shape.outer.bottom + shape.outerWidth / 2 <= target.bottom + 0.01f)
        assertEquals("흰 줄 바로 안쪽에 주황 선", shape.outer.left + shape.outerWidth / 2, shape.stroke.left - shape.strokeWidth / 2, 0.01f)
    }

    @Test fun touchingEdgesAreNotOverlaps() {
        assertFalse(Box(0f, 0f, 10f, 10f).overlaps(Box(10f, 0f, 20f, 10f)))
        assertEquals(0f, Box(0f, 0f, 10f, 10f).overlapArea(Box(10f, 0f, 20f, 10f)))
        assertEquals(25f, Box(0f, 0f, 10f, 10f).overlapArea(Box(5f, 5f, 20f, 20f)))
    }
}
