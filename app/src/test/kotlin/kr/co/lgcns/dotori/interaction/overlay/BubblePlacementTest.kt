package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubblePlacementTest {
    private val w = 1080f
    private val h = 2340f

    private fun place(highlight: Box, keepClear: List<Box> = emptyList(), bubbleH: Float = 200f) =
        BubblePlacement.place(
            highlight = highlight, bubbleWidth = 800f, bubbleHeight = bubbleH,
            screenWidth = w, screenHeight = h, margin = 33f, gap = 22f,
            tailHeight = 33f, tailHalfWidth = 22f, corner = 33f, keepClear = keepClear,
        )

    @Test fun defaultIsAboveWithTailPointingDown() {
        // 확정본 5쪽: 누를 곳 바로 위가 먼저. 출발역 바로 아래의 가는날을 덮지 않는다.
        val hl = Box(54f, 449f, 519f, 678f)
        val dateRow = Box(0f, 700f, 1080f, 830f)
        val spot = place(hl, listOf(dateRow))
        assertEquals(TailDirection.DOWN, spot.tail)
        assertTrue(spot.box.bottom < hl.top)
        assertFalse(spot.box.overlaps(dateRow))
        assertTrue(spot.clear)
    }

    @Test fun abovePickedEvenWhenTheDateRowIsNotPassed() {
        // 가는날 영역이 연결 때 빠져도 위를 먼저 보므로 가는날을 덮지 않는다(12/23 실기기 가림 재발 방지).
        val hl = Box(54f, 449f, 519f, 678f)
        val spot = place(hl)
        assertEquals(TailDirection.DOWN, spot.tail)
        assertTrue(spot.box.bottom < hl.top)
    }

    @Test fun movesBelowWhenAboveIsTaken() {
        val hl = Box(54f, 900f, 519f, 1100f)
        val above = Box(0f, 600f, 1080f, 880f)
        val spot = place(hl, listOf(above))
        assertEquals(TailDirection.UP, spot.tail)
        assertTrue(spot.box.top > hl.bottom)
        assertTrue(spot.clear)
    }

    @Test fun movesBelowWhenThereIsNoRoomAbove() {
        val hl = Box(54f, 100f, 1026f, 300f)
        val spot = place(hl)
        assertEquals(TailDirection.UP, spot.tail)
        assertTrue(spot.box.top >= hl.bottom)
    }

    @Test fun avoidsTheToriButton() {
        val hl = Box(54f, 600f, 519f, 800f)
        val tori = Box(990f, 850f, 1155f, 1015f)
        val spot = place(hl, listOf(tori))
        assertFalse(spot.box.overlaps(tori))
    }

    @Test fun reportsWhenNoSpotIsClear() {
        val hl = Box(54f, 900f, 519f, 1100f)
        val spot = place(hl, listOf(Box(0f, 0f, 1080f, 880f), Box(0f, 1120f, 1080f, 2340f)))
        assertFalse("가림을 피할 곳이 없으면 실패로 알린다", spot.clear)
    }

    @Test fun neverOverlapsTheHighlightItself() {
        listOf(Box(54f, 449f, 519f, 678f), Box(54f, 2000f, 1026f, 2200f), Box(0f, 1000f, 1080f, 1200f)).forEach { hl ->
            assertFalse(place(hl).box.overlaps(hl))
        }
    }

    @Test fun tailPointsAtTheTargetButStaysInsideTheCorners() {
        val left = place(Box(0f, 449f, 120f, 678f))
        assertEquals(left.box.left + 33f + 22f, left.tailX, 0.01f)
        val middle = place(Box(400f, 449f, 680f, 678f))
        assertEquals(540f, middle.tailX, 0.01f)
    }

    @Test fun staysInsideTheScreenMargins() {
        val spot = place(Box(900f, 449f, 1080f, 678f))
        assertTrue(spot.box.left >= 33f)
        assertTrue(spot.box.right <= w - 33f)
    }

    @Test fun middleOfAListGoesToAFreeBandWithoutATail() {
        // 역 목록 한가운데(대전): 위아래가 모두 다른 역이라 화면 맨 위 빈 곳으로 보낸다.
        val rows = (0 until 4).map { Box(40f, 900f + it * 140f, 1040f, 1030f + it * 140f) }
        val daejeon = rows[1]
        val hl = daejeon.expand(10f)
        val others = rows.filter { it != daejeon }
        val spot = place(hl, others)
        assertTrue(spot.clear)
        assertEquals(TailDirection.NONE, spot.tail)
        others.forEach { assertFalse(spot.box.overlaps(it)) }
    }

    @Test fun neverCoversTheStatusOrNavigationBar() {
        val rows = (0 until 4).map { Box(40f, 900f + it * 140f, 1040f, 1030f + it * 140f) }
        val daejeon = rows[1]
        val spot = BubblePlacement.place(
            highlight = daejeon.expand(10f), bubbleWidth = 800f, bubbleHeight = 200f,
            screenWidth = w, screenHeight = h, margin = 33f, gap = 22f,
            tailHeight = 33f, tailHalfWidth = 22f, corner = 33f,
            keepClear = rows.filter { it != daejeon }, safeTop = 110f, safeBottom = 66f,
        )
        assertTrue("상태 표시줄 아래", spot.box.top >= 110f + 33f)
        assertTrue("내비게이션 바 위", spot.box.bottom <= h - 66f - 33f)
    }

    @Test fun topBandComesBeforeTheBottomBand() {
        // 열차 목록(화면 아래쪽)에서 바로 위아래가 막혀도 화면 맨 위 빈 곳을 먼저 쓴다.
        val rows = (0 until 3).map { Box(40f, 1500f + it * 170f, 1040f, 1660f + it * 170f) }
        val first = rows[0]
        val blocked = rows.drop(1) + Box(0f, 1100f, 1080f, 1450f)
        val spot = place(first.expand(10f), blocked)
        assertTrue(spot.clear)
        assertEquals(TailDirection.NONE, spot.tail)
        assertEquals(33f, spot.box.top, 0.01f)
    }

    @Test fun bottomBandOnlyWhenTheTopBandIsTaken() {
        val rows = (0 until 3).map { Box(40f, 1500f + it * 170f, 1040f, 1660f + it * 170f) }
        val first = rows[0]
        val blocked = rows.drop(1) + Box(0f, 0f, 1080f, 1450f)
        val spot = place(first.expand(10f), blocked)
        assertTrue(spot.clear)
        assertEquals(TailDirection.NONE, spot.tail)
        assertTrue("아래쪽 빈 곳", spot.box.top > first.bottom)
    }

    @Test fun aloneGoesToTheTopUnderTheStatusBar() {
        // 확정본 401 「말로 안내」: 「오른쪽 아래 담기를 눌러 주세요」 같은 화면에서 아래 버튼을 덮지 않게 위가 먼저.
        val spot = BubblePlacement.alone(800f, 200f, 1080f, 2340f, 22f, safeTop = 63f, safeBottom = 66f)
        assertTrue(spot.clear)
        assertEquals(TailDirection.NONE, spot.tail)
        assertEquals(63f + 22f, spot.box.top, 0.01f)
    }

    @Test fun aloneMovesToTheBottomWhenTheTopIsTaken() {
        val topBar = Box(0f, 0f, 1080f, 400f)
        val spot = BubblePlacement.alone(800f, 200f, 1080f, 2340f, 22f, listOf(topBar), 63f, 66f)
        assertTrue(spot.clear)
        assertEquals(2340f - 66f - 22f, spot.box.bottom, 0.01f)
    }

    @Test fun aloneIsNotClearWhenEveryBandIsTaken() {
        val all = Box(0f, 0f, 1080f, 2340f)
        assertFalse(BubblePlacement.alone(800f, 200f, 1080f, 2340f, 22f, listOf(all)).clear)
    }

    @Test fun aBubbleTallerThanTheUsableAreaIsHeld() {
        val target = Box(40f, 1000f, 1040f, 1130f)
        val spot = BubblePlacement.place(target, 800f, 2400f, 1080f, 2340f, 22f, 22f, 27f, 27f, 33f, safeTop = 63f, safeBottom = 66f)
        assertFalse(spot.clear)
    }

    @Test fun aloneBubbleTallerThanTheUsableAreaIsHeld() {
        assertFalse(BubblePlacement.alone(800f, 2300f, 1080f, 2340f, 22f, safeTop = 63f, safeBottom = 66f).clear)
    }
}
