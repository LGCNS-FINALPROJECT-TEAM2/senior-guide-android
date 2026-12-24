package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.privacy.homeFrame
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import kr.co.lgcns.dotori.perception.resolver.guidePosition
import org.junit.Assert.assertEquals
import org.junit.Test

class RailPositionComparisonTest {
    private val sent = requireNotNull(PositionSamples.screen.homeFrame())

    @Test fun popupBeforeAndAfterCaptureNeverProducesAHighlight() {
        val covered = PositionSamples.screen.copy(covers = listOf(PositionSamples.parent))
        assertEquals(null, covered.homeFrame())
        assertEquals(Position.Hold.COVERED, covered.probePosition(sent, 3))
        assertEquals(Position.Hold.COVERED, covered.guidePosition(C1Target(3, "출발"), sent.window))
    }

    @Test fun compareSameScreensAcrossBothEntryPoints() {
        for ((name, current, expected) in PositionSamples.cases) {
            val app = current.guidePosition(C1Target(3, "출발"), sent.window)
            val probe = current.probePosition(sent, 3)
            assertEquals(name, expected, app)
            assertEquals(name, app, probe)
            println("$name | $app | $probe")
        }
    }

    @Test fun probeRejectsUnsentChildAndMovedButton() {
        val current = PositionSamples.screen
        assertEquals(Position.Hold.MISSING, current.probePosition(sent, 103))
        val moved = PositionSamples.button.copy(bounds = PositionSamples.parent.copy(top = 101))
        assertEquals(Position.Hold.STALE, PositionSamples.withFrom(moved).probePosition(sent, 3))
    }
}
