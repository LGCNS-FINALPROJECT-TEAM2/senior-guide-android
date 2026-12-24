package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import org.junit.Assert.*
import org.junit.Test

class UnlockRefreshTest {
    private val guide = Any()
    private val unlock = UnlockRefresh()
    private val none = RailScreen.NONE
    private fun arm() {
        unlock.screenOff(guide)
        assertTrue(unlock.awaiting(guide))
    }

    @Test fun noReadWithoutActiveGuideAndScreenOff() {
        assertFalse(unlock.awaiting(guide))
        unlock.screenOff(null)
        assertFalse(unlock.awaiting(null))
        assertFalse(unlock.awaiting(guide))
    }

    @Test fun repeatedUnlockSignalsProduceOnlyOneCheck() {
        arm()
        assertTrue(unlock.awaiting(guide))
        assertEquals(12, unlock.takeWindow(guide, none, true) { 12 })
        assertFalse(unlock.awaiting(guide))
        assertNull(unlock.takeWindow(guide, none, true) { error("duplicate") })
    }

    @Test fun closedOrReplacedGuideCannotRead() {
        for (replacement in listOf(null, Any())) {
            unlock.screenOff(guide)
            assertFalse(unlock.awaiting(replacement))
            arm()
            assertNull(unlock.takeWindow(replacement, none, true) { error("old request") })
        }
    }

    @Test fun disconnectCancelsPendingCheck() {
        arm()
        unlock.screenOff(null)
        assertNull(unlock.takeWindow(guide, none, true) { error("cancelled") })
    }

    @Test fun screenOnWhileLockedDoesNotConsumeLaterWindowEvent() {
        arm()
        assertNull(unlock.takeWindow(guide, none, false) { error("locked") })
        assertTrue(unlock.awaiting(guide))
        assertEquals(12, unlock.takeWindow(guide, none, true) { 12 })
    }

    @Test fun relockRequiresAnotherUnlockAndNeverReusesTheFirstWindow() {
        arm()
        assertEquals(12, unlock.takeWindow(guide, none, true) { 12 })
        unlock.screenOff(guide)
        assertNull(unlock.takeWindow(guide, none, false) { error("locked again") })
        assertEquals(13, unlock.takeWindow(guide, none, true) { 13 })
    }

    @Test fun ordinaryRefreshWinsForBothRailScreens() {
        for (screen in listOf(RailScreen.HOME, RailScreen.STATION)) {
            arm()
            assertNull(unlock.takeWindow(guide, screen, true) { error("already current") })
        }
    }

    @Test fun unknownOrBlockedWindowIsNeverRetried() {
        for (window in listOf(null, -1)) {
            arm()
            assertNull(unlock.takeWindow(guide, none, true) { window })
            assertNull(unlock.takeWindow(guide, none, true) { error("retry") })
        }
    }

    @Test fun sameWindowCanRecoverWithoutAWindowEventButOldResponseStaysInvalid() {
        var reads = 0
        var state = none
        val tracker = RailScreenTracker({ true }, { reads++; PositionSamples.screen }) { state = it }
        val old = checkNotNull(tracker.readHome())
        val pending = checkNotNull(tracker.changed(PrivacyGuard.RAIL, old.window))
        unlock.screenOff(guide)
        tracker.changed(null)
        pending()
        assertEquals(none, state)
        assertEquals(1, reads)
        assertTrue(unlock.awaiting(guide))
        val window = checkNotNull(unlock.takeWindow(guide, state, true) { old.window })
        checkNotNull(tracker.changed(PrivacyGuard.RAIL, window)).invoke()
        assertEquals(RailScreen.HOME, state)
        assertEquals(2, reads)
        assertEquals(Position.Hold.STALE, tracker.resolve(C1Target(3), old))
    }
}
