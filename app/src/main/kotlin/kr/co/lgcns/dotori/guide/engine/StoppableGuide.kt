package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.ConnectomeStep
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.InterpretedResponse
import kr.co.lgcns.dotori.guide.response.TapPolicy
import kr.co.lgcns.dotori.guide.session.GuideCloseGate

/** 안내가 시키는 일. 차례대로 실행한다. */
internal sealed interface RunCommand {

    /** 표시 · 음성 · 화면 읽기. [ConfirmCommand.Send]와 서버에 묻는 명령은 여기로 나오지 않고 [Send]로 나온다. */
    data class Do(val command: ConfirmCommand) : RunCommand

    /** `next`를 한 번 보낸다. [goal]이 있으면 함께 실어, 세션이 만료됐어도 그 목표로 이어 간다. */
    data class Send(val sessionId: String, val request: ConfirmRequest, val goal: GuideGoalValues?) : RunCommand

    /** `guideEnd(USER_STOP)`을 한 번 보낸다. */
    data class End(val sessionId: String) : RunCommand
}

/** 안내 중인 목표. [slots]에는 표시용 값(date_say 등)을 넣지 않는다. */
internal data class GuideGoalValues(val feature: String, val slots: Map<String, String>)

/**
 * 3.5.1.4 안내 중단과 재개. [ConfirmingGuide]를 감싸 화면 · 응답 · 버튼은 이쪽으로만 받는다.
 *
 * - 503 「끝내기」: 표시와 기다리던 요청을 버린다. 세션과 목표는 남고 end는 보내지 않는다.
 * - 「이어서 하기」: 새로 읽은 화면으로 다시 정한다. 같은 세션에 새 요청 번호와 화면 번호를 쓴다.
 * - 「닫기」: end(USER_STOP)를 한 번 보낸다.
 * - 민감 화면(기기 판정, 서버의 STOP + SENSITIVE_SCREEN): 등록된 일반 화면이 나올 때까지 아무것도 보내지 않는다.
 *   등록되지 않은 화면은 카드사 · 인증 화면일 수 있어 일반 화면으로 보지 않는다.
 * - 통신 · 표시 · 음성은 하지 않는다. 같은 스레드(메인)에서 부른다고 가정한다.
 *
 * @param clock 지난 시간을 재는 시계(밀리초). 휴대폰 시각을 바꿔도 달라지지 않는 것을 쓴다.
 */
