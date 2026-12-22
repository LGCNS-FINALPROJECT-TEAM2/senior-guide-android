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

    @Test fun onlyTheLatestHomePublishesARequestFrame() {
        val frames = mutableListOf<kr.co.lgcns.dotori.perception.privacy.RailFrame>()
        fun schedule() = checkNotNull(tracker.changed(PrivacyGuard.RAIL) { frames.add(it) })
        val stale = schedule()
        schedule().invoke()
        stale()
        assertEquals(1, reads)
        val frame = frames.single()
        assertEquals(Position.Highlight(PositionSamples.parent), tracker.resolve(from, frame))
        input = PositionSamples.screen.copy(station = true)
        schedule().invoke()
        assertEquals(RailScreen.STATION, state)
        assertEquals(1, frames.size)
        assertEquals(Position.Hold.STALE, tracker.resolve(from, frame))
    }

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

    @Test fun clearRemovesOverlayOnceBeforeAnyDelayedRead() {
        val frame = checkNotNull(tracker.readHome())
        val calls = mutableListOf<String>()
        tracker.showHighlight(from, frame, { calls.add("show") }, { calls.add("hide") })
        val pending = update()
        assertEquals(listOf("show", "hide"), calls)
        tracker.clear()
        pending()
        assertEquals(listOf("show", "hide"), calls)
    }

    @Test fun lateResultCannotReplaceOrDismissNewHighlight() {
        val old = checkNotNull(tracker.readHome())
        update().invoke()
        val fresh = checkNotNull(tracker.readHome())
        var visible = false
        tracker.showHighlight(from, fresh, { visible = true }, { visible = false })
        assertTrue(visible)
        assertEquals(Position.Hold.STALE, tracker.showHighlight(from, old, { fail() }, { fail() }))
        assertTrue(visible)
        active = false
        tracker.clear()
        assertFalse(visible)
    }

    @Test fun protectedReadDismissesExistingHighlight() {
        val frame = checkNotNull(tracker.readHome())
        var hides = 0
        tracker.showHighlight(from, frame, {}, { hides++ })
        input = null
        assertNull(tracker.readHome())
        assertEquals(1, hides)
    }
}
