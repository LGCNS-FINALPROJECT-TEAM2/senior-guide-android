package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayRetryTest {
    @Test fun retriesOnlyUpToTheLimitWhileWanted() {
        val retry = OverlayRetry(3)
        assertFalse(retry.next())
        retry.start()
        assertEquals(listOf(true, true, true, false), List(4) { retry.next() })
    }

    @Test fun stoppingCancelsFurtherRetries() {
        val retry = OverlayRetry(3)
        retry.start()
        assertTrue(retry.next())
        retry.stop()
        assertFalse(retry.wanted)
        assertFalse(retry.next())
    }

    @Test fun reconnectStartsAFreshBudget() {
        val retry = OverlayRetry(1)
        retry.start()
        assertTrue(retry.next())
        assertFalse(retry.next())
        retry.start()
        assertTrue(retry.next())
    }
}
