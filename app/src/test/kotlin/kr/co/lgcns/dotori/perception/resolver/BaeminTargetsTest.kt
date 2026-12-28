package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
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
}
