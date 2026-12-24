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

    @Test fun settledHomeUsesOnlyOneRendererWithFreshBounds() {
        val movement = mutableListOf<Boolean>()
        var localTurns = 0
        tracker.onMoving = { movement += it }
        tracker.onStable = { localTurns++ }
        highlight()
        scroll()
        screen = sample.withFrom(sample.button.copy(bounds = moved))
        advance(200)
        assertEquals(listOf(true, false), movement)
        assertEquals(moved.pixels(), tracker.latestHome?.buttons?.get(RailControl.FROM))
        assertEquals(0, localTurns)
        assertEquals(listOf(sample.parent, moved), shown)
        tracker.clear()
        scroll()
        advance(200)
        assertEquals(1, localTurns)
    }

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

    private val keys = RailItemKeys()
    private val viewport = PixelBox(0, 0, 1080, 2400)
    private fun listPage(vararg labels: String, row: Int? = null, box: PixelBox = moved,
                         window: Int = 7, covers: List<PixelBox> = emptyList()): RailTargets {
        val entries = VisibleRailList(keys)
        labels.forEach { entries.label(it); entries.entry(1, box, it) }
        if (row != null) entries.index(1, box, row, 0)
        val station = labels.any { it.endsWith("역 선택") }
        return RailTargets(window, viewport, emptyList(), station = station,
            visibleList = entries.finish(window, viewport, covers, station))
    }

    private fun beginList() {
        val before = checkNotNull(tracker.readScrollList())
        assertTrue(tracker.observeServerScroll(before, "old", outcomes::add))
        assertFalse(tracker.observeServerScroll(before, "old", outcomes::add))
        reads = 0
    }

    @Test fun changedTrainWithSameLayoutReportsOneNewSnapshotAfterLastEvent() {
        screen = listPage("조회옵션", "새로고침", "KTX 101", "KTX 103")
        beginList()
        advance(170)
        scroll()
        screen = listPage("조회옵션", "새로고침", "KTX 103", "KTX 105")
        advance(199)
        assertEquals(0, reads)
        advance(1)
        jobs.forEach { it.run() }
        assertEquals(1, reads)
        val report = checkNotNull(outcomes.single().report("old"))
        assertEquals("NONE", report.stuck)
        assertNotEquals("old", report.snapshotId)
    }

    @Test fun blankTrainLabelsUseCollectionRows() {
        screen = listPage("조회옵션", "새로고침", row = 4)
        beginList()
        screen = listPage("조회옵션", "새로고침", row = 5)
        advance(200)
        assertTrue(outcomes.single() is ScrollOutcome.ListChanged)
    }

    @Test fun unchangedSeatWithoutEventReportsOriginalSnapshotOnce() {
        screen = listPage("좌석 선택", "예매", "1호차 3A")
        beginList()
        screen = listPage("좌석 선택", "예매", "1호차 3A", box = PixelBox(5, 20, 50, 60))
        advance(400)
        assertEquals(ScrollReport("old", "NO_MOVE"), outcomes.single().report("old"))
    }

    @Test fun reorderedStationsPreserveMultiplicityAndDirection() {
        screen = listPage("도착역 선택", "서울", "대전", "서울")
        beginList()
        screen = listPage("도착역 선택", "서울", "서울", "대전")
        advance(200)
        assertTrue(outcomes.single() is ScrollOutcome.ListChanged)
        beginList()
        screen = listPage("출발역 선택", "서울", "서울", "대전")
        advance(200)
        assertTrue(outcomes.last() is ScrollOutcome.ScreenChanged)
        assertNull(outcomes.last().report("old"))
    }

    @Test fun unreadableCoveredOrDifferentScreenNeverReportsEndOfList() {
        for (after in listOf(null, listPage("조회옵션", "새로고침"),
            listPage("조회옵션", "새로고침", "KTX 101", covers = listOf(moved)),
            listPage("조회옵션", "새로고침", "KTX 101", window = 9),
            listPage("좌석 선택", "예매", "3B"))) {
            screen = listPage("조회옵션", "새로고침", "KTX 101")
            beginList()
            screen = after
            advance(200)
            assertNull(outcomes.single().report("old"))
            outcomes.clear()
        }
    }

    @Test fun interruptedListOrLocalGestureCannotSendAReport() {
        screen = listPage("좌석 선택", "예매", "3A")
        val stale = checkNotNull(tracker.readScrollList())
        beginList()
        tracker.clear()
        jobs.single().run()
        assertEquals(0, reads)
        assertFalse(tracker.observeServerScroll(stale, "old", outcomes::add))
        tracker.readScrollList()
        scroll()
        screen = listPage("좌석 선택", "예매", "4B")
        advance(200)
        assertTrue(outcomes.isEmpty())
        assertNull(ScrollOutcome.LocalOnly.report("old"))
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
