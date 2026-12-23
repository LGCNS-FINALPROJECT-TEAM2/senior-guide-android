package kr.co.lgcns.dotori.perception.scroll

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.RailControl
import kr.co.lgcns.dotori.perception.resolver.ButtonHit
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import org.junit.Assert.*
import org.junit.Test

class RailScrollIntegrationTest {
    private class Task(val due: Long, val run: () -> Unit, var cancelled: Boolean = false)
    private var now = 0L
    private val jobs = mutableListOf<Task>()
    private val timer = RetryTimer { delay, run ->
        val task = Task(now + delay, run)
        jobs.add(task)
        Cancelable { task.cancelled = true }
    }
    private fun advance(ms: Long) {
        now += ms
        jobs.filter { !it.cancelled && it.due <= now }.forEach {
            it.cancelled = true
            it.run()
        }
    }

    private var active = true
    private var reads = 0
    private var hidden = 0
    private var state = RailScreen.NONE
    private val shown = mutableListOf<PixelBox>()
    private val outcomes = mutableListOf<ScrollOutcome>()
    private val sample = PositionSamples
    private val moved = PixelBox(10, 180, 120, 240)
    private var screen: RailTargets? = sample.screen
    private var onPublish: () -> Unit = {}
    private val tracker = RailScreenTracker({ active }, { reads++; screen }, timer) {
        state = it
        onPublish()
    }
    private fun highlight(idx: Int = 3) = checkNotNull(tracker.readHome()).also {
        val result = tracker.showHighlight(C1Target(idx), it, { p -> shown.add(p.bounds) }, { hidden++ })
        assertTrue(result is Position.Highlight)
        reads = 0
    }
    private fun scroll(id: Int = 7) =
        assertTrue(tracker.routeScrollEvent(PrivacyGuard.RAIL, id, scrolled = true, content = false))

    @Test fun lastEventWinsDespiteContentChangesAndNoSecondReadForDrawing() {
        val old = highlight()
        scroll()
        assertEquals(1, hidden)
        advance(120)
        scroll()
        assertNull(tracker.readHome())
        assertEquals(Position.Hold.STALE, tracker.resolve(C1Target(3), old))
        advance(150)
        assertTrue(tracker.routeScrollEvent(PrivacyGuard.RAIL, 7, false, true))
        screen = sample.withFrom(sample.button.copy(bounds = moved))
        advance(49)
        assertEquals(0, reads)
        advance(1)
        assertEquals(1, reads)
        assertEquals(listOf(sample.parent, moved), shown)
        assertEquals(Position.Hold.STALE, tracker.resolve(C1Target(3), old))
        tracker.clear()
        assertEquals(2, hidden)
    }

    @Test fun waitDuringScrollReadsOnceWithoutRestoringAndNeedsFreshGuide() {
        val old = highlight()
        scroll()
        advance(199)
        tracker.setGuideWaiting(true)
        screen = sample.withFrom(sample.button.copy(bounds = moved))
        advance(1)
        assertEquals(1, reads)
        assertEquals(RailScreen.HOME, state)
        assertEquals(1, hidden)
        assertEquals(listOf(sample.parent), shown)
        tracker.setGuideWaiting(false)
        assertEquals(1, shown.size)
        assertEquals(Position.Hold.STALE, tracker.resolve(C1Target(3), old))
        highlight()
        assertEquals(listOf(sample.parent, moved), shown)
    }

    @Test fun leavingWaitBeforeTimerFiresDoesNotReviveOldTarget() {
        highlight()
        scroll()
        tracker.setGuideWaiting(true)
        tracker.setGuideWaiting(false)
        advance(200)
        assertEquals(1, reads)
        assertEquals(1, shown.size)
    }

    @Test fun repeatedWaitDismissesOnceAndBlocksBothDisplayPaths() {
        val frame = highlight()
        repeat(2) { tracker.setGuideWaiting(true) }
        assertEquals(1, hidden)
        assertSame(frame, tracker.readHome())
        assertFalse(tracker.showBubble(frame, { fail() }, { fail() }))
        assertEquals(Position.Hold.STALE, tracker.showHighlight(C1Target(3), frame, { fail() }, { fail() }))
        tracker.setGuideWaiting(false)
        assertTrue(tracker.showBubble(frame, {}, { hidden++ }))
        tracker.setGuideWaiting(true)
        tracker.clear()
        assertEquals(2, hidden)
    }

    @Test fun waitPreservesServerListChangeExactlyOnce() {
        assertTrue(tracker.observeServerScroll(highlight(), "s1", outcomes::add))
        tracker.setGuideWaiting(true)
        screen = sample.screen.copy(hits = sample.screen.hits +
            ButtonHit(RailControl.DATE, 4, PixelBox(10, 400, 150, 450)))
        advance(200)
        assertTrue(outcomes.single() is ScrollOutcome.ListChanged)
        assertEquals(1, reads)
        assertEquals(1, shown.size)
    }

    @Test fun waitWhilePublishingSettledFrameDropsRestore() {
        highlight()
        scroll()
        onPublish = {
            tracker.setGuideWaiting(true)
            tracker.setGuideWaiting(false)
        }
        advance(200)
        assertEquals(1, shown.size)
    }

