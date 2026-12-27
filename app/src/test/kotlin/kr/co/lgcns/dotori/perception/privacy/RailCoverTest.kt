package kr.co.lgcns.dotori.perception.privacy

import android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
import android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.interaction.overlay.ToriButtonPlacement
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.resolver.ButtonHit
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.guidePosition
import org.junit.Assert.*
import org.junit.Test

class RailCoverTest {
    private val screen = RailTargets(1, PixelBox(0, 0, 1080, 2340), listOf(
        ButtonHit(RailControl.FROM, 3, PixelBox(101, 496, 472, 631)),
        ButtonHit(RailControl.TO, 4, PixelBox(602, 496, 979, 631)),
        ButtonHit(RailControl.SEARCH, 5, PixelBox(56, 1004, 1024, 1139)),
        ButtonHit(RailControl.DATE, 6, PixelBox(101, 683, 979, 818)),
        ButtonHit(RailControl.PEOPLE, 7, PixelBox(101, 830, 528, 965)),
        ButtonHit(RailControl.SEAT, 8, PixelBox(551, 830, 979, 965)),
    ))
    private val search = C1Target(5, "열차 조회")
    private fun button(density: Float): PixelBox {
        val spot = ToriButtonPlacement.start(1080, 2340, density)
        val size = ToriButtonPlacement.sizePx(density)
        return PixelBox(spot.x, spot.y, spot.x + size, spot.y + size)
    }

    private fun withTori(box: PixelBox, ownId: Int?, external: PixelBox? = null): RailTargets {
        val covers = buildList {
            if (coversRailWindow(5, 3, TYPE_ACCESSIBILITY_OVERLAY, 42, ownId)) add(box)
            if (external != null && coversRailWindow(4, 3, TYPE_ACCESSIBILITY_OVERLAY, 43, ownId)) add(external)
        }
        return screen.copy(covers = covers)
    }

    @Test fun initialButtonKeepsAllSixTargetsAtBothDensities() {
        val expected = requireNotNull(screen.homeFrame())
        assertEquals(6, expected.buttons.size)
        for (density in listOf(2.8125f, 3f)) {
            val box = button(density)
            assertEquals(setOf(5, 8), screen.hits.filter { it.bounds.overlaps(box) }.map { it.control.idx }.toSet())
            val actual = withTori(box, 42)
            assertEquals(expected, actual.homeFrame())
            assertEquals(screen.guidePosition(search, 1), actual.guidePosition(search, 1))
        }
    }

    @Test fun otherOverlayAtSameBoundsStillBlocksSendingAndHighlightUntilClosed() {
        val box = button(2.8125f)
        val blocked = withTori(box, 42, box)
        assertNull(blocked.homeFrame())
        assertEquals(Position.Hold.COVERED, blocked.guidePosition(search, 1))
        assertEquals(screen.homeFrame(), withTori(box, 42).homeFrame())
    }

    @Test fun popupCoveringOnlySeatRemovesOnlySeat() {
        val current = withTori(button(3f), 42, PixelBox(600, 850, 700, 950))
        assertEquals(requireNotNull(screen.homeFrame()).buttons - RailControl.SEAT, current.homeFrame()?.buttons)
        assertEquals(Position.Hold.COVERED, current.resolve(RailControl.SEAT, 1))
    }

    @Test fun unknownOrReplacedButtonNeverExemptsAnotherWindow() {
        for (id in listOf(null, -1, 99)) assertNull(withTori(button(3f), id).homeFrame())
        assertFalse(coversRailWindow(5, 3, TYPE_ACCESSIBILITY_OVERLAY, 44, 42, 44))
        assertTrue(coversRailWindow(5, 3, TYPE_ACCESSIBILITY_OVERLAY, 44, 42))
        assertTrue(coversRailWindow(5, 3, TYPE_ACCESSIBILITY_OVERLAY, 43, 42, 44))
        assertTrue(coversRailWindow(5, 3, TYPE_APPLICATION, 44, 42, 44))
        assertTrue(coversRailWindow(5, 3, TYPE_APPLICATION, 42, 42))
        assertTrue(coversRailWindow(5, 3, TYPE_ACCESSIBILITY_OVERLAY, -1, -1))
        assertFalse(coversRailWindow(2, 3, TYPE_APPLICATION, 43, null))
    }
}
