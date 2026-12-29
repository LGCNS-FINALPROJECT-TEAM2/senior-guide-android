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

    @Test fun scrollBubbleUsesAnInteriorGapWithoutCoveringControls() {
        val controls = listOf(Box(0f, 0f, 1080f, 400f), Box(0f, 650f, 1080f, 2340f))
        assertFalse(BubblePlacement.alone(800f, 200f, 1080f, 2340f, 22f, controls).clear)
        val spot = BubblePlacement.alone(800f, 200f, 1080f, 2340f, 22f, controls, allowInteriorGap = true)
        assertTrue(spot.clear)
        assertEquals(400f, spot.box.top, 0.01f)
        assertTrue(controls.all { it.overlapArea(spot.box) == 0f })
    }

    @Test fun scrollBubbleKeepsTheCenterAtDefaultSizeAndMovesLeftAtMaximumSize() {
        val close = Box(923f, 124f, 1058f, 259f)
        val recent = Box(34f, 400f, 545f, 530f)
        val tabs = Box(56f, 536f, 1080f, 671f)
        val rows = Box(56f, 687f, 1024f, 2109f)
        val controls = listOf(close, recent, tabs, rows)
        fun place(width: Float, height: Float, scroll: Boolean) =
            BubblePlacement.alone(width, height, 1080f, 2340f, 22.5f, controls, 112f, 135f, scroll)

        val basic = place(479.5f, 143.5f, true)
        assertTrue(basic.clear)
        assertEquals(540f, (basic.box.left + basic.box.right) / 2, 0.01f)

        val enlarged = place(771.5f, 194.5f, true)
        assertTrue(enlarged.clear)
        assertEquals(basic.box.top, enlarged.box.top, 0.01f)
        assertEquals(close.left, enlarged.box.right, 0.01f)
        assertTrue(controls.none { it.overlaps(enlarged.box) })
        assertFalse(place(771.5f, 194.5f, false).clear)
        assertFalse(place(971.5f, 300.5f, true).clear)
    }

    @Test fun scrollBubbleCanMoveRightOfALeftControl() {
        val leftControl = Box(0f, 100f, 220f, 260f)
        val bottomControl = Box(0f, 320f, 1080f, 720f)
        val spot = BubblePlacement.alone(
            700f, 220f, 1080f, 720f, 20f, listOf(leftControl, bottomControl),
            safeTop = 80f, allowInteriorGap = true,
        )
        assertTrue(spot.clear)
        assertEquals(220f, spot.box.left, 0.01f)
        assertEquals(100f, spot.box.top, 0.01f)
    }

    @Test fun scrollBubbleAboveTheNavigationBarWhenOnlyTheBottomFits() {
        val occupied = Box(0f, 0f, 1080f, 1900f)
        val spot = BubblePlacement.alone(
            771.5f, 194.5f, 1080f, 2340f, 22.5f, listOf(occupied),
            safeTop = 112f, safeBottom = 135f, allowInteriorGap = true,
        )
        assertTrue(spot.clear)
        assertEquals(2182.5f, spot.box.bottom, 0.01f)
        assertFalse(spot.box.overlaps(occupied))
    }

    @Test fun compactScrollBubbleFitsAboveTheSearchFieldWithoutCoveringTheCloseButton() {
        val search = Box(56f, 271f, 1024f, 405f)
        val close = Box(923f, 124f, 1058f, 259f)
        val recent = Box(34f, 400f, 545f, 530f)
        val tabs = Box(56f, 536f, 1080f, 671f)
        val rows = Box(56f, 687f, 1024f, 2109f)
        val controls = listOf(search, close, recent, tabs, rows)
        fun place(w: Float, h: Float) = BubblePlacement.alone(
            w, h, 1080f, 2340f, 22.5f, controls, 112f, 135f, allowInteriorGap = true,
        )

        assertFalse(place(771.5f, 194.5f).clear)
        for (width in listOf(479.5f, 771.5f)) {
            val compact = place(width, 130f)
            assertTrue(compact.clear)
            assertEquals(134.5f, compact.box.top, 0.01f)
            assertTrue(controls.none { it.overlaps(compact.box) })
        }
    }

    @Test fun stationHintBalancesItsVerticalGapAtDefaultFontScaleOnly() {
        val hint = Box(300.25f, 134.5f, 779.75f, 194.5f)
        val search = Box(56f, 270.5f, 1024f, 405f)
        val close = Box(923f, 124f, 1058f, 259f)
        val keepClear = listOf(search, close)
        val balanced = BubblePlacement.balanceStationHint(hint, 1080f, 134.5f, 1f, keepClear)
        assertEquals(hint.copy(top = 172.5f, bottom = 232.5f), balanced)
        assertEquals(hint, BubblePlacement.balanceStationHint(hint, 1080f, 134.5f, 2f, keepClear))
        val shifted = hint.copy(left = 297f, right = 776.5f)
        assertEquals(shifted, BubblePlacement.balanceStationHint(shifted, 1080f, 134.5f, 1f, keepClear))
    }

    @Test fun aBubbleTallerThanTheUsableAreaIsHeld() {
        val target = Box(40f, 1000f, 1040f, 1130f)
        val spot = BubblePlacement.place(target, 800f, 2400f, 1080f, 2340f, 22f, 22f, 27f, 27f, 33f, safeTop = 63f, safeBottom = 66f)
        assertFalse(spot.clear)
    }

    @Test fun aloneBubbleTallerThanTheUsableAreaIsHeld() {
        assertFalse(BubblePlacement.alone(800f, 2300f, 1080f, 2340f, 22f, safeTop = 63f, safeBottom = 66f).clear)
    }

    // ── 12/24 석주님 리뷰 ① 꼬리까지 포함한 가림 판정 ──

    private fun placeSmall(keepClear: List<Box>) = BubblePlacement.place(
        highlight = Box(120f, 300f, 200f, 355f), bubbleWidth = 288f, bubbleHeight = 54f,
        screenWidth = 320f, screenHeight = 640f, margin = 10f, gap = 8f,
        tailHeight = 10f, tailHalfWidth = 10f, corner = 12f, keepClear = keepClear,
    )

    @Test fun tailCoveringAKeepClearAreaMovesTheBubbleBelow() {
        // 석주님 재현 좌표: 위에 두면 몸통(228~282)은 비키지만 꼬리(282~292)가 보호 영역을 덮는다.
        val guard = Box(158f, 283f, 162f, 290f)
        val spot = placeSmall(listOf(guard))
        assertEquals(TailDirection.UP, spot.tail)
        assertEquals(373f, spot.box.top, 0.01f)
        assertTrue(spot.clear)
        assertFalse(spot.box.overlaps(guard))
        assertFalse(spot.tailArea!!.overlaps(guard))
    }

    @Test fun withoutTheGuardTheBubbleStaysAboveAndReportsItsTail() {
        val spot = placeSmall(emptyList())
        assertEquals(TailDirection.DOWN, spot.tail)
        assertEquals(228f, spot.box.top, 0.01f)
        assertEquals(Box(150f, 282f, 170f, 292f), spot.tailArea)
        assertTrue(spot.clear)
    }

    @Test fun whenOnlyTailsAndBandsAreBlockedTheBubbleIsHeld() {
        // 위 · 아래 자리는 꼬리만 덮고, 맨 위 · 맨 아래 띠는 몸통이 덮이면 안전한 자리가 없으므로 보류한다.
        val keep = listOf(
            Box(158f, 283f, 162f, 290f), // 위 자리의 꼬리
            Box(158f, 365f, 162f, 372f), // 아래 자리의 꼬리
            Box(0f, 10f, 320f, 64f),     // 맨 위 띠
            Box(0f, 576f, 320f, 630f),   // 맨 아래 띠
        )
        val spot = placeSmall(keep)
        assertFalse(spot.clear)
    }

    @Test
    fun `빈자리가 없으면 허용한 화면에서만 가장 적게 덮는 자리에 보인다`() {
        fun alone(buttons: List<Box>, overlap: Boolean) = BubblePlacement.alone(
            bubbleWidth = 900f, bubbleHeight = 160f, screenWidth = 1080f, screenHeight = 2340f, margin = 48f,
            keepClear = buttons, safeTop = 100f, safeBottom = 135f, allowOverlap = overlap,
        )
        // 배민 홈처럼 위에는 큰 검색 줄, 아래에는 탭이 조금 걸린다.
        val crowded = listOf(Box(0f, 100f, 1080f, 480f), Box(0f, 2100f, 1080f, 2205f))
        assertFalse("기존 화면은 지금처럼 보류한다", alone(crowded, overlap = false).clear)
        val spot = alone(crowded, overlap = true)
        assertTrue(spot.clear)
        assertTrue("덜 덮는 아래쪽", spot.box.top > 1170f)
        assertTrue("시스템 바는 가리지 않는다", spot.box.top >= 100f && spot.box.bottom <= 2205f)
        val free = listOf(Box(0f, 2000f, 1080f, 2205f))
        assertEquals("빈자리가 있으면 그대로 쓴다", alone(free, overlap = false), alone(free, overlap = true))
    }

    @Test
    fun `메뉴 화면에서는 담기와 가격을 비켜 가운데 빈자리에 둔다`() {
        fun alone(keep: List<Box>) = BubblePlacement.alone(
            bubbleWidth = 640f, bubbleHeight = 154f, screenWidth = 1080f, screenHeight = 2340f, margin = 27f,
            keepClear = keep, safeTop = 97f, safeBottom = 162f, allowInteriorGap = true, allowOverlap = true,
        )
        // S24 울트라의 메뉴 화면 실측(16:47). 마지막이 「담기」다.
        val add = Box(54f, 1968f, 1026f, 2120f)
        val menu = listOf(Box(40f, 130f, 135f, 250f), Box(680f, 130f, 1040f, 250f), Box(424f, 640f, 1014f, 690f),
            Box(68f, 705f, 325f, 785f), Box(68f, 831f, 639f, 899f), Box(68f, 975f, 162f, 1035f), Box(605f, 934f, 1012f, 1081f),
            Box(68f, 1165f, 162f, 1220f), Box(808f, 1165f, 1012f, 1220f), Box(50f, 1360f, 870f, 1475f), Box(50f, 1515f, 270f, 1565f), add)
        val spot = alone(menu)
        assertTrue(spot.clear)
        assertTrue("아무것도 덮지 않는다", menu.none { it.overlaps(spot.box) })
        val rows = List(18) { Box(0f, 97f + it * 120f, 1080f, 217f + it * 120f) }
        val full = alone(rows).box
        assertTrue("빈자리가 없으면 목록 가운데가 아니라 끝에 둔다", full.top == 124f || full.bottom == 2340f - 162f - 27f)
    }

    @Test
    fun `강조가 있어도 허용한 화면에서는 버튼이 가득할 때 말풍선이 보인다`() {
        val target = Box(600f, 620f, 910f, 740f)
        fun place(overlap: Boolean) = BubblePlacement.place(
            highlight = target, bubbleWidth = 970f, bubbleHeight = 154f, screenWidth = 1080f, screenHeight = 2244f,
            margin = 27f, gap = 24f, tailHeight = 30f, tailHalfWidth = 30f, corner = 36f,
            keepClear = listOf(Box(0f, 0f, 1080f, 600f), Box(0f, 760f, 1080f, 2244f)), safeBottom = 162f, allowOverlap = overlap,
        )
        assertFalse("기존 화면은 지금처럼 보류한다", place(overlap = false).clear)
        val spot = place(overlap = true)
        assertTrue(spot.clear)
        assertFalse("누를 곳은 덮지 않는다", spot.box.overlaps(target))
        assertTrue("폰 아래쪽 버튼을 덮지 않는다", spot.box.bottom <= 2244f - 162f)
    }

    @Test
    fun `창에 내비게이션 바 높이가 오지 않아도 화면에서 잰 만큼 비운다`() {
        // S24 울트라 실측: 창은 96~2340, 내비게이션 바는 2178부터인데 창으로 온 높이는 0이었다.
        assertEquals(162f, BubblePlacement.safeBottom(0f, windowBottom = 2340f, barTop = 2178f))
        assertEquals("창이 바 위에서 끝나면 더 비우지 않는다", 0f, BubblePlacement.safeBottom(0f, 2178f, 2178f))
        assertEquals("창으로 온 높이가 크면 그대로", 180f, BubblePlacement.safeBottom(180f, 2340f, 2178f))
        assertEquals(0f, BubblePlacement.safeBottom(0f, 2000f, 2178f))
    }
}
