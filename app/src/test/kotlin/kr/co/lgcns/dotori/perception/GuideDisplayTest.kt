package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import org.junit.Assert.*
import org.junit.Test

class GuideDisplayTest {
    private var active = true
    private var reads = 0
    private var screen: RailTargets? = PositionSamples.screen
    private val tracker = RailScreenTracker({ active }, { reads++; screen }) {}
    private val target = C1Target(3)
    private val events = GuideOverlayEvents()
    private val calls = mutableListOf<String>()
    private fun home() = checkNotNull(tracker.readHome())

    @Test fun bubbleWithoutTargetClearsBeforeStationRead() {
        assertTrue(tracker.showBubble(home(), { calls.add("bubble") }, { calls.add("hide") }))
        screen = PositionSamples.screen.copy(station = true)
        val before = reads
        val pending = checkNotNull(tracker.changed(PrivacyGuard.RAIL, 7))
        assertEquals(listOf("bubble", "hide"), calls)
        assertEquals(before, reads)
        pending()
        tracker.clear()
        assertEquals(listOf("bubble", "hide"), calls)
    }

    @Test fun bubbleIsRemovedOnceOnAppSwitchOrRepeatedDisconnect() {
        for (switch in listOf(true, false)) {
            calls.clear()
            active = true
            assertTrue(tracker.showBubble(home(), {}, { calls.add("hide") }))
            if (switch) assertNull(tracker.changed("example.other", 9))
            active = false
            tracker.clear()
            tracker.clear()
            assertEquals(listOf("hide"), calls)
        }
    }

    @Test fun oldBubbleCannotReplaceNewDisplayEvenOnSameWindow() {
        val old = home()
        tracker.changed(PrivacyGuard.RAIL, old.window)!!.invoke()
        val fresh = home()
        tracker.showHighlight(target, fresh, { calls.add("pair") }, { calls.add("hide pair") })
        assertFalse(tracker.showBubble(old, { fail() }, { fail() }))
        assertEquals(listOf("pair"), calls)
        tracker.clear()
        assertEquals(listOf("pair", "hide pair"), calls)
    }

    @Test fun bubbleAndPairReplaceEachOtherAndBothClear() {
        val frame = home()
        tracker.showBubble(frame, { calls.add("bubble") }, { calls.add("hide bubble") })
        assertTrue(tracker.showHighlight(target, frame, { calls.add("pair") }, {
            calls.add("hide border")
            calls.add("hide bubble")
        }) is Position.Highlight)
        tracker.showBubble(frame, { calls.add("bubble") }, { calls.add("hide bubble") })
        tracker.clear()
        assertEquals(listOf("bubble", "hide bubble", "pair", "hide border", "hide bubble", "bubble", "hide bubble"), calls)
    }

    @Test fun protectedOrDisconnectedScreenRejectsBubble() {
        val old = home()
        screen = null
        assertFalse(tracker.showBubble(old, { fail() }, { fail() }))
        screen = PositionSamples.screen
        val next = home()
        active = false
        val before = reads
        assertFalse(tracker.showBubble(next, { fail() }, { fail() }))
        assertEquals(before, reads)
    }

    @Test fun repeatedRedrawAndRemovalDoNotInvalidateGuide() {
        val frame = home()
        tracker.showBubble(frame, {}, { calls.add("hide") })
        val before = reads
        fun dispatch(title: String?, removed: Boolean) {
            val rail = checkNotNull(tracker.trackedWindow)
            if (!events.matches(99, rail, title, missing = title == null, removed = removed)) {
                tracker.windowChanged(99, false, removed) { fail(); null }
            }
        }
        for (title in listOf("DotoriToriButton", "DotoriHighlight", "DotoriBubble")) {
            repeat(3) { dispatch(title, false) }
            dispatch(null, true)
        }
        assertTrue(calls.isEmpty())
        assertEquals(before, reads)
        dispatch(null, true) // No longer known. Invalidate immediately.
        assertEquals(listOf("hide"), calls)
    }

    @Test fun unknownWindowAndReusedIdAreNeverExempt() {
        assertFalse(events.matches(9, 7, "Other", false, false))
        assertFalse(events.matches(7, 7, "DotoriBubble", false, false))
        assertTrue(events.matches(9, 7, "DotoriBubble", false, false))
        assertFalse(events.matches(9, 7, null, false, false))
        assertFalse(events.matches(9, 7, null, true, true))
        assertTrue(events.matches(9, 7, "DotoriBubble", false, false))
        assertFalse(events.matches(9, 8, null, true, true))
        assertTrue(events.matches(9, 7, "DotoriBubble", false, false))
        events.clear()
        assertFalse(events.matches(9, 7, null, true, true))
    }
}
