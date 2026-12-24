package kr.co.lgcns.dotori.data.route

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 3.5.1.2 화면 3구분(석주님 12/22 답변 2번). 「v6」는 실제 커넥톰 파일, 「모의」는 한 군데 바꾼 사본이다.
 */
class ScreenStatusTest {

    private val v6 = KorailV6.map
    private val book = "book_ticket"

    @Test
    fun v6UnregisteredScreens() {
        listOf(null, "", "MOCK_UNKNOWN", "trainS", "k1_main").forEach {
            assertEquals("$it", ScreenKind.UNREGISTERED, ScreenStatus.classify(v6, book, it))
        }
    }

    @Test
    fun v6EveryScreenOnTheWayHasNextAction() {
        val onTheWay = v6.screenKeys - "K7_PAID"
        onTheWay.forEach { assertEquals(it, ScreenKind.HAS_NEXT, ScreenStatus.classify(v6, book, it)) }
    }

    @Test
    fun v6CommonEdgesWithoutFeatureCount() {
        // e00 · e01은 feature가 없는 공통 길이라 다른 일에서도 쓴다(석주님 12/22 답변 4번).
        assertEquals(ScreenKind.HAS_NEXT, ScreenStatus.classify(v6, "cancel_ticket", "K0N_NOTICE"))
        assertEquals(ScreenKind.HAS_NEXT, ScreenStatus.classify(v6, "cancel_ticket", "K0_LOADING"))
        // 예매 길만 있는 홈은 다른 일에는 다음 행동이 없다.
        assertEquals(ScreenKind.NO_NEXT, ScreenStatus.classify(v6, "cancel_ticket", "K1_MAIN"))
    }

    @Test
    fun v6PaidIsDoneOnlyAfterReserve() {
        assertEquals(ScreenKind.DONE, ScreenStatus.classify(v6, book, "K7_PAID", seen = listOf("K1_MAIN", "K6_RESERVE", "K6P_PAYMENT")))
        // done.after(K6_RESERVE)를 지나지 않았으면 완료가 아니고, 나가는 길도 없다.
        assertEquals(ScreenKind.NO_NEXT, ScreenStatus.classify(v6, book, "K7_PAID", seen = listOf("K1_MAIN")))
        assertEquals(ScreenKind.NO_NEXT, ScreenStatus.classify(v6, book, "K7_PAID"))
    }

    @Test
    fun mockInactiveEdgeIsNotUsed() {
        val map = requireNotNull(ConnectomeLoader.parse(KorailV6.copy { m ->
            m.copy(edges = m.edges.map { if (it.from == "K0_LOADING") it.copy(status = "DRAFT") else it })
        }))
        assertEquals(ScreenKind.NO_NEXT, ScreenStatus.classify(map, book, "K0_LOADING"))
    }
}
