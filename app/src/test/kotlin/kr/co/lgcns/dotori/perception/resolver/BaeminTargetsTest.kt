package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import org.junit.Assert.assertEquals
import org.junit.Test

class BaeminTargetsTest {
    private val viewport = PixelBox(0, 0, 400, 800)
    private val button = BaeminCandidate(11, PixelBox(20, 200, 380, 260), clickable = true)
    private val other = button.copy(idx = 27, bounds = PixelBox(20, 300, 380, 360))
    private val label = BaeminCandidate(
        idx = 12,
        bounds = PixelBox(30, 215, 150, 245),
        clickable = false,
        parentIdx = button.idx,
    )

    @Test fun onlyTheReturnedIndexSuppliesItsCurrentCoordinates() {
        val current = BaeminTargets("screen-1", viewport, listOf(other, button))
        assertEquals(Position.Highlight(button.bounds), current.guidePosition(C1Target(11), "screen-1"))
        assertEquals(Position.Highlight(other.bounds), current.guidePosition(C1Target(27), "screen-1"))
    }

    @Test fun numbersOutsideTheSentCandidateSetReturnNoCoordinates() {
        val current = BaeminTargets("screen-1", viewport, listOf(other, button))
        for (idx in listOf(-1, 0, 12, 28, Int.MAX_VALUE)) {
            assertEquals(Position.Hold.MISSING, current.guidePosition(C1Target(idx), "screen-1"))
        }
    }

    @Test fun duplicateNumbersAreRejectedEvenWhenTheirCoordinatesAreEqual() {
        for (duplicate in listOf(other.copy(idx = button.idx), button)) {
            val current = BaeminTargets("screen-1", viewport, listOf(button, duplicate))
            assertEquals(Position.Hold.AMBIGUOUS, current.guidePosition(C1Target(11), "screen-1"))
        }
    }

    @Test fun reusedIndexCannotApplyAnOldResponseAfterScreenChange() {
        val moved = button.copy(bounds = other.bounds)
        val current = BaeminTargets("screen-2", viewport, listOf(moved))
        assertEquals(Position.Hold.STALE, current.guidePosition(C1Target(11), "screen-1"))
        assertEquals(Position.Highlight(moved.bounds), current.guidePosition(C1Target(11), "screen-2"))

        val returned = BaeminTargets("screen-3", viewport, listOf(button))
        assertEquals(Position.Hold.STALE, returned.guidePosition(C1Target(11), "screen-1"))
    }

    @Test fun aLabelUsesOnlyItsUniqueClickableParentOnTheCurrentScreen() {
        val current = BaeminTargets("screen-1", viewport, listOf(button, label))
        assertEquals(Position.Highlight(button.bounds), current.guidePosition(C1Target(12), "screen-1"))

        val missingParent = BaeminTargets("screen-1", viewport, listOf(label, other))
        assertEquals(Position.Hold.MISSING, missingParent.guidePosition(C1Target(12), "screen-1"))

        val duplicateParent = BaeminTargets("screen-1", viewport, listOf(button, button, label))
        assertEquals(Position.Hold.AMBIGUOUS, duplicateParent.guidePosition(C1Target(12), "screen-1"))

        val unrelated = label.copy(parentIdx = other.idx)
        val wrongParent = BaeminTargets("screen-1", viewport, listOf(button, other, unrelated))
        assertEquals(Position.Hold.INVALID, wrongParent.guidePosition(C1Target(12), "screen-1"))
    }

    @Test fun disabledInvisibleAndClippedButtonsCannotBeHighlighted() {
        val cases = listOf(
            button.copy(enabled = false) to Position.Hold.INVALID,
            button.copy(visible = false) to Position.Hold.NOT_VISIBLE,
            button.copy(bounds = button.bounds.copy(bottom = 810)) to Position.Hold.CLIPPED,
        )
        for ((candidate, expected) in cases) {
            val current = BaeminTargets("screen-1", viewport, listOf(candidate))
            assertEquals(expected, current.guidePosition(C1Target(11), "screen-1"))
        }

        val hiddenParent = BaeminTargets("screen-1", viewport, listOf(button.copy(visible = false), label))
        assertEquals(Position.Hold.NOT_VISIBLE, hiddenParent.guidePosition(C1Target(12), "screen-1"))
    }

