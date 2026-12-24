package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.GuideRuntime
import kr.co.lgcns.dotori.GuideSource
import org.junit.Assert.assertEquals
import org.junit.Test

class ToriTapRouterTest {
    private var clock = 0L
    private var guiding = false
    private var starts = 0
    private var menus = 0

    private fun router(accept: Boolean = true) = ToriTapRouter(
        isGuiding = { guiding },
        startRequest = { starts++; accept },
        openMenu = { menus++ },
        gate = TapGate(ToriTapRouter.REPEAT_TAP_MS) { clock },
    )

    @Test fun idleTapStartsRequestOnceAndNeverOpensMenu() {
        val r = router()
        assertEquals(ToriRoute.START_REQUEST, r.onEvent(OverlayEvent.ToriTapped))
        assertEquals(1, starts)
        assertEquals(0, menus)
    }

    @Test fun tapWhileGuidingOpensMenuOnceAndNeverStartsAgain() {
        guiding = true
        val r = router()
        assertEquals(ToriRoute.OPEN_MENU, r.onEvent(OverlayEvent.ToriTapped))
        assertEquals(0, starts)
        assertEquals(1, menus)
        assertEquals(1, r.menuRequests)
    }

    @Test fun shakyDoubleTapCountsOnce() {
        val r = router()
        r.onEvent(OverlayEvent.ToriTapped)
        clock += 200
        assertEquals(ToriRoute.IGNORED, r.onEvent(OverlayEvent.ToriTapped))
        assertEquals(1, starts)
    }

    @Test fun separateTapsAfterTheIntervalAreEachHandled() {
        val r = router()
        r.onEvent(OverlayEvent.ToriTapped)
        guiding = true
        clock += ToriTapRouter.REPEAT_TAP_MS
        assertEquals(ToriRoute.OPEN_MENU, r.onEvent(OverlayEvent.ToriTapped))
        assertEquals(1, starts)
        assertEquals(1, menus)
    }

    @Test fun menuEventsAreNotTheToriButtonsJob() {
        val r = router()
        listOf(
            OverlayEvent.MenuReplay, OverlayEvent.MenuEdit, OverlayEvent.MenuDontKnow,
            OverlayEvent.MenuEnd, OverlayEvent.MenuClose,
        ).forEach { assertEquals(ToriRoute.IGNORED, r.onEvent(it)) }
        assertEquals(0, starts)
        assertEquals(0, menus)
    }

    @Test fun rejectedStartIsReportedAsIgnored() {
        val r = router(accept = false)
        assertEquals(ToriRoute.IGNORED, r.onEvent(OverlayEvent.ToriTapped))
        assertEquals(1, starts)
        assertEquals(0, menus)
    }

    /** 석주님 12/20 정리 9.3절 표: 대기 중 202 1회 · 306 0회, 안내 중 202 0회 · 306 1회. */
    @Test fun matchesTheSharedRuntimeTable() {
        val runtime = GuideRuntime()
        var active: GuideSource? = null
        val received = mutableListOf<GuideSource>()
        val r = ToriTapRouter(
            isGuiding = { active != null },
            startRequest = { runtime.dispatch(GuideSource.TORI) { source, _ -> received += source; active = source } },
            openMenu = { menus++ },
            gate = TapGate(ToriTapRouter.REPEAT_TAP_MS) { clock },
        )
        assertEquals(ToriRoute.START_REQUEST, r.onEvent(OverlayEvent.ToriTapped))
        clock += 1000
        assertEquals(ToriRoute.OPEN_MENU, r.onEvent(OverlayEvent.ToriTapped))
        assertEquals(listOf(GuideSource.TORI), received)
        assertEquals(1, menus)
    }
}
