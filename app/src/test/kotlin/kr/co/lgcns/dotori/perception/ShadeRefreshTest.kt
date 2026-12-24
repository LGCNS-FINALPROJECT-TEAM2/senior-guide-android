package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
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

    @Test fun collapsedBarOrUnknownHomeCannotArmRecovery() {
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
}
