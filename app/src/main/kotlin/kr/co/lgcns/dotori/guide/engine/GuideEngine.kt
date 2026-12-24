package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.RouteAction
import kr.co.lgcns.dotori.data.route.RouteDecider
import kr.co.lgcns.dotori.data.route.RouteDecision
import kr.co.lgcns.dotori.data.route.RouteEdge
import kr.co.lgcns.dotori.data.route.RouteMap

/** 안내 엔진이 다음에 할 일. 화면 표시(선아)와 서버 요청(석주)은 이 결과를 받아서 한다. */
internal sealed interface GuideCommand {

    /**
     * 커넥톰의 길 [edge]를 안내한다. [bubble]이 false면 테두리만 그린다.
     * [firstStep]은 이번 안내의 첫 단계인지다.
     */
    data class Show(val edge: RouteEdge, val bubble: Boolean, val firstStep: Boolean) : GuideCommand

    /** 다음 단계가 대상 앱 로그인이다. 314를 먼저 보이고 사용자가 직접 로그인하기를 기다린다. */
    data object WaitLogin : GuideCommand

    /** 기기에서 정하지 못했다. 서버 판단으로 넘긴다(전송 가능 여부 검사는 data.remote가 한다). */
    data class AskServer(val reason: RouteDecision.Reason) : GuideCommand
}

/**
 * 3.5.1.1 안내 엔진의 시작점. 목표와 현재 화면 키를 받아 첫 행동, 로그인 대기, 서버 판단 중 하나를 고른다.
 *
 * - 공통 실행 기반(GuideRuntime)이 받아 준 시작 요청 한 번에 [start]를 한 번 부른다. 엔진은 세션을 따로 만들지 않는다.
 * - 화면 키가 들어올 때마다 [onScreen]으로 다음 할 일을 찾는다.
 * - 같은 화면에서 같은 판단이 다시 나오면(화면 재구독, 회전) 명령을 다시 내지 않고 null을 돌려준다.
 * - 통신 · 표시 · 음성은 하지 않는다. 같은 스레드(메인)에서 부른다고 가정한다.
 */
internal class GuideEngine(private val loadMap: () -> RouteMap?) {

    private var goal: String? = null
    private var map: RouteMap? = null
    private var shownSteps = 0

    /** 마지막으로 낸 명령과 그때 화면. 같은 것을 두 번 내지 않기 위해 둔다. */
    private var lastScreen: String? = null
    private var lastCommand: GuideCommand? = null

    val isGuiding: Boolean get() = goal != null

    /**
     * 안내를 시작한다. 이미 안내 중이면 false를 돌려주고 아무것도 바꾸지 않는다(안내 중 새 요청은 받지 않는다).
     * 지도는 여기서 한 번 읽는다. 손상된 지도는 [RouteMap.of]가 null로 돌려주므로 쓰지 않는다.
     */
    fun start(goal: String): Boolean {
        if (isGuiding || goal.isBlank()) return false
        this.goal = goal
        this.map = loadMap()
        shownSteps = 0
        lastScreen = null
        lastCommand = null
        return true
    }

    /**
     * 현재 화면 키가 들어왔다. 새로 할 일이 있으면 명령을, 이미 낸 명령과 같으면 null을 돌려준다.
     * 안내 중이 아니면 늘 null이다.
     */
    fun onScreen(
        screen: String,
        targetVisible: Boolean? = null,
        login: LoginFacts = LoginFacts.UNKNOWN,
    ): GuideCommand? {
        val goal = goal ?: return null
        val command = decide(goal, screen, targetVisible, login)
        if (screen == lastScreen && sameDecision(command, lastCommand)) return null
        lastScreen = screen
        lastCommand = command
        if (command is GuideCommand.Show) shownSteps++
        return command
    }

    /** 첫 단계 표시처럼 횟수에 따라 바뀌는 값은 빼고, 같은 길 · 같은 대기 · 같은 이유인지만 본다. */
    private fun sameDecision(a: GuideCommand, b: GuideCommand?): Boolean = when (a) {
        is GuideCommand.Show -> b is GuideCommand.Show && a.edge == b.edge
        else -> a == b
    }

    /** 끝내기 · 취소 · 닫기. 서버 종료 요청은 보내지 않는다(guide.session이 따로 판단). */
    fun stop() {
        goal = null
        map = null
        shownSteps = 0
        lastScreen = null
        lastCommand = null
    }

    private fun decide(goal: String, screen: String, targetVisible: Boolean?, login: LoginFacts): GuideCommand {
        if (LoginGate.mustWait(login)) return GuideCommand.WaitLogin
        return when (val decision = RouteDecider.decide(map, goal, screen, targetVisible)) {
            is RouteDecision.Step -> {
                val first = shownSteps == 0
                GuideCommand.Show(decision.edge, bubble = needsBubble(decision.edge, first), firstStep = first)
            }
            is RouteDecision.Unresolved -> GuideCommand.AskServer(decision.reason)
        }
    }

    /**
     * 말풍선을 띄울지. important가 false면 테두리만 그린다(없으면 true).
     * - 안내의 첫 단계는 값과 상관없이 말풍선을 띄운다(화면 명세 1219 「안내와 피드백」).
     * - 승인 단계와 직접 입력(쓰기)은 유지한다(3.5.1.1 완료 기준).
     * - 직접 고르기도 유지한다(rail-screen-check.md 3번 「직접 선택과 승인 단계는 생략하지 않습니다」).
     * - 화면 밖 버튼을 찾는 밀기도 유지한다. 방향 화살표와 함께 「아래에 있어요. 화면을 밀어 주세요」 같은
     *   문구가 있어야 한다(화면 명세 확정본 화면 305 「화면 밖」 · 「중요하지 않은 단계 표시」, APP-06-05).
     */
    private fun needsBubble(edge: RouteEdge, firstStep: Boolean): Boolean =
        firstStep || edge.isImportant || edge.needsApproval ||
            edge.action == RouteAction.INPUT || edge.action == RouteAction.PICK_BY_USER ||
            edge.action == RouteAction.SCROLL
}