    @Test fun scrollAndMissingSnapshotCannotReturnCoordinates() {
        val moving = BaeminTargets("screen-1", viewport, listOf(button), scrolling = true)
        assertEquals(Position.Hold.SCROLLING, moving.guidePosition(C1Target(11), "screen-1"))

        val unbound = BaeminTargets("", viewport, listOf(button))
        assertEquals(Position.Hold.STALE, unbound.guidePosition(C1Target(11), ""))
    }

    // 12/29 석주님 리뷰: 접근성 좌표는 보이는 부분만 주므로, 목록 끝에 걸쳐 잘린 줄은 목록 가장자리로 판단한다.
    private val list = PixelBox(0, 100, 400, 800)

    @Test fun rowCutAtTheBottomOfAListThatScrollsFurtherIsClipped() {
        val cut = button.copy(bounds = PixelBox(20, 700, 380, 800), list = ScrollArea(list, up = false, down = true))
        val current = BaeminTargets("screen-1", viewport, listOf(cut, label.copy(bounds = PixelBox(30, 710, 150, 740))))
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(11), "screen-1"))
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(12), "screen-1"))
    }

    @Test fun rowCutAtTheTopOfAListThatScrollsBackIsClipped() {
        val cut = button.copy(bounds = PixelBox(20, 100, 380, 160), list = ScrollArea(list, up = true, down = true))
        val current = BaeminTargets("screen-1", viewport, listOf(cut))
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(11), "screen-1"))
    }

    @Test fun lastRowTouchingTheEdgeOfAListThatCannotScrollIsHighlighted() {
        val last = button.copy(bounds = PixelBox(20, 700, 380, 800), list = ScrollArea(list, up = true, down = false))
        val first = other.copy(bounds = PixelBox(20, 100, 380, 160), list = ScrollArea(list, up = false, down = true))
        val current = BaeminTargets("screen-1", viewport, listOf(last, first))
        assertEquals(Position.Highlight(last.bounds), current.guidePosition(C1Target(11), "screen-1"))
        assertEquals(Position.Highlight(first.bounds), current.guidePosition(C1Target(27), "screen-1"))
    }

    @Test fun fullyVisibleRowInsideAScrollingListIsHighlighted() {
        val middle = button.copy(list = ScrollArea(list, up = true, down = true))
        val current = BaeminTargets("screen-1", viewport, listOf(middle))
        assertEquals(Position.Highlight(middle.bounds), current.guidePosition(C1Target(11), "screen-1"))
    }

    @Test fun listEdgeIsTheVisiblePartOfTheListNotItsFullBounds() {
        // 목록이 화면 아래로 넘어가도(800 너머) 보이는 끝은 화면 끝이다.
        val tall = ScrollArea(PixelBox(0, 100, 400, 1200), up = false, down = true)
        val cut = button.copy(bounds = PixelBox(20, 740, 380, 800), list = tall)
        val inside = other.copy(bounds = PixelBox(20, 600, 380, 700), list = tall)
        val current = BaeminTargets("screen-1", viewport, listOf(cut, inside))
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(11), "screen-1"))
        assertEquals(Position.Highlight(inside.bounds), current.guidePosition(C1Target(27), "screen-1"))
    }

    // 12/29 석주님 3차 리뷰: 원래 크기를 알면 가장자리 규칙 대신 크기로 판단한다.
    @Test fun rowTouchingTheListBottomIsHighlightedWhenItKeepsItsFullSize() {
        val whole = button.copy(bounds = PixelBox(20, 700, 380, 800), cut = false,
            list = ScrollArea(list, up = false, down = true))
        val current = BaeminTargets("screen-1", viewport, listOf(whole))
        assertEquals(Position.Highlight(whole.bounds), current.guidePosition(C1Target(11), "screen-1"))
    }

    @Test fun rowSmallerThanItsFullSizeIsClippedEvenAwayFromTheListEdge() {
        // 안쪽 목록은 끝에 닿았지만 바깥 목록에 잘린 경우처럼, 가장자리 규칙으로는 못 잡는 잘림.
        val cutByOuter = button.copy(cut = true, list = ScrollArea(list, up = true, down = false))
        val current = BaeminTargets("screen-1", viewport, listOf(cutByOuter))
        assertEquals(Position.Hold.CLIPPED, current.guidePosition(C1Target(11), "screen-1"))
    }
}
