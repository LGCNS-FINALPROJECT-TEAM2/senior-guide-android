package kr.co.lgcns.dotori.guide.highlight

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.collectBaeminScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BaeminHighlightTest {
    private val viewport = PixelBox(0, 0, 1080, 2340)
    // 긴 가게명 줄과 긴 옵션명 줄. 이름 글자는 각 줄 버튼 안에 있다.
    private val storeRow = PixelBox(0, 300, 1080, 620)
    private val storeName = PixelBox(40, 320, 1040, 460)
    private val optionRow = PixelBox(0, 1700, 1080, 1890)
    private val optionName = PixelBox(40, 1720, 1040, 1870)
    private val cartButton = PixelBox(906, 944, 1041, 1079)

    private fun screen(snapshot: String = "s1") = requireNotNull(collectBaeminScreen(snapshot, viewport, listOf(
        BaeminNode(null, viewport),
        BaeminNode(0, storeRow, clickable = true),
        BaeminNode(1, storeName, hasLabel = true),
        BaeminNode(0, cartButton, clickable = true),
        BaeminNode(0, optionRow, clickable = true),
        BaeminNode(4, optionName, hasLabel = true),
    )))

    @Test fun longStoreNameLabelHighlightsItsWholeRow() {
        val plan = planBaeminHighlight(screen(), C1Target(2), "s1") as BaeminHighlight.Show
        assertEquals(box(storeRow), plan.target)
        assertEquals("baemin-s1-2", plan.step)
    }

    @Test fun otherButtonsStayClearOfTheBubble() {
        val plan = planBaeminHighlight(screen(), C1Target(5), "s1") as BaeminHighlight.Show
        assertEquals(box(optionRow), plan.target)
        assertEquals(setOf(box(storeRow), box(cartButton)), plan.neighbors.toSet())
        assertEquals(setOf(box(storeRow), box(cartButton), box(optionRow)), plan.keepClear.toSet())
        assertTrue(box(optionRow) !in plan.neighbors)
    }

    @Test fun clickableTargetHighlightsItself() {
        val plan = planBaeminHighlight(screen(), C1Target(3), "s1") as BaeminHighlight.Show
        assertEquals(box(cartButton), plan.target)
    }

    @Test fun oldScreenResponseIsHeld() {
        assertEquals(BaeminHighlight.Hold(Position.Hold.STALE), planBaeminHighlight(screen("s2"), C1Target(2), "s1"))
    }

    @Test fun unknownNumberIsHeld() {
        assertEquals(BaeminHighlight.Hold(Position.Hold.MISSING), planBaeminHighlight(screen(), C1Target(99), "s1"))
    }

    @Test fun coveredTargetIsHeld() {
        val covered = requireNotNull(collectBaeminScreen("s1", viewport, listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, storeRow, clickable = true),
        ), covers = listOf(PixelBox(0, 500, 1080, 700))))
        assertEquals(BaeminHighlight.Hold(Position.Hold.COVERED), planBaeminHighlight(covered, C1Target(1), "s1"))
    }

    private fun box(p: PixelBox) = Box(p.left.toFloat(), p.top.toFloat(), p.right.toFloat(), p.bottom.toFloat())
}
