package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.privacy.PayloadValidator
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.homeFrame
import kr.co.lgcns.dotori.perception.resolver.LocalLabel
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

    @Test fun labelsAreLocalForBothWireContracts() {
        val original = PositionSamples.screen
        val local = original.copy(labels = listOf(LocalLabel("local-only-36", PositionSamples.parent)))
        val expected = requireNotNull(original.homeFrame())
        val actual = requireNotNull(local.homeFrame())
        for (contract in PayloadValidator.Contract.entries) {
            assertEquals(PayloadValidator.screen(expected, contract), PayloadValidator.screen(actual, contract))
        }
        assertFalse(local.toString().contains("local-only-36"))
    }

    @Test fun onlyFreshScreensReachLocalGuideAndOnlyHomeReachesTransport() {
        val seen = mutableListOf<RailTargets?>()
        var homes = 0
        tracker.onStable = { seen.add(it) }
        fun schedule() = checkNotNull(tracker.changed(PrivacyGuard.RAIL) { homes++ })
        val stale = schedule()
        schedule().invoke()
        input = PositionSamples.screen.copy(station = true)
        schedule().invoke()
        stale()
        assertEquals(listOf(PositionSamples.screen, input), seen)
        assertEquals(1, homes)
        tracker.changed(PrivacyGuard.RAIL) { tracker.clear() }?.let {
            input = PositionSamples.screen
            it()
        }
        assertEquals(2, seen.size)
    }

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

    @Test fun onlyLatestBoundsOnActiveWindowCanResumeFirstRequest() {
        val frames = mutableListOf<kr.co.lgcns.dotori.perception.privacy.RailFrame>()
        val id = PositionSamples.screen.window
        fun schedule(activeId: Int) =
            tracker.windowChanged(id, true, false, { frames.add(it) }) { activeId }!!
        val initial = tracker.changed(PrivacyGuard.RAIL, id) { frames.add(it) }!!
        schedule(id + 1).invoke()
        val stale = schedule(id)
        val latest = schedule(id)
        initial()
        stale()
        assertEquals(0, reads)
        latest()
        assertEquals(1, reads)
        val first = frames.single()
        tracker.showBubble(first, {}, {})
        assertEquals(1, frames.size)
        input = PositionSamples.screen.copy(station = true)
        schedule(id).invoke()
        assertEquals(RailScreen.STATION, state)
        assertEquals(1, frames.size)
        assertEquals(Position.Hold.STALE, tracker.resolve(from, first))
    }

    @Test fun homeContentKeepsItsHintUntilOneFreshReadFindsAChangedScreen() {
        val id = PositionSamples.screen.window
        var pending: (() -> Unit)? = null
        val timer = RetryTimer { _, action ->
            check(pending == null)
            pending = action
            Cancelable { pending = null }
        }
        val owner = RailScreenTracker({ active }, { reads++; input }, timer) { state = it }
        owner.changed(PrivacyGuard.RAIL, id)!!.invoke()
        val home = checkNotNull(owner.latestHome)
        var hidden = 0
        assertTrue(owner.showBubble(home, {}, { hidden++ }))
        val initialReads = reads
        fun runPending() {
            val task = checkNotNull(pending)
            pending = null
            task()
        }

        assertFalse(owner.refreshHomeContent(id + 1) {})
        assertTrue(owner.refreshHomeContent(id) {})
        assertTrue(owner.refreshHomeContent(id) {})
        assertEquals(initialReads, reads)
        assertEquals(0, hidden)
        runPending()
        assertEquals(initialReads + 1, reads)
        assertEquals(0, hidden)

        input = PositionSamples.screen.copy(station = true)
        assertTrue(owner.refreshHomeContent(id) {})
        runPending()
        assertEquals(RailScreen.STATION, state)
        assertEquals(1, hidden)

        assertTrue(owner.refreshHomeContent(id) {})
        owner.changed("example.other", id + 1)
        assertNull(pending)
        assertFalse(owner.refreshHomeContent(id) {})
    }

    private fun bounds(id: Int, current: Int? = id) =
        tracker.windowChanged(id, boundsChanged = true, removed = false) { current }

    @Test fun finalBoundsRecoverHomeAfterEmptyViewportWithoutReusingFirstFrame() {
        val valid = PositionSamples.screen
        input = valid.copy(viewport = valid.viewport.copy(right = valid.viewport.left))
        tracker.changed(PrivacyGuard.RAIL, valid.window)!!.invoke()
        assertEquals(RailScreen.NONE, state)
        val first = bounds(valid.window)!!
        val last = bounds(valid.window)!!
        input = valid
        first()
        assertEquals(1, reads)
        last()
        assertEquals(2, reads)
        assertEquals(RailScreen.HOME, state)
        val old = tracker.readHome()!!
        bounds(valid.window)!!.invoke()
        assertEquals(Position.Hold.STALE, tracker.resolve(from, old))
    }

    @Test fun windowAddedMayCancelInitialReadButBoundsCanRecoverSameWindow() {
        val id = PositionSamples.screen.window
        val pending = tracker.changed(PrivacyGuard.RAIL, id)!!
        assertNull(tracker.windowChanged(id, false, false) { error("not a bounds change") })
        pending()
        assertEquals(0, reads)
        bounds(id)!!.invoke()
        assertEquals(RailScreen.HOME, state)
    }

    @Test fun unknownRemovedInactiveAndProtectedWindowsNeverTriggerCollection() {
        assertNull(bounds(7))
        tracker.changed(PrivacyGuard.RAIL, 7)
        assertNull(bounds(8))
        bounds(7, null)!!.invoke()
        bounds(7, 8)!!.invoke()
        assertNull(tracker.windowChanged(7, true, true) { 7 })
        assertNull(bounds(7))
        tracker.changed(PrivacyGuard.RAIL, 7)
        val stale = bounds(7)!!
        tracker.changed("example.other", 7)
        stale()
        assertNull(bounds(7))
        tracker.changed(PrivacyGuard.RAIL, 7)
        val closing = bounds(7)!!
        tracker.clear()
        closing()
        assertNull(bounds(7))
        assertEquals(0, reads)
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
