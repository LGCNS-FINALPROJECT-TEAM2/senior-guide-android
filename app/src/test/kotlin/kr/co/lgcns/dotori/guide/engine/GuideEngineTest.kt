package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.RailRouteCases
import kr.co.lgcns.dotori.data.route.RouteAction
import kr.co.lgcns.dotori.data.route.RouteDecision
import kr.co.lgcns.dotori.data.route.RouteEdge
import kr.co.lgcns.dotori.data.route.RouteMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** P1 화면 없이 공통 엔진에 표본 화면 키를 차례로 넣는다. */
class GuideEngineTest {

    private var loads = 0
    private val engine = GuideEngine { loads++; RailRouteCases.map() }

    // ---------- 첫 명령은 한 번만 ----------

    @Test
    fun homeThenStationGivesFirstCommandOnce() {
        engine.start("departure")

        val first = engine.onScreen("K1_MAIN") as GuideCommand.Show
        val repeat = engine.onScreen("K1_MAIN")
        val station = engine.onScreen("K2_STATION") as GuideCommand.Show

        assertEquals("e02-departure", first.edge.id)
        assertTrue(first.firstStep)
        assertNull("같은 화면을 다시 받아도 명령을 다시 내지 않는다", repeat)
        assertEquals("e03-pick-departure", station.edge.id)
        assertFalse(station.firstStep)
        assertEquals(RouteAction.PICK_BY_USER, station.edge.action)
    }

    @Test
    fun arrivalFlowFollowsVisibility() {
        engine.start("arrival")

        val home = engine.onScreen("K1_MAIN") as GuideCommand.Show
        val offscreen = engine.onScreen("K2_STATION", targetVisible = false) as GuideCommand.Show
        val visible = engine.onScreen("K2_STATION", targetVisible = true) as GuideCommand.Show

        assertEquals("e03b-arrival", home.edge.id)
        assertEquals("e03d-scroll-station", offscreen.edge.id)
        assertEquals("e03c-pick-arrival", visible.edge.id)
        assertTrue("첫 단계에서는 중요도와 관계없이 말풍선을 표시한다", home.bubble)
        assertFalse("두 번째 이후 도착역 선택은 important=false이므로 테두리만 표시한다", visible.bubble)
    }

    @Test
    fun mapIsLoadedOncePerGuide() {
        engine.start("departure")
        engine.onScreen("K1_MAIN")
        engine.onScreen("K2_STATION")

        assertEquals(1, loads)
    }

    @Test
    fun newStartWhileGuidingIsRefused() {
        assertTrue(engine.start("departure"))
        assertFalse(engine.start("arrival"))

        val command = engine.onScreen("K1_MAIN") as GuideCommand.Show
        assertEquals("e02-departure", command.edge.id)
    }

    @Test
    fun nothingBeforeStartAndAfterStop() {
        assertNull(engine.onScreen("K1_MAIN"))

        engine.start("departure")
        engine.onScreen("K1_MAIN")
        engine.stop()

        assertNull(engine.onScreen("K1_MAIN"))
        assertFalse(engine.isGuiding)
    }

    @Test
    fun restartAfterStopGivesFirstStepAgain() {
        engine.start("departure")
        engine.onScreen("K1_MAIN")
        engine.stop()
        engine.start("departure")

        val again = engine.onScreen("K1_MAIN") as GuideCommand.Show
        assertTrue(again.firstStep)
    }

    // ---------- 말풍선 ----------

    @Test
    fun importantFalseDrawsBorderOnlyAfterFirstStep() {
        engine.start("arrival")
        // 도착역 진입(e03b)은 important false지만 안내의 첫 단계라 말풍선을 띄운다.
        val first = engine.onScreen("K1_MAIN") as GuideCommand.Show
        assertTrue(first.bubble)

        engine.stop()
        val notFirst = GuideEngine { RouteMap.of("korail", 4, listOf(
            RouteEdge("a", "S1", "g", RouteAction.TAP, "S2"),
            RouteEdge("b", "S2", "g", RouteAction.TAP, "S1", important = false),
        )) }
        notFirst.start("g")
        notFirst.onScreen("S1")
        val border = notFirst.onScreen("S2") as GuideCommand.Show
        assertFalse("important false 누르기는 테두리만", border.bubble)
    }

    @Test
    fun approvalAndDirectInputKeepBubble() {
        val engine = GuideEngine { RouteMap.of("korail", 4, listOf(
            RouteEdge("a", "S1", "g", RouteAction.TAP, "S2"),
            RouteEdge("b", "S2", "g", RouteAction.TAP, "S3", important = false, needsApproval = true),
            RouteEdge("c", "S3", "g", RouteAction.INPUT, "S4", important = false),
            RouteEdge("d", "S4", "g", RouteAction.PICK_BY_USER, "S1", important = false),
        )) }
        engine.start("g")
        engine.onScreen("S1")

        assertTrue("승인 단계", (engine.onScreen("S2") as GuideCommand.Show).bubble)
        assertTrue("직접 입력", (engine.onScreen("S3") as GuideCommand.Show).bubble)
        assertTrue("직접 고르기", (engine.onScreen("S4") as GuideCommand.Show).bubble)
    }

