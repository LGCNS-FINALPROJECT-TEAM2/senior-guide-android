package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import org.junit.Assert.assertEquals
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
}
