package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 화면 360 x 780, density 1. */
class HighlightLookTest {
    private val target = Box(100f, 300f, 200f, 340f)

    private fun look(side: HighlightSide, many: Boolean = false, aim: Box = target) = HighlightLook.of(aim, side, many, 1f, 360f, 780f)

    private fun inner(center: Box, width: Float) = center.expand(-width / 2)
    private fun outer(center: Box, width: Float) = center.expand(width / 2)

    /** 소수 계산의 끝자리 차이는 같은 것으로 본다. */
    private fun assertSame(name: String, a: Box, b: Box) = listOf(a.left to b.left, a.top to b.top, a.right to b.right, a.bottom to b.bottom)
        .forEach { (x, y) -> assertEquals(name, x, y, 0.01f) }

    @Test fun theLineHugsTheHoleAndTheHaloHugsTheLine() {
        for (side in HighlightSide.entries) for (many in listOf(false, true)) {
            val it = look(side, many)
            assertSame("$side $many", it.hole, inner(it.line, it.lineWidth))
            assertSame("$side $many", outer(it.line, it.lineWidth), inner(it.halo, it.haloWidth))
        }
    }

    @Test fun aLonelyTargetIsBrightTenDpAround() {
        val it = look(HighlightSide.OUTSIDE)
        assertSame("10 바깥", target.expand(10f), it.hole)
        assertEquals(3f, it.lineWidth, 0f)
        assertEquals(6f, it.haloWidth, 0f)
    }

    /** 이웃이 붙어 있으면 흰 선은 대상을 넘지 않는다. */
    @Test fun theLineStaysInsideWhenANeighbourIsClose() {
        val it = look(HighlightSide.INSIDE)
        assertSame("흰 선의 바깥 끝이 대상의 끝", target, outer(it.line, it.lineWidth))
        assertSame("구멍", target.expand(-3f), it.hole)
    }

    @Test fun manyTargetsGetThinnerRings() {
        val it = look(HighlightSide.INSIDE, many = true)
        assertEquals(2.4f, it.lineWidth, 0.001f)
        assertEquals("붙어 있는 자리의 테가 겹치지 않게 두르지 않는다", 0f, it.haloWidth, 0f)
    }

    @Test fun theWholeLineStaysOnTheScreen() {
        val it = look(HighlightSide.OUTSIDE, aim = Box(0f, 720f, 74f, 780f))
        val edge = outer(it.line, it.lineWidth)
        assertTrue(edge.left >= 0f && edge.bottom <= 780f)
    }

    @Test fun aTinyTargetNeverGetsACornerBiggerThanItself() {
        val it = look(HighlightSide.INSIDE, aim = Box(10f, 10f, 24f, 16f))
        assertTrue(it.corner <= it.hole.width / 2 && it.corner >= 0f)
    }

    /** 여러 곳을 함께 밝힐 때 하나라도 이웃과 붙어 있으면 모두 안쪽에 그려 모양이 같다. */
    @Test fun rowsThatTouchShareOneLook() {
        val first = Box(0f, 100f, 300f, 160f)
        val apart = HighlightScene(first, "", also = listOf(Box(0f, 400f, 300f, 460f)))
        val touching = HighlightScene(first, "", also = listOf(Box(0f, 160f, 300f, 220f), Box(0f, 400f, 300f, 460f)))
        assertEquals(HighlightSide.OUTSIDE, apart.side(1f))
        assertEquals(HighlightSide.INSIDE, touching.side(1f))
        assertEquals("누를 곳이 없으면 밝힐 것도 없다", emptyList<Box>(), HighlightScene(null, "화면을 밀어 주세요").aims)
    }
}
