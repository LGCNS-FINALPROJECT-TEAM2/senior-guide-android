package kr.co.lgcns.dotori.perception.scroll

import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import org.junit.Assert.*
import org.junit.Test

class ScrollTrackerTest {
    private class Job(val due: Long, val action: () -> Unit, var cancelled: Boolean = false)

    private var now = 0L
    private val jobs = mutableListOf<Job>()
    private val timer = RetryTimer { delay, action ->
        val job = Job(now + delay, action)
        jobs.add(job)
        Cancelable { job.cancelled = true }
    }

    private fun advance(ms: Long) {
        now += ms
        jobs.filter { !it.cancelled && it.due <= now }.forEach {
            it.cancelled = true
            it.action()
        }
    }

    private fun frame(window: Int = 4, sig: String = "train", keys: List<Long> = listOf(1L, 2L)) =
        ScrollFrame(window, sig, keys)

    private var input: ScrollRead<Int>? = ScrollRead(frame(), 80)
    private var reads = 0
    private var hides = 0
    private var ids = 0
    private var duringRead: () -> Unit = {}
    private val results = mutableListOf<Triple<String?, Int?, ScrollOutcome>>()
    private val tracker = ScrollTracker<Int>(
        timer,
        { hides++ },
        { reads++; duringRead(); input },
        { id, position, outcome -> results.add(Triple(id, position, outcome)) },
        { "new-${++ids}" },
    )

    private fun begin(source: ScrollSource = ScrollSource.LOCAL, before: ScrollFrame = frame()) =
        tracker.begin(source, "old", before)

    @Test fun hidesImmediatelyAndReadsAt200OnlyOnce() {
        begin()
        assertTrue(tracker.scrolling)
        assertEquals(1, hides)
        advance(199)
        assertEquals(0, reads)
        advance(1)
        assertFalse(tracker.scrolling)
        jobs.single().action()
        advance(500)
        assertEquals(1, reads)
        assertEquals(Triple("old", 80, ScrollOutcome.LocalOnly), results.single())
        assertEquals(0, ids)
    }

    @Test fun continuousAndReverseScrollUseOnlyFinalPosition() {
        begin()
        advance(120)
        input = ScrollRead(frame(), 150)
        tracker.onScroll()
        advance(150)
        input = ScrollRead(frame(), 40)
        tracker.onScroll()
        jobs.first().action()
        advance(199)
        assertEquals(0, reads)
        advance(1)
        assertEquals(1, reads)
        assertEquals(1, hides)
        assertEquals(40, results.single().second)
        assertEquals(1, jobs.count { it.due == 470L })
    }

    @Test fun localListChangeOnlyUpdatesCoordinates() {
        begin()
        input = ScrollRead(frame(keys = listOf(3L, 4L)), 32)
        advance(200)
        assertEquals(Triple("old", 32, ScrollOutcome.LocalOnly), results.single())
        assertEquals(0, ids)
    }

    @Test fun serverListChangeWithSameSignatureCreatesOneSnapshot() {
        begin(ScrollSource.SERVER)
        tracker.onScroll()
        input = ScrollRead(frame(keys = listOf(2L, 3L)), 90)
        advance(200)
        tracker.onScroll()
        advance(200)
        assertEquals(Triple("new-1", 90, ScrollOutcome.ListChanged("new-1")), results.single())
        assertEquals(1, ids)
    }

    @Test fun serverWithNoEventAndSameListReportsNoMovement() {
        begin(ScrollSource.SERVER)
        advance(200)
        assertEquals(Triple("old", 80, ScrollOutcome.NoMovement), results.single())
        assertEquals(0, ids)
    }

    @Test fun orderAndDuplicatesMatterAndInitialListIsFrozen() {
        val keys = mutableListOf(1L, 2L, 1L)
        begin(ScrollSource.SERVER, frame(keys = keys))
        keys.sort()
        input = ScrollRead(frame(keys = keys), null)
        advance(200)
        assertEquals(Triple("new-1", null, ScrollOutcome.ListChanged("new-1")), results.single())
    }

    @Test fun windowChangeWinsOverServerListChange() {
        begin(ScrollSource.SERVER)
        input = ScrollRead(frame(window = 8, keys = emptyList()), 50)
        advance(200)
        assertEquals(Triple("new-1", null, ScrollOutcome.ScreenChanged("new-1")), results.single())
    }

    @Test fun structuralChangeInSameWindowDropsOldTarget() {
        begin()
        input = ScrollRead(frame(sig = "seat"), 50)
        advance(200)
        assertEquals(Triple("new-1", null, ScrollOutcome.ScreenChanged("new-1")), results.single())
    }

    @Test fun missingRequiredButtonDoesNotRestoreLastPosition() {
        begin()
        input = ScrollRead(frame(), null)
        advance(200)
        assertNull(results.single().second)
    }

    @Test fun failedReadIsNotNoMovement() {
        begin(ScrollSource.SERVER)
        input = null
        advance(200)
        assertEquals(Triple(null, null, ScrollOutcome.Unavailable), results.single())
    }

    @Test fun cancelledOrLateCallbacksCannotRead() {
        begin()
        val late = jobs.single()
        tracker.cancel()
        assertTrue(late.cancelled)
        late.action()
        advance(500)
        assertEquals(0, reads)
        assertTrue(results.isEmpty())
    }

    @Test fun supersededServerCommandCannotPublishAfterLocalScroll() {
        begin(ScrollSource.SERVER)
        advance(80)
        begin()
        jobs.first().action()
        advance(200)
        assertEquals(1, reads)
        assertEquals(ScrollOutcome.LocalOnly, results.single().third)
    }

    @Test fun cancellationDuringReadDropsResult() {
        begin()
        duringRead = tracker::cancel
        advance(200)
        assertEquals(1, reads)
        assertTrue(results.isEmpty())
    }
}
