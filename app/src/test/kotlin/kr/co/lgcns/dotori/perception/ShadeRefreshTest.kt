package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import org.junit.Assert.*
import org.junit.Test

class ShadeRefreshTest {
    private val guide = Any()
    private val shade = ShadeRefresh()
    private val none = RailScreen.NONE

    private fun open(id: Int = 7) {
        shade.systemUi(guide, id, false)
        shade.systemUi(guide, null, true)
    }

    private fun close() {
        open()
        shade.railResumed(guide, 7)
        assertTrue(shade.pending(guide))
    }

    @Test fun openingAloneNeverReadsThePanel() {
        open()
        assertFalse(shade.pending(guide))
        assertNull(shade.takeWindow(guide, none, true) { error("panel") })
    }

    @Test fun ordinaryRailResumeAfterSmallWindowOrUnknownHomeNeedsNoFallback() {
        shade.systemUi(guide, 7, false)
        shade.railResumed(guide, 7)
        assertFalse(shade.pending(guide))
        open(-1)
        shade.railResumed(guide, 7)
        assertFalse(shade.pending(guide))
    }

    @Test fun differentReturnWindowOrForegroundAppIsRejected() {
        open()
        shade.railResumed(guide, 8)
        assertFalse(shade.pending(guide))
        for (id in listOf(8, null)) {
            close()
            assertNull(shade.takeWindow(guide, none, true) { id })
            assertFalse(shade.pending(guide))
        }
    }

    @Test fun screenOffDisconnectOrNewGuideCancelsRecovery() {
        close()
        shade.clear()
        assertFalse(shade.pending(guide))
        for (owner in listOf(null, Any())) {
            close()
            assertNull(shade.takeWindow(owner, none, true) { error("old guide") })
        }
    }

    @Test fun lockBlocksEvenTheWindowLookup() {
        close()
        assertNull(shade.takeWindow(guide, none, false) { error("locked") })
        assertFalse(shade.pending(guide))
    }

    @Test fun reopeningCancelsTheFirstReturn() {
        close()
        shade.systemUi(guide, null, true)
        assertFalse(shade.pending(guide))
        shade.railResumed(guide, 7)
        assertTrue(shade.pending(guide))
    }

    @Test fun ordinaryHomeOrStationReadWins() {
        for (screen in listOf(RailScreen.HOME, RailScreen.STATION)) {
            close()
            assertNull(shade.takeWindow(guide, screen, true) { error("already current") })
        }
    }

    @Test fun earlyEmptyReadAndTrailingSystemChangesAllowOneFreshRead() {
        var state = none
        var reads = 0
        val tracker = RailScreenTracker({ true }, {
            if (++reads == 2) null else PositionSamples.screen
        }) { state = it }
        val id = checkNotNull(tracker.readHome()).window
        open(id)
        tracker.changed(null)
        shade.railResumed(guide, id)
        checkNotNull(tracker.changed(PrivacyGuard.RAIL, id)).invoke()
        shade.systemUi(guide, null, false)
        tracker.changed(null)
        assertEquals(none, state)
        val window = checkNotNull(shade.takeWindow(guide, state, true) { id })
        checkNotNull(tracker.changed(PrivacyGuard.RAIL, window)).invoke()
        assertEquals(RailScreen.HOME, state)
        assertEquals(3, reads)
        assertNull(shade.takeWindow(guide, none, true) { error("duplicate") })
    }

    @Test fun systemUiThenRemovalRestoresOnlyTheHomeCandidates() = checkTransient(true)

    @Test fun anonymousForeignBoundsAloneRestoresOnlyTheHomeCandidates() = checkTransient(false)