internal class StoppableGuide(
    private val inner: ContinuousGuide,
    private val guide: ConfirmingGuide,
    private val newRequestId: () -> String,
    private val clock: () -> Long,
) {
    private enum class Phase { NONE, RUNNING, INTERRUPTED }

    /** 민감 화면에서 기다리는 중. [screen]은 서버가 멈추라고 한 화면이다. 기기는 일반 화면으로 봤더라도 그 화면에서는 이어 가지 않는다. */
    private data class Protection(val screen: String?)

    private var phase = Phase.NONE
    private var protection: Protection? = null
    private var gate = GuideCloseGate()
    private var lastSentAt = 0L
    private var owesGoal = false

    /** 확인이 아닌 일반 질문 중 답을 기다리는 것. */
    private var asking: ConfirmRequest? = null
    private var waiting = false

    /** 마지막으로 받은 화면 번호. 이어서 하기 뒤에는 이 번호를 쓰지 않는다. */
    private var lastSnapshot: String? = null
    private var staleSnapshot: String? = null

    var sessionId: String? = null
        private set

    val isInterrupted: Boolean get() = phase == Phase.INTERRUPTED
    val isProtected: Boolean get() = protection != null

    fun start(sessionId: String, feature: String, slots: Map<String, String>): Boolean {
        if (phase != Phase.NONE || sessionId.isBlank() || !inner.start(feature, slots)) return false
        this.sessionId = sessionId
        phase = Phase.RUNNING
        gate = GuideCloseGate()
        lastSentAt = clock()
        owesGoal = false
        lastSnapshot = null
        staleSnapshot = null
        return true
    }

    fun onScreen(snapshotId: String, elements: List<UiText>, login: LoginFacts = LoginFacts.UNKNOWN): List<RunCommand> {
        if (phase != Phase.RUNNING || snapshotId == staleSnapshot) return emptyList()
        staleSnapshot = null
        lastSnapshot = snapshotId
        val commands = guide.onScreen(snapshotId, elements, login)
        // 새 화면이거나 새로 할 일이 정해졌으면 앞 질문의 답은 쓰지 않는다.
        if (asking?.snapshotId != snapshotId || commands.isNotEmpty()) dropAsking()
        val held = protection
        // 이번 결제의 완료 화면이면 안내가 이미 끝났으므로 기다리지 않는다.
        if (held != null && inner.isGuiding) {
            val screen = inner.normalScreen
            if (screen == null || screen == held.screen) {
                // 화면은 기기 안에서만 본다. 이 사이 생긴 질문은 버리고, 돌아왔을 때 처음부터 다시 정하게 한다.
                guide.discard()
                return emptyList()
            }
        }
        protection = null
        if (commands.any { it is ConfirmCommand.Guide && it.turn.isSensitive }) {
            protection = Protection(screen = null)
            dropAsking()
        }
        return deliver(commands)
    }

    /** [sessionId]는 응답에 적힌 세션이다. 만료 뒤 목표로 새 세션이 열렸으면 바뀌어 온다. */
    fun onResponse(response: InterpretedResponse, sessionId: String? = null): List<RunCommand> {
        val request = current() ?: return emptyList()
        if (response.requestId != request.requestId || response.key != request.snapshotId) return emptyList()
        if (!sessionId.isNullOrBlank()) this.sessionId = sessionId
        val action = response.action
        if (action is GuideAction.Stop && action.reason == SENSITIVE_SCREEN) {
            protection = Protection(inner.screen)
            dropAsking()
            return guide.discard().map(RunCommand::Do) + RunCommand.Do(ConfirmCommand.Other(action))
        }
        return if (request == asking) answered(request, action) else deliver(guide.onResponse(response))
    }

    /** 끊김 · 429 · 503 뒤 같은 요청을 다시 보내도 되는지. 중단 · 민감 화면 · 새 화면 뒤에는 false다. */
    fun maySendAgain(requestId: String): Boolean = current()?.requestId == requestId

    /** WAIT 시간이 지났다. 기다리던 요청이 [requestId]가 아니면 보내지 않는다. */
    fun askWaiting(requestId: String): List<RunCommand> {
        val request = current()?.takeIf { it.requestId == requestId } ?: return emptyList()
        if (request != asking) return deliver(guide.askWaiting(requestId))
        return listOf(send(ConfirmRequest(request.snapshotId, newRequestId(), stuck = "WAITING").also { ask(it) }))
    }

    /** 404 SESSION_NOT_FOUND. 화면을 다시 읽어 목표를 실은 새 요청으로 이어 간다. */
    fun onSessionLost(requestId: String): List<RunCommand> {
        if (!maySendAgain(requestId)) return emptyList()
        owesGoal = true
        return restart()
    }

    fun onScrolled(orderedSnapshotId: String, result: ScrollResult): List<RunCommand> {
        if (phase != Phase.RUNNING || isProtected) return emptyList()
        val scrolled = inner.onScrolled(orderedSnapshotId, result) ?: return emptyList()
        return listOf(send(ConfirmRequest(scrolled.snapshotId, scrolled.requestId, scrolled.stuck).also { ask(it) }))
    }

    fun onChoice(confirmId: String, choice: ConfirmChoice) = whenRunning { guide.onChoice(confirmId, choice) }
    fun onVoice(confirmId: String, text: String) = whenRunning { guide.onVoice(confirmId, text) }
    fun onMenuEdit() = whenRunning { guide.onMenuEdit().also { if (it.isNotEmpty()) dropAsking() } }
    fun onEdited(changes: Map<String, String>) = whenRunning { guide.onEdited(changes) }
    fun askAgain() = whenRunning { guide.askAgain() }

    /** 결제 버튼을 눌렀는지는 완료 판정의 근거라 민감 화면에서도 받는다. 기기 안에서만 쓴다. */
    fun onTap(button: UiText): List<RunCommand> = if (phase == Phase.RUNNING) deliver(guide.onTap(button)) else emptyList()

    fun onPicked(done: Boolean = true) {
        if (phase == Phase.RUNNING) inner.onPicked(done)
    }

    /** 306 「끝내기」 → 503. end는 보내지 않는다. */
    fun interrupt(): List<RunCommand> {
        if (phase != Phase.RUNNING) return emptyList()
        phase = Phase.INTERRUPTED
        dropAsking()
        val cleared = guide.discard()
        // 멈춘 사이 다른 화면을 다녀올 수 있다. 앞 화면에서 이어 온 것으로 보지 않는다.
        inner.leave()
        return cleared.map(RunCommand::Do)
    }

    /** 503 「이어서 하기」. 민감 화면에서 멈췄으면 기다리는 상태도 그대로다. */
    fun resume(): List<RunCommand> {
        if (phase != Phase.INTERRUPTED) return emptyList()
        phase = Phase.RUNNING
        staleSnapshot = lastSnapshot
        return listOf(RunCommand.Do(ConfirmCommand.ReadScreen))
    }

    /**
     * 315 「다 했어요」. 말만으로 완료나 일반 화면으로 보지 않고 화면을 다시 읽어 정한다.
     * 서버가 멈추라고 한 화면이 등록된 일반 화면이면, 사용자가 마쳤다고 했으므로 그 화면에서도 이어 간다.
     */
    fun onProtectedDone(): List<RunCommand> {
        if (phase != Phase.RUNNING || !isProtected) return emptyList()
        protection = Protection(screen = null)
        staleSnapshot = lastSnapshot
        return listOf(RunCommand.Do(ConfirmCommand.ReadScreen))
    }

    /** 310 「계속하기」. 앞 명령을 버리고 지금 화면에서 다시 안내한다. */
    fun continueHere(): List<RunCommand> = if (phase != Phase.RUNNING || isProtected) emptyList() else restart()

    /** 503 「닫기」. 여러 번 눌러도 end는 한 번이다. */
    fun close(): List<RunCommand> {
        val id = sessionId ?: return emptyList()
        if (phase == Phase.NONE || !gate.claim(GuideCloseGate.Event.CLOSE, id)) return emptyList()
        val cleared = guide.stop()
        finish()
        return cleared.map(RunCommand::Do) + RunCommand.End(id)
    }

    private fun current(): ConfirmRequest? =
        if (phase != Phase.RUNNING || isProtected) null else asking ?: guide.pending

    private fun answered(request: ConfirmRequest, action: GuideAction): List<RunCommand> {
        if (action is GuideAction.Wait) {
            // 같은 요청의 WAIT가 또 와도 한 번만 기다린다.
            if (waiting) return emptyList()
            waiting = true
            return listOf(RunCommand.Do(ConfirmCommand.Wait(request.requestId, action.retryAfterMs, action.say)))
        }
        dropAsking()
        return when {
            action is GuideAction.Scroll && !inner.onScrollOrder(request.snapshotId, request.requestId) -> emptyList()
            // 확인을 거치지 않은 질문이다. 되돌릴 수 없는 버튼은 짚지 않는다.
            action is GuideAction.ConfirmBeforeTap || action is GuideAction.Highlight && action.tapPolicy != TapPolicy.GUIDE ->
                listOf(RunCommand.Do(ConfirmCommand.Refused))
            action is GuideAction.Done || action is GuideAction.Stop && action.reason == NO_AI_CONSENT -> {
                guide.stop()
                finish()
                listOf(RunCommand.Do(ConfirmCommand.Clear), RunCommand.Do(ConfirmCommand.Other(action)))
            }
            else -> listOf(RunCommand.Do(ConfirmCommand.Other(action)))
        }
    }

    private fun deliver(commands: List<ConfirmCommand>): List<RunCommand> {
        val out = commands.map { command ->
            val turn = (command as? ConfirmCommand.Guide)?.turn
            when {
                command is ConfirmCommand.Send -> {
                    dropAsking()
                    send(command.request)
                }
                turn is GuideTurn.AskServer -> send(ConfirmRequest(turn.snapshotId, newRequestId()).also { ask(it) })
                else -> RunCommand.Do(command)
            }
        }
        // 완료나 서버의 종료로 안내가 끝났다. 뒤에 「닫기」가 와도 USER_STOP을 보내지 않는다.
        if (!inner.isGuiding) finish()
        return out
    }

    private fun send(request: ConfirmRequest): RunCommand.Send {
        val now = clock()
        val goal = inner.goal.takeIf { owesGoal || now - lastSentAt >= SESSION_MS }
        lastSentAt = now
        owesGoal = false
        return RunCommand.Send(requireNotNull(sessionId), request, goal)
    }

    private fun restart(): List<RunCommand> {
        dropAsking()
        staleSnapshot = lastSnapshot
        return guide.discard().map(RunCommand::Do) + RunCommand.Do(ConfirmCommand.ReadScreen)
    }

    private fun ask(request: ConfirmRequest) {
        asking = request
        waiting = false
    }

    private fun dropAsking() {
        asking = null
        waiting = false
    }

    private fun finish() {
        phase = Phase.NONE
        protection = null
        dropAsking()
    }

    private inline fun whenRunning(block: () -> List<ConfirmCommand>): List<RunCommand> =
        if (phase != Phase.RUNNING || isProtected) emptyList() else deliver(block())

    /** 화면 정보를 보내면 안 되는 대기(민감 화면 · 결제). 로딩은 아니다. */
    private val GuideTurn.isSensitive: Boolean
        get() = this == GuideTurn.WaitLogin || this is GuideTurn.Wait && (!step.sendScreen || step.reason == ConnectomeStep.WaitReason.SENSITIVE)

    private companion object {
        const val SESSION_MS = 30 * 60 * 1000L
        const val SENSITIVE_SCREEN = "SENSITIVE_SCREEN"
        const val NO_AI_CONSENT = "NO_AI_CONSENT"
    }
}
