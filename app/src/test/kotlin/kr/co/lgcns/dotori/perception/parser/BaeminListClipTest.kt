package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** 수집 단계에서 줄마다 자기를 담은 세로 목록을 붙이는지(12/29 석주님 리뷰, 하단 잘린 줄 CLIPPED). */
class BaeminListClipTest {
    private val viewport = PixelBox(0, 0, 1080, 2400)
    private val header = BaeminNode(parentIndex = 0, bounds = PixelBox(0, 0, 1080, 200), clickable = true)

    private fun screen(down: Boolean) = requireNotNull(collectBaeminScreen(
        "screen-1", viewport,
        listOf(
            BaeminNode(parentIndex = null, bounds = viewport),
            header,
            BaeminNode(parentIndex = 0, bounds = PixelBox(0, 200, 1080, 2400), scrollUp = true, scrollDown = down),
            BaeminNode(parentIndex = 2, bounds = PixelBox(0, 1486, 1080, 1964), clickable = true),
            BaeminNode(parentIndex = 3, bounds = PixelBox(40, 1520, 600, 1580), hasLabel = true),
            BaeminNode(parentIndex = 2, bounds = PixelBox(0, 1964, 1080, 2400), clickable = true),
            BaeminNode(parentIndex = 5, bounds = PixelBox(40, 2000, 600, 2060), hasLabel = true),
        ),
    ))

    @Test fun rowsInsideTheScrollingListCarryThatList() {
        val current = screen(down = true)
        val list = ScrollArea(PixelBox(0, 200, 1080, 2400), up = true, down = true)
        assertEquals(list, current.candidates.single { it.idx == 3 }.list)
        assertEquals(list, current.candidates.single { it.idx == 5 }.list)
        assertNull(current.candidates.single { it.idx == 1 }.list)
    }

    @Test fun rowCutByTheScreenBottomIsHeldWhileFullRowsStayHighlighted() {
        val current = screen(down = true)
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(6), "screen-1"))
        assertEquals(Position.Highlight(PixelBox(0, 1486, 1080, 1964)), current.guidePosition(C1Target(4), "screen-1"))
        assertEquals(Position.Highlight(PixelBox(0, 0, 1080, 200)), current.guidePosition(C1Target(1), "screen-1"))
    }

    @Test fun lastRowAtTheEndOfTheListIsHighlighted() {
        val current = screen(down = false)
        assertEquals(Position.Highlight(PixelBox(0, 1964, 1080, 2400)), current.guidePosition(C1Target(6), "screen-1"))
    }

    @Test fun nestedListUsesTheVisiblePartOfBothLists() {
        val current = requireNotNull(collectBaeminScreen(
            "screen-1", viewport,
            listOf(
                BaeminNode(parentIndex = null, bounds = viewport),
                BaeminNode(parentIndex = 0, bounds = PixelBox(0, 200, 1080, 2400), scrollDown = true),
                BaeminNode(parentIndex = 1, bounds = PixelBox(0, 1000, 1080, 2600), scrollDown = true),
                BaeminNode(parentIndex = 2, bounds = PixelBox(0, 2200, 1080, 2400), clickable = true),
            ),
        ))
        val row = current.candidates.single { it.idx == 3 }
        assertEquals(PixelBox(0, 1000, 1080, 2400), row.list?.bounds)
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(3), "screen-1"))
    }

    // 12/29 석주님 3차 리뷰
    @Test fun fullyVisibleRowFlushWithTheListBottomIsHighlighted() {
        val current = requireNotNull(collectBaeminScreen(
            "screen-1", viewport,
            listOf(
                BaeminNode(parentIndex = null, bounds = viewport),
                BaeminNode(parentIndex = 0, bounds = PixelBox(0, 200, 1080, 2400), scrollDown = true),
                // 높이 436짜리 행이 목록 아래 끝(2400)에 딱 맞닿음. 원래 높이도 436이라 잘리지 않음.
                BaeminNode(parentIndex = 1, bounds = PixelBox(0, 1964, 1080, 2400), clickable = true,
                    fullWidth = 1080, fullHeight = 436),
            ),
        ))
        assertEquals(Position.Highlight(PixelBox(0, 1964, 1080, 2400)), current.guidePosition(C1Target(2), "screen-1"))
    }

    @Test fun rowCutByAnOuterListIsHeldWhenTheInnerListHasEnded() {
        val current = requireNotNull(collectBaeminScreen(
            "screen-1", viewport,
            listOf(
                BaeminNode(parentIndex = null, bounds = viewport),
                BaeminNode(parentIndex = 0, bounds = PixelBox(0, 200, 1080, 2400), scrollDown = true),
                // 안쪽 목록은 끝까지 내려와 더 스크롤되지 않음. 행은 바깥 목록(화면) 아래에서 잘려 478 중 300만 보임.
                BaeminNode(parentIndex = 1, bounds = PixelBox(0, 1500, 1080, 2400), scrollUp = true),
                BaeminNode(parentIndex = 2, bounds = PixelBox(0, 2100, 1080, 2400), clickable = true,
                    fullWidth = 1080, fullHeight = 478),
            ),
        ))
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(3), "screen-1"))
    }

    @Test fun sameNumbersAndBoundsWithADifferentMenuAreADifferentScreen() {
        fun read(labelKey: Int) = requireNotNull(collectBaeminScreen(
            "screen-1", viewport,
            listOf(
                BaeminNode(parentIndex = null, bounds = viewport),
                BaeminNode(parentIndex = 0, bounds = PixelBox(0, 400, 1080, 800), clickable = true),
                BaeminNode(parentIndex = 1, bounds = PixelBox(40, 420, 600, 480), hasLabel = true, labelKey = labelKey),
            ),
        ))
        val before = read(labelKey = 11)
        val after = read(labelKey = 22)
        assertFalse(before.candidates == after.candidates)
        assertFalse(before.matches(after))
        assertEquals(before.candidates.map { it.idx to it.bounds }, after.candidates.map { it.idx to it.bounds })
    }
}
