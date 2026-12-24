package kr.co.lgcns.dotori.perception

import android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION as DESCRIPTION
import android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE as SUBTREE
import android.view.accessibility.AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT as TEXT
import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import org.junit.Assert.*
import org.junit.Test

class StatusBarEventsTest {
    private val bar = StatusBarEvents()
    private fun tick() = bar.matches(2, 7, 1000L, TEXT, true, true)
    private fun follow(time: Long = 1100L, change: Int = DESCRIPTION or SUBTREE, safe: Boolean = true) =
        bar.matches(2, 7, time, change, false, safe)

    @Test fun acceptsBothObservedPairsAndConsumesTheStructuralException() {
        for (change in listOf(DESCRIPTION, DESCRIPTION or SUBTREE)) {
            assertTrue(tick())
            assertTrue(follow(change = change))
            assertFalse(follow())
        }
    }

    @Test fun iconDescriptionAloneIsSafeButDoesNotAuthorizeStructureChanges() {
        assertTrue(follow(change = DESCRIPTION))
        assertFalse(follow(change = DESCRIPTION, safe = false))
        assertFalse(follow(change = DESCRIPTION or SUBTREE))
        assertTrue(tick())
        assertFalse(follow(change = SUBTREE))
        assertFalse(follow())
    }

    @Test fun rejectsUnrelatedTextAndUnknownFlags() {
        assertFalse(bar.matches(2, 7, 1000L, TEXT, false, true))
        assertFalse(bar.matches(2, 7, 1000L, TEXT or SUBTREE, true, true))
        assertFalse(follow(change = 0))
    }

    @Test fun bothWindowsMustStillMatch() {
        assertTrue(tick())
        assertFalse(bar.matches(3, 7, 1100L, DESCRIPTION or SUBTREE, true, true))
        assertTrue(tick())
        assertFalse(bar.matches(2, 8, 1100L, DESCRIPTION or SUBTREE, true, true))
    }

    @Test fun delayedOrOutOfOrderChangesAreNotPartOfTick() {
        assertTrue(tick())
        assertFalse(follow(1251L))
        assertTrue(tick())
        assertFalse(follow(999L))
    }

    @Test fun lockOrServiceDisconnectCancelsPair() {
        assertTrue(tick())
        bar.clear()
        assertFalse(follow())
        assertTrue(tick())
        assertFalse(follow(safe = false))
        assertFalse(follow())
        assertFalse(bar.matches(2, 7, 1000L, TEXT, true, false))
    }

    @Test fun expandedShadePartialPopupAndMissingInsetAreRejected() {
        assertTrue(bar.fitsBar(0, 0, 1080, 112, 1080, 112))
        assertFalse(bar.fitsBar(0, 0, 1080, 100, 1080, 112))
        assertFalse(bar.fitsBar(0, 0, 1080, 113, 1080, 112))
        assertFalse(bar.fitsBar(0, 0, 1080, 2340, 1080, 112))
        assertFalse(bar.fitsBar(10, 0, 1080, 100, 1080, 112))
        assertFalse(bar.fitsBar(0, 5, 1080, 100, 1080, 112))
        assertFalse(bar.fitsBar(0, 0, 1080, 112, 1080, 0))
    }

    @Test fun tickPreservesQueuedReadAndCurrentDisplayButAppSwitchClearsBoth() {
        var reads = 0
        var hidden = 0
        var state = RailScreen.NONE
        val tracker = RailScreenTracker({ true }, { reads++; PositionSamples.screen }) { state = it }
        val pending = checkNotNull(tracker.changed(PrivacyGuard.RAIL, 7))
        if (!tick()) tracker.clear()
        pending()
        assertEquals(RailScreen.HOME, state)
        val home = checkNotNull(tracker.readHome())
        assertTrue(tracker.showBubble(home, {}, { hidden++ }))
        val before = reads
        if (!follow()) tracker.clear()
        assertEquals(before, reads)
        assertEquals(0, hidden)
        tracker.changed("other.app")
        assertEquals(1, hidden)
        assertEquals(RailScreen.NONE, state)
    }
}