    @Test
    fun offscreenScrollKeepsBubbleEvenIfNotImportant() {
        val engine = GuideEngine { RouteMap.of("korail", 4, listOf(
            RouteEdge("a", "S1", "g", RouteAction.TAP, "S2"),
            RouteEdge("b", "S2", "g", RouteAction.SCROLL, "S1", important = false),
        )) }
        engine.start("g")
        engine.onScreen("S1")

        val scroll = engine.onScreen("S2") as GuideCommand.Show
        assertFalse("첫 단계가 아니다", scroll.firstStep)
        assertTrue("화면 밖 버튼을 찾는 밀기는 important false여도 말풍선(화면 305)", scroll.bubble)
    }

    @Test
    fun sampleOffscreenStationAfterFirstStepKeepsBubble() {
        // 표본의 밀기 길(e03d)을 important false로 바꿔도 말풍선이 남아야 한다.
        val edges = RailRouteCases.edges().map { if (it.id == "e03d-scroll-station") it.copy(important = false) else it }
        val engine = GuideEngine { RouteMap.of("korail", RailRouteCases.mapVersion, edges) }
        engine.start("arrival")
        engine.onScreen("K1_MAIN")

        // 역 선택 목록에서 원하는 역이 화면 아래에 있는 경우
        val offscreen = engine.onScreen("K2_STATION", targetVisible = false) as GuideCommand.Show

        assertEquals(RouteAction.SCROLL, offscreen.edge.action)
        assertFalse(offscreen.firstStep)
        assertTrue(offscreen.bubble)
    }

    // ---------- 서버 판단 · 손상 지도 ----------

    @Test
    fun unregisteredScreenGoesToServerOnce() {
        engine.start("departure")

        val ask = engine.onScreen("MOCK_UNKNOWN")
        val repeat = engine.onScreen("MOCK_UNKNOWN")

        assertEquals(GuideCommand.AskServer(RouteDecision.Reason.UNKNOWN_SCREEN), ask)
        assertNull(repeat)
    }

    @Test
    fun missingScreenKeyGoesToServerOnce() {
        engine.start("departure")

        val ask = engine.onScreen("")
        val repeat = engine.onScreen("")

        assertEquals("화면 키가 비어 있으면 짐작하지 않고 서버 판단", GuideCommand.AskServer(RouteDecision.Reason.UNKNOWN_SCREEN), ask)
        assertNull(repeat)
    }

    @Test
    fun damagedMapIsNeverUsed() {
        val damaged = RailRouteCases.edges() + RouteEdge("bad", "K1_MAIN", "date", RouteAction.TAP, "K9_NOWHERE")
        val engine = GuideEngine { RouteMap.of("korail", 4, damaged) }
        engine.start("departure")

        val command = engine.onScreen("K1_MAIN")

        assertEquals(GuideCommand.AskServer(RouteDecision.Reason.NO_MAP), command)
    }

    // ---------- 로그인 대기 ----------

    @Test
    fun everySampleLoginCaseGivesExpectedResult() {
        RailRouteCases.loginCases.forEach { case ->
            val engine = GuideEngine { RailRouteCases.map() }
            engine.start("departure")
            val facts = LoginFacts(case.required, LoginState.valueOf(case.state))

            val command = engine.onScreen("K1_MAIN", login = facts)

            val name = "${case.required} ${case.state}"
            when (case.expected) {
                "SHOW_314" -> assertEquals(name, GuideCommand.WaitLogin, command)
                "CONTINUE" -> assertEquals(name, "e02-departure", (command as GuideCommand.Show).edge.id)
                else -> error("모르는 기대 결과: ${case.expected}")
            }
        }
    }

    @Test
    fun onlyRequiredAndLoggedOutWaits() {
        val waits = listOf(true, false, null).flatMap { required ->
            LoginState.entries.filter { LoginGate.mustWait(LoginFacts(required, it)) }.map { required to it }
        }

        assertEquals(listOf(true to LoginState.LOGGED_OUT), waits)
    }

    @Test
    fun afterLoginTheFirstGuideComesOnce() {
        engine.start("departure")
        val out = LoginFacts(true, LoginState.LOGGED_OUT)
        val inside = LoginFacts(true, LoginState.LOGGED_IN)

        assertEquals(GuideCommand.WaitLogin, engine.onScreen("K1_MAIN", login = out))
        assertNull(engine.onScreen("K1_MAIN", login = out))
        val show = engine.onScreen("K1_MAIN", login = inside) as GuideCommand.Show
        assertNull(engine.onScreen("K1_MAIN", login = inside))

        assertTrue(show.firstStep)
    }
}
