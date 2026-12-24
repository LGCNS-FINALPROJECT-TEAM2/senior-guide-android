package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.interaction.overlay.OverlayEvent
import kr.co.lgcns.dotori.interaction.overlay.TapGate
import kr.co.lgcns.dotori.interaction.overlay.ToriRoute
import kr.co.lgcns.dotori.interaction.overlay.ToriTapRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideMenuTest {
    @Test fun menuIsAcceptedOnlyWhileGuiding() {
        assertFalse(GuideMenu.accepts(connected = true, active = null))
        assertFalse(GuideMenu.accepts(connected = false, active = GuideSource.TORI))
        assertTrue(GuideMenu.accepts(connected = true, active = GuideSource.TORI))
    }

    /**
     * 석주님 #22 리뷰 표를 받는 쪽(공통 실행 기반)에서 센다.
     * 대기 중 한 번: 요청 시작 1 · 306 열기 0, 안내 중 한 번: 요청 시작 0 · 306 열기 1.
     * DotoriApplication.startGuide · requestMenu와 같은 규칙으로 GuideRuntime과 GuideMenu를 쓴다.
     */
    @Test fun runtimeReceivesTheReviewTable() {
        val runtime = GuideRuntime()
        var clock = 0L
        var active: GuideSource? = null
        var starts = 0
        var menus = 0
        val router = ToriTapRouter(
            isGuiding = { active != null },
            startRequest = { runtime.dispatch(GuideSource.TORI) { source, _ -> starts++; active = source } },
            openMenu = { if (GuideMenu.accepts(true, active)) menus++ },
            gate = TapGate(ToriTapRouter.REPEAT_TAP_MS) { clock },
        )

        assertEquals(ToriRoute.START_REQUEST, router.onEvent(OverlayEvent.ToriTapped))
        assertEquals(1 to 0, starts to menus)

        clock += 1_000
        assertEquals(ToriRoute.OPEN_MENU, router.onEvent(OverlayEvent.ToriTapped))
        assertEquals(1 to 1, starts to menus)
    }
}
