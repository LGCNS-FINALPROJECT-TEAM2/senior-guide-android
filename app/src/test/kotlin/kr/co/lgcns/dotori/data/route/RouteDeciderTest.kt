package kr.co.lgcns.dotori.data.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteDeciderTest {

    private val map = RailRouteCases.map()

    @Test
    fun sampleHasSixRoutesAndSixLoginCases() {
        assertEquals(6, RailRouteCases.routes.size)
        assertEquals(6, RailRouteCases.loginCases.size)
    }

    @Test
    fun everySampleRouteGivesExpectedResult() {
        RailRouteCases.routes.forEach { case ->
            val decision = RouteDecider.decide(map, case.goal, case.screen, case.targetVisible)
            if (case.action == "SERVER") {
                assertEquals(case.scenario, RouteDecision.Unresolved(RouteDecision.Reason.UNKNOWN_SCREEN), decision)
            } else {
                val edge = (decision as RouteDecision.Step).edge
                assertEquals(case.scenario, case.edge, edge.id)
                assertEquals(case.scenario, case.action, edge.action.name)
                assertEquals(case.scenario, case.next, edge.next)
            }
        }
    }

    @Test
    fun sameHomeScreenDiffersByGoal() {
        val departure = RouteDecider.decide(map, "departure", "K1_MAIN") as RouteDecision.Step
        val arrival = RouteDecider.decide(map, "arrival", "K1_MAIN") as RouteDecision.Step

        assertEquals("e02-departure", departure.edge.id)
        assertEquals("e03b-arrival", arrival.edge.id)
    }

    @Test
    fun visibilityUnknownIsNotGuessed() {
        val decision = RouteDecider.decide(map, "arrival", "K2_STATION", targetVisible = null)

        assertEquals(RouteDecision.Unresolved(RouteDecision.Reason.NEED_VISIBILITY), decision)
    }

    @Test
    fun noMapGoesToServer() {
        assertEquals(
            RouteDecision.Unresolved(RouteDecision.Reason.NO_MAP),
            RouteDecider.decide(null, "departure", "K1_MAIN"),
        )
    }

    @Test
    fun registeredScreenWithoutGoalIsNoEdge() {
        assertEquals(
            RouteDecision.Unresolved(RouteDecision.Reason.NO_EDGE),
            RouteDecider.decide(map, "date", "K1_MAIN"),
        )
    }

    @Test
    fun missingImportantMeansTrue() {
        val edge = RouteEdge("e1", "A", "g", RouteAction.TAP, null)

        assertTrue(edge.isImportant)
    }

    // ---------- 손상된 지도는 쓰지 않는다 ----------

    private val good = RailRouteCases.edges()

    @Test
    fun sampleMapIsValid() {
        assertTrue(RouteMap.problems("korail", 4, good).isEmpty())
        assertNotNull(RouteMap.of("korail", 4, good))
    }

    @Test
    fun damagedMapsAreRejected() {
        val damaged = mapOf(
            "빈 지도" to emptyList(),
            "다음 화면이 지도에 없음" to good + RouteEdge("e99", "K1_MAIN", "date", RouteAction.TAP, "K9_NOWHERE"),
            "같은 길 번호" to good + good.first().copy(goal = "other"),
            "겹치는 길" to good + good.first().copy(id = "e02-copy", next = "K1_MAIN"),
            "빈 화면 키" to good + RouteEdge("e98", "", "date", RouteAction.TAP, null),
            "조건이 섞인 길" to good + RouteEdge("e97", "K2_STATION", "arrival", RouteAction.TAP, "K1_MAIN"),
        )

        damaged.forEach { (name, edges) ->
            assertNull(name, RouteMap.of("korail", 4, edges))
        }
        assertNull("판 번호 0", RouteMap.of("korail", 0, good))
        assertNull("앱 이름 없음", RouteMap.of(" ", 4, good))
    }

    @Test
    fun changingSourceListAfterCreationDoesNotChangeMap() {
        val source = good.toMutableList()
        val checked = requireNotNull(RouteMap.of("korail", 4, source))
        val before = RouteDecider.decide(checked, "departure", "K1_MAIN")

        // 검사를 통과한 뒤 밖에서 원본 목록의 다음 화면을 지도에 없는 화면으로 바꾼다.
        val index = source.indexOfFirst { it.id == "e02-departure" }
        source[index] = source[index].copy(next = "UNKNOWN")
        val after = RouteDecider.decide(checked, "departure", "K1_MAIN") as RouteDecision.Step

        assertEquals(before, after)
        assertEquals("K2_STATION", after.edge.next)
        assertEquals(good.size, checked.edges.size)
    }
}