    @Test fun waitThenScreenChangeDiscardsLateScrollCallback() {
        highlight()
        scroll()
        tracker.setGuideWaiting(true)
        tracker.changed("other", 9)
        jobs.single().run()
        assertEquals(0, reads)
        assertEquals(1, shown.size)
        assertEquals(1, hidden)
    }

    @Test fun scrollCancelsPending80msAndRejectsLateCallback() {
        tracker.scheduleRefresh(checkNotNull(tracker.changed(PrivacyGuard.RAIL, 7)))
        val ordinary = jobs.single()
        assertEquals(80L, ordinary.due)
        scroll()
        assertTrue(ordinary.cancelled)
        ordinary.run()
        advance(199)
        assertEquals(0, reads)
        advance(1)
        assertEquals(1, reads)
        assertEquals(RailScreen.HOME, state)
    }

    @Test fun normalRefreshStillWorksAfterScroll() {
        scroll()
        advance(200)
        tracker.scheduleRefresh(checkNotNull(tracker.changed(PrivacyGuard.RAIL, 7)))
        advance(79)
        assertEquals(1, reads)
        advance(1)
        assertEquals(2, reads)
    }

    @Test fun unsafePositionsNeverRestore() {
        for (case in sample.cases.filter { it.expected !is Position.Highlight }) {
            screen = sample.screen
            highlight()
            val before = shown.size
            scroll()
            screen = case.screen
            advance(200)
            assertEquals(case.name, before, shown.size)
            assertEquals(case.name, 1, reads)
        }
    }

    @Test fun formerlyValidChildMustStillExist() {
        highlight(103)
        scroll()
        screen = sample.withFrom(sample.button)
        advance(200)
        assertEquals(RailScreen.HOME, state)
        assertEquals(1, shown.size)
    }

    @Test fun protectedOrUnreadableScreenDropsBinding() {
        highlight()
        scroll()
        screen = null
        advance(200)
        assertEquals(RailScreen.NONE, state)
        screen = sample.screen
        scroll()
        advance(200)
        assertEquals(1, shown.size)
    }

    @Test fun stationTransitionNeverReusesHomeCoordinates() {
        highlight()
        scroll()
        screen = sample.screen.copy(station = true, hits = emptyList())
        advance(200)
        assertEquals(1, shown.size)
        assertEquals(RailScreen.STATION, state)
    }

    @Test fun newWindowCannotRestoreEvenWhenButtonsMatch() {
        highlight()
        scroll(8)
        screen = sample.screen.copy(window = 8)
        advance(200)
        assertEquals(1, shown.size)
        assertEquals(8, tracker.trackedWindow)
    }

    @Test fun otherAppAndWindowRemovalCancelPendingRead() {
        highlight()
        scroll()
        assertFalse(tracker.routeScrollEvent("other", 7, true, false))
        assertNull(tracker.changed("other", 7))
        jobs.last().run()
        advance(200)
        assertEquals(0, reads)
        scroll()
        tracker.windowChanged(7, false, true) { null }
        advance(200)
        assertEquals(0, reads)
    }

    @Test fun sessionEndOrLostAccessCancelsEvenLateWork() {
        highlight()
        scroll()
        tracker.clear()
        jobs.single().run()
        advance(200)
        assertEquals(0, reads)
        scroll()
        active = false
        advance(200)
        assertEquals(0, reads)
        assertEquals(1, shown.size)
    }

    @Test fun standaloneBubbleIsHiddenAndNotReplayed() {
        var bubbles = 0
        tracker.showBubble(checkNotNull(tracker.readHome()), { bubbles++ }, { hidden++ })
        scroll()
        advance(200)
        assertEquals(1, hidden)
        assertEquals(1, bubbles)
    }

    @Test fun serverMovementUsesVisibleKeysAndNeverReplaysOldDisplay() {
        val old = highlight()
        assertTrue(tracker.observeServerScroll(old, "s1", outcomes::add))
        assertFalse(tracker.observeServerScroll(old, "s2", outcomes::add))
        scroll()
        screen = sample.screen.copy(hits = sample.screen.hits +
            ButtonHit(RailControl.DATE, 4, PixelBox(10, 400, 150, 450)))
        advance(200)
        assertNotEquals("s1", (outcomes.single() as ScrollOutcome.ListChanged).snapshotId)
        assertEquals(1, reads)
        assertEquals(1, shown.size)
    }

    @Test fun sameButtonsWithNewCoordinatesAreNotServerListMovement() {
        val old = highlight()
        assertTrue(tracker.observeServerScroll(old, "s1", outcomes::add))
        screen = sample.withFrom(sample.button.copy(bounds = moved))
        advance(200)
        assertEquals(ScrollOutcome.NoMovement, outcomes.single())
        assertFalse(tracker.observeServerScroll(old, "s1", outcomes::add))
    }

    @Test fun serverReadFailureAndSessionCancellationAreDistinct() {
        val old = highlight()
        tracker.observeServerScroll(old, "s1", outcomes::add)
        screen = null
        advance(200)
        assertEquals(ScrollOutcome.Unavailable, outcomes.single())
        screen = sample.screen
        tracker.observeServerScroll(highlight(), "s2", outcomes::add)
        tracker.clear()
        advance(200)
        assertEquals(1, outcomes.size)
    }
}
