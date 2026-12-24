package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.*
import kr.co.lgcns.dotori.perception.privacy.RailControl
import kr.co.lgcns.dotori.perception.privacy.homeFrame
import org.junit.Assert.*
import org.junit.Test

internal data class PositionCase(val name: String, val screen: RailTargets, val expected: Position)

internal object PositionSamples {
    val parent = PixelBox(10, 100, 120, 160)
    val label = PixelBox(30, 110, 80, 140)
    val list = ScrollArea(PixelBox(0, 80, 320, 440), up = true, down = true)
    val button = ButtonHit(RailControl.FROM, 1, parent, list = list)
    val child = button.copy(child = label)
    val screen = RailTargets(7, PixelBox(0, 0, 320, 600), listOf(button, child,
        ButtonHit(RailControl.TO, 2, PixelBox(160, 100, 280, 160)),
        ButtonHit(RailControl.SEARCH, 3, PixelBox(10, 310, 280, 380))))
    fun withFrom(vararg hits: ButtonHit) = screen.copy(hits = hits.toList() + screen.hits.drop(2))
    private val above = button.copy(bounds = PixelBox(10, 20, 120, 80), visible = false)
    private val below = button.copy(bounds = PixelBox(10, 440, 120, 500), visible = false)
    val cases = listOf(
        PositionCase("visible", screen, Position.Highlight(parent)),
        PositionCase("label in parent", withFrom(child), Position.Highlight(parent)),
        PositionCase("above", withFrom(above), Position.Direction.ABOVE),
        PositionCase("below", withFrom(below), Position.Direction.BELOW),
        PositionCase("list end", withFrom(below.copy(list = list.copy(down = false))), Position.Hold.CLIPPED),
        PositionCase("unknown scroll", withFrom(above.copy(list = null)), Position.Hold.NOT_VISIBLE),
        PositionCase("duplicate", withFrom(button, button.copy(owner = 5, bounds = PixelBox(20, 200, 100, 250))), Position.Hold.AMBIGUOUS),
        PositionCase("same box different owner", withFrom(button, button.copy(owner = 5)), Position.Hold.AMBIGUOUS),
        PositionCase("other button overlaps", withFrom(button.copy(bounds = PixelBox(10, 100, 170, 160))), Position.Hold.AMBIGUOUS),
        PositionCase("covered", screen.copy(covers = listOf(PixelBox(100, 110, 130, 125))), Position.Hold.COVERED),
        PositionCase("edge contact", screen.copy(covers = listOf(PixelBox(120, 100, 150, 160))), Position.Highlight(parent)),
        PositionCase("partial clip", withFrom(button.copy(bounds = PixelBox(10, 60, 120, 100))), Position.Hold.CLIPPED),
        PositionCase("invisible", withFrom(button.copy(visible = false)), Position.Hold.NOT_VISIBLE),
        PositionCase("missing", withFrom(), Position.Hold.MISSING),
        PositionCase("invalid bounds", withFrom(button.copy(bounds = PixelBox(10, 90, 10, 160))), Position.Hold.INVALID),
        PositionCase("invalid label", withFrom(child.copy(child = PixelBox(0, 0, 10, 30))), Position.Hold.INVALID),
        PositionCase("scrolling", screen.copy(scrolling = true), Position.Hold.SCROLLING),
        PositionCase("changed window", screen.copy(window = 8), Position.Hold.STALE),
    )
}

class RailTargetsTest {
    @Test fun requiredButtonUnderPopupBlocksTheFrameButEdgeContactDoesNot() {
        val screen = PositionSamples.screen
        assertNull(screen.copy(covers = listOf(PixelBox(119, 100, 150, 160))).homeFrame())
        assertEquals(screen.homeFrame(), screen.copy(covers = listOf(PixelBox(120, 100, 150, 160))).homeFrame())
        assertNull(screen.copy(covers = listOf(PixelBox(0, 0, 0, 0))).homeFrame())
    }

    @Test fun optionalCoveredButtonAndItsLabelStayLocal() {
        val base = PositionSamples.screen
        val date = ButtonHit(RailControl.DATE, 4, PixelBox(10, 200, 120, 260),
            child = PixelBox(15, 210, 90, 230))
        val clear = base.copy(hits = base.hits + date)
        assertTrue(requireNotNull(clear.homeFrame()).buttons.containsKey(RailControl.DATE))
        val covered = clear.copy(covers = listOf(PixelBox(110, 210, 130, 240)))
        assertEquals(Position.Hold.COVERED, covered.resolve(RailControl.DATE, base.window))
        assertEquals(base.homeFrame(), covered.homeFrame())
    }

    @Test fun childIndexCannotUseAnInvisibleOrConflictingLabel() {
        val child = PositionSamples.child
        val hidden = PositionSamples.withFrom(PositionSamples.button, child.copy(visible = false))
        assertEquals(Position.Hold.MISSING, hidden.guidePosition(C1Target(103), 7))
        val conflict = PositionSamples.withFrom(child, child.copy(child = PixelBox(40, 110, 90, 140)))
        assertEquals(Position.Hold.AMBIGUOUS, conflict.guidePosition(C1Target(103), 7))
        assertNull(conflict.homeFrame())
    }

    @Test fun mixedVisibleAndOffscreenOwnersCannotSupplyAUniqueTarget() {
        val duplicate = PositionSamples.button.copy(owner = 9, visible = false,
            bounds = PixelBox(10, 460, 120, 510))
        val screen = PositionSamples.withFrom(PositionSamples.button, duplicate)
        assertEquals(Position.Hold.AMBIGUOUS, screen.guidePosition(C1Target(3), 7))
        assertNull(screen.homeFrame())
    }

    @Test fun normalAppUsesExpectedPositionForEverySample() {
        for ((name, screen, expected) in PositionSamples.cases) {
            assertEquals(name, expected, screen.guidePosition(C1Target(3, "출발"), 7))
        }
    }

    @Test fun textIndexNeedsLocalParentEvidence() {
        val target = C1Target(103, "출발")
        assertEquals(Position.Highlight(PositionSamples.parent), PositionSamples.screen.guidePosition(target, 7))
        assertEquals(Position.Hold.MISSING, PositionSamples.withFrom(PositionSamples.button).guidePosition(target, 7))
        assertEquals(Position.Hold.STALE, PositionSamples.screen.guidePosition(C1Target(3, "도착"), 7))
    }

    @Test fun rejectAmbiguousOwnerBeforeBuildingPayload() {
        val b = PositionSamples.button
        assertNull(PositionSamples.withFrom(b, b.copy(owner = 7)).homeFrame())
        val frame = requireNotNull(PositionSamples.screen.homeFrame())
        assertEquals(PositionSamples.parent.pixels(), frame.buttons[RailControl.FROM])
        assertEquals(PositionSamples.label.pixels(), frame.childBounds[RailControl.FROM])
    }

    @Test fun hiddenLabelsNeverEnterHomePayload() {
        val screen = PositionSamples.screen
        val hidden = PositionSamples.button.copy(owner = 5, control = RailControl.DATE, visible = false)
        val frame = requireNotNull(screen.copy(hits = screen.hits + hidden).homeFrame())
        assertFalse(frame.buttons.containsKey(RailControl.DATE))
    }
}
