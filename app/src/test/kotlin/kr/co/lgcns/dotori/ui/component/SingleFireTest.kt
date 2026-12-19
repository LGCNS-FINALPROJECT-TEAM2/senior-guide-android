package kr.co.lgcns.dotori.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleFireTest {
    @Test
    fun rapidTapsPassOnlyOnce() {
        val gate = SingleFire()

        val passed = (1..5).count { gate.tryFire() }

        assertEquals(1, passed)
    }

    @Test
    fun resetAllowsTheNextQuestion() {
        val gate = SingleFire()
        assertTrue(gate.tryFire())
        assertFalse(gate.tryFire())

        gate.reset()

        assertTrue(gate.tryFire())
    }
}
