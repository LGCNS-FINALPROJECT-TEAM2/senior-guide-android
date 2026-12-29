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

    /** 열차 카드: 선은 카드의 가장자리에서 시작해 바깥으로만 그린다(3.4.1.5). */
    @Test fun theLineNeverEntersATrainCard() {
        for (many in listOf(false, true)) {
            val it = look(HighlightSide.EDGE, many)
            assertSame("구멍이 카드와 같음", target, it.hole)
            assertSame("선의 안쪽 끝이 카드의 끝", target, inner(it.line, it.lineWidth))
        }
    }

    /** 일부만 보이는 옆 카드에도 선이 들어가지 않는다. 카드들을 담은 목록을 빼지 않으면 선이 모두 사라진다. */
    @Test fun linesStayOffEveryTrainCardButNotOffTheList() {
        val list = Box(0f, 200f, 360f, 700f)
        val first = Box(4f, 210f, 356f, 320f)
        val second = Box(4f, 320f, 356f, 430f)
        val clipped = Box(4f, 650f, 356f, 700f)
        val scene = HighlightScene(null, "타실 열차를 골라 주세요", neighbors = listOf(first, second, clipped, list), also = listOf(first), trainCards = true)
        assertEquals(HighlightSide.EDGE, scene.side(1f))
        assertEquals(setOf(first, second, clipped), scene.lineFree.toSet())
        assertTrue(scene.copy(trainCards = false).lineFree.isEmpty())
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
