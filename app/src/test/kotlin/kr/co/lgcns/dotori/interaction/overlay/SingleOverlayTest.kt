package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SingleOverlayTest {
    private val onScreen = mutableListOf<String>()
    private var created = 0
    private val overlay = SingleOverlay<String>(add = { onScreen += it }, remove = { onScreen -= it })

    private fun make(): String = "tori-${++created}"

    @Test fun showingTwiceKeepsOneButton() {
        assertTrue(overlay.show(::make))
        assertFalse(overlay.show(::make))
        assertEquals(listOf("tori-1"), onScreen)
        assertEquals(1, created)
    }

    @Test fun hideLeavesNothingBehind() {
        overlay.show(::make)
        assertTrue(overlay.hide())
        assertTrue(onScreen.isEmpty())
        assertNull(overlay.current)
        assertFalse(overlay.isShowing)
    }

    @Test fun hidingTwiceIsHarmless() {
        overlay.show(::make)
        overlay.hide()
        assertFalse(overlay.hide())
        assertTrue(onScreen.isEmpty())
    }

    @Test fun reconnectShowsAFreshSingleButton() {
        overlay.show(::make)
        overlay.hide()
        assertTrue(overlay.show(::make))
        assertEquals(listOf("tori-2"), onScreen)
    }

    @Test fun failedWindowAddDoesNotCrashAndLeavesNothing() {
        var broken = true
        val flaky = SingleOverlay<String>(
            add = { if (broken) throw IllegalStateException("token is not valid") else onScreen += it },
            remove = { onScreen -= it },
        )
        assertFalse(flaky.show(::make))
        assertFalse(flaky.isShowing)
        assertTrue(flaky.lastFailure is IllegalStateException)
        assertTrue(onScreen.isEmpty())

        broken = false
        assertTrue(flaky.show(::make))
        assertNull(flaky.lastFailure)
        assertEquals(listOf("tori-2"), onScreen)
    }

    @Test fun hideClearsStateEvenIfTheWindowIsAlreadyGone() {
        val gone = SingleOverlay<String>(add = { onScreen += it }, remove = { throw IllegalArgumentException("not attached") })
        gone.show(::make)
        assertTrue(gone.hide())
        assertFalse(gone.isShowing)
        assertFalse(gone.hide())
    }
}
