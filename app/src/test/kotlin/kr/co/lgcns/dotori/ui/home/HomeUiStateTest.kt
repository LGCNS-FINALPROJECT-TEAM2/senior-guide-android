package kr.co.lgcns.dotori.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeUiStateTest {
    @Test
    fun initialScreenHasNoActiveGuide() {
        val state = HomeUiState.initial(isDebug = true, versionName = "0.1.0")

        assertNull(state.activeGuideText)
    }

    @Test
    fun debugBuildDisplaysTheSuppliedVersion() {
        val state = HomeUiState.initial(isDebug = true, versionName = "1.2.3-dev")

        assertEquals("1.2.3-dev", state.debugVersion)
    }

    @Test
    fun releaseBuildHidesTheDebugLabel() {
        val state = HomeUiState.initial(isDebug = false, versionName = "1.2.3")

        assertNull(state.debugVersion)
    }

    @Test
    fun blankVersionDoesNotProduceAnEmptyDebugLabel() {
        val state = HomeUiState.initial(isDebug = true, versionName = "  ")

        assertNull(state.debugVersion)
    }
}
