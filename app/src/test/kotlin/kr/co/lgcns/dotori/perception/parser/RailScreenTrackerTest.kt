package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.isStationTitle
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import org.junit.Assert.*
import org.junit.Test

class RailScreenTrackerTest {
    private var active = true
    private var reads = 0
    private var input: RailTargets? = PositionSamples.screen
    private var state = RailScreen.NONE
    private val tracker = RailScreenTracker({ active }, { reads++; input }) { state = it }
    private val from = C1Target(3)
    private fun update() = checkNotNull(tracker.changed(PrivacyGuard.RAIL))

    @Test fun explicitStartRequired() {
        active = false
        assertNull(tracker.changed(PrivacyGuard.RAIL))
        assertNull(tracker.readHome())
        assertEquals(0, reads)
    }

    @Test fun stationDiscardsHomeEvenWhenWindowIdAndBackgroundButtonsRemain() {
        update().invoke()
        val home = checkNotNull(tracker.readHome())
        assertEquals(Position.Highlight(PositionSamples.parent), tracker.resolve(from, home))
        input = PositionSamples.screen.copy(station = true)
        val pending = update()
        assertEquals(RailScreen.NONE, state)
        assertEquals(Position.Hold.STALE, tracker.resolve(from, home))
        pending()
        assertEquals(RailScreen.STATION, state)
        assertNull(tracker.readHome())
        input = PositionSamples.screen
        update().invoke()
        assertEquals(RailScreen.HOME, state)
        assertEquals(Position.Hold.STALE, tracker.resolve(from, home))
    }

    @Test fun unrelatedWindowsCancelPendingReadWithoutCollecting() {
        for (pkg in listOf("kr.co.lgcns.dotori", "example.other", null)) {
            val pending = update()
            assertNull(tracker.changed(pkg))
            pending()
        }
        assertEquals(0, reads)
        assertEquals(RailScreen.NONE, state)
    }

    @Test fun protectedOrUnreadableTreeCannotKeepHome() {
        val home = checkNotNull(tracker.readHome())
        input = null
        update().invoke()
        assertEquals(RailScreen.NONE, state)
        assertNull(tracker.readHome())
        assertEquals(Position.Hold.STALE, tracker.resolve(from, home))
    }

    @Test fun closeAndRestartCannotRevivePendingWork() {
        val home = checkNotNull(tracker.readHome())
        val pending = update()
        active = false
        tracker.clear()
        assertNull(tracker.readHome())
        active = true
        pending()
        assertEquals(1, reads)
        assertEquals(Position.Hold.STALE, tracker.resolve(from, home))
    }

    @Test fun permissionLostBeforeResponse() {
        val home = checkNotNull(tracker.readHome())
        active = false
        assertEquals(Position.Hold.STALE, tracker.resolve(from, home))
        assertEquals(1, reads)
        assertEquals(RailScreen.NONE, state)
    }

    @Test fun onlyLastChangeReadsAndChangedWindowRejectsLateResponse() {
        val first = update()
        val second = update()
        first()
        second()
        assertEquals(1, reads)
        val home = checkNotNull(tracker.readHome())
        input = PositionSamples.screen.copy(window = 42)
        assertEquals(Position.Hold.STALE, tracker.resolve(from, home))
    }

    @Test fun onlyFixedStationHeadingsQualify() {
        assertTrue(isStationTitle("출발역 선택"))
        assertTrue(isStationTitle("도착역 선택"))
        assertFalse(isStationTitle("출발역 서울 선택"))
        assertFalse(isStationTitle("역 이름 또는 초성 입력"))
    }
}