    private fun checkTransient(systemUi: Boolean) {
        var state = none
        var reads = 0
        var shows = 0
        var hides = 0
        val tracker = RailScreenTracker({ true }, { reads++; PositionSamples.screen }) { state = it }
        val old = checkNotNull(tracker.readHome())
        val id = old.window
        val other = id + 1
        val target = C1Target(3)
        assertTrue(tracker.showHighlight(target, old, { shows++ }, { hides++ }) is Position.Highlight)
        val before = reads
        if (systemUi) {
            shade.systemUi(guide, id, false)
            assertNull(tracker.changed("com.android.systemui", other))
            shade.windowChanged(guide, null, other, removed = true)
            assertNull(tracker.windowChanged(other, false, true) { id })
        } else {
            shade.windowChanged(guide, id, other, boundsChanged = true)
            assertNull(tracker.windowChanged(other, true, false) { id })
        }
        assertEquals(none, state)
        assertEquals(1, hides)
        assertEquals(before, reads)
        val home = checkNotNull(shade.takeWindow(guide, state, true) { id })
        checkNotNull(tracker.changed(PrivacyGuard.RAIL, home)).invoke()
        assertEquals(RailScreen.HOME, state)
        assertEquals(Position.Hold.STALE, tracker.resolve(target, old))
        assertEquals(before + 1, reads)
        assertEquals(1, shows)
        assertNull(shade.takeWindow(guide, none, true) { error("duplicate") })
    }

    @Test fun repeatedAnonymousChangesDoNotReplaceHomeOrScheduleTwice() {
        shade.windowChanged(guide, 7, 9, added = true)
        repeat(5) { shade.windowChanged(guide, null, 9, boundsChanged = true) }
        shade.windowChanged(guide, null, 9, removed = true)
        assertEquals(7, shade.takeWindow(guide, none, true) { 7 })
        assertFalse(shade.pending(guide))
    }

    @Test fun removedHomeCannotReturnEvenIfItsIdIsReused() {
        shade.systemUi(guide, 7, false)
        shade.windowChanged(guide, null, 7, removed = true)
        shade.windowChanged(guide, null, 9, removed = true)
        assertNull(shade.takeWindow(guide, none, true) { error("removed") })
    }

    @Test fun transientWindowCannotRestoreAfterGuideLockOrWindowChange() {
        for (owner in listOf(null, Any())) {
            shade.systemUi(guide, 7, false)
            assertNull(shade.takeWindow(owner, none, true) { error("stale guide") })
        }
        shade.systemUi(guide, 7, false)
        assertNull(shade.takeWindow(guide, none, false) { error("locked") })
        shade.systemUi(guide, 7, false)
        assertNull(shade.takeWindow(guide, none, true) { 8 })
        shade.systemUi(guide, 7, false)
        assertNull(shade.takeWindow(guide, RailScreen.STATION, true) { error("station") })
    }

    @Test fun foreignChangesDoNotBypassExpandedPanelOrCreateAnOwner() {
        shade.windowChanged(guide, null, 9, removed = true)
        assertFalse(shade.pending(guide))
        open()
        shade.windowChanged(guide, null, 9, boundsChanged = true)
        assertFalse(shade.pending(guide))
    }

    @Test fun volumeWindowOutlastsFirstTimerThenRemovalRestoresFreshHome() {
        var state = none
        var reads = 0
        val tracker = RailScreenTracker({ true }, {
            if (++reads == 2) null else PositionSamples.screen
        }) { state = it }
        val id = checkNotNull(tracker.readHome()).window
        shade.systemUi(guide, id, false)
        tracker.changed("com.android.systemui")
        fun settle() {
            val window = checkNotNull(shade.takeWindow(guide, state, true) { id })
            checkNotNull(tracker.changed(PrivacyGuard.RAIL, window)).invoke()
            shade.afterRead(guide, window, state)
        }
        settle()
        assertEquals(none, state)
        assertFalse(shade.pending(guide))
        assertEquals(2, reads)
        shade.windowChanged(guide, null, id + 1, removed = true)
        settle()
        assertEquals(RailScreen.HOME, state)
        assertEquals(3, reads)
        assertFalse(shade.pending(guide))
    }

    @Test fun earlyEmptyReadDoesNotSurviveSessionOrHomeRemoval() {
        shade.afterRead(guide, 7, none)
        shade.windowChanged(Any(), null, 9, removed = true)
        assertFalse(shade.pending(guide))
        shade.afterRead(guide, 7, none)
        shade.windowChanged(guide, null, 7, removed = true)
        shade.windowChanged(guide, null, 9, removed = true)
        assertFalse(shade.pending(guide))
    }

    @Test fun laterSystemUiEventCanRetryButLockAndAppSwitchStillBlock() {
        for (unlocked in listOf(false, true)) {
            shade.afterRead(guide, 7, none)
            shade.systemUi(guide, null, false)
            assertTrue(shade.pending(guide))
            assertNull(shade.takeWindow(guide, none, unlocked) { 8 })
            assertFalse(shade.pending(guide))
        }
    }
}
