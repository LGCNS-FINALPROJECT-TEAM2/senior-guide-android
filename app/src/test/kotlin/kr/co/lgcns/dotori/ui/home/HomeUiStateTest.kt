package kr.co.lgcns.dotori.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    /** 앱이 아무것도 채우지 않으면 말하기 전의 홈이다. */
    @Test
    fun initialScreenIsTheIdleHome() {
        val state = HomeUiState.initial(isDebug = false, versionName = "1.2.3")

        assertNull(state.voice)
        assertNull(state.notice)
        assertFalse(state.offline)
        assertFalse(state.micOff)
    }

    /** 안내를 받을 수 없는 알림에서만 「말하기」가 물러난다. 화면의 주요 버튼은 늘 하나다. */
    @Test
    fun onlyBlockingNoticesTakeThePrimaryButton() {
        assertTrue(HomeNotice.ServiceOff.blocks)
        assertTrue(HomeNotice.AiOff.blocks)
        assertFalse(HomeNotice.ToriButtonOff.blocks)
        assertFalse(HomeNotice.Unfinished("대전 가는 기차표 예매", "열차 고르기부터").blocks)
    }
}
