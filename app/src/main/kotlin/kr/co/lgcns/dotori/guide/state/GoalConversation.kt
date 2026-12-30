package kr.co.lgcns.dotori.guide.state

import kr.co.lgcns.dotori.guide.input.AnswerPrompt
import kr.co.lgcns.dotori.guide.response.C1IntentResponse
import kr.co.lgcns.dotori.guide.response.C1Notice
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import kr.co.lgcns.dotori.guide.session.GoalJudgement
import kr.co.lgcns.dotori.guide.session.GoalKeeper
import kr.co.lgcns.dotori.guide.session.GoalVerdict
import kr.co.lgcns.dotori.guide.session.GuideGoal

/*
 * 3.5.2.2 일반 앱의 목표 확인과 수정 입력 상태.
 *
 * intent 응답을 받을 때마다 GoalKeeper로 목표를 판정하고, 일반 앱이 다음에 보여 줄 것 하나를 정한다.
 * 화면 그리기와 서버 호출은 하지 않는다. 사용자의 답은 질문 하나에 한 번만 내보낸다.
 */

/** 일반 앱이 다음에 할 일 하나. */
sealed interface GoalStep {
    /**
     * 되묻기(07 앱 · 08 할 일 · 조건). 후보가 없으면 말하기 · 글자로 답한다.
     * [notices]는 질문과 같이 온 알림이다. 질문보다 먼저 한 번 읽는다.
     * [limitReached]면 서버가 되묻기 한도에 닿았다고 알린 질문이다. 후보로만 답한다.
     */
    data class Question(
        val key: String, val text: String, val options: List<String>, val notices: List<C1Notice> = emptyList(),
        val limitReached: Boolean = false,
    ) : GoalStep

    /** 단순 확인(네 · 아니요). 되묻기와 다르게 그린다. [notices]는 [Question]과 같다. */
    data class Confirm(val key: String, val text: String, val notices: List<C1Notice> = emptyList()) : GoalStep

    /** 확인이 끝나 목표 앱을 연다. */
    data class OpenApp(val packageName: String) : GoalStep

    /** WAIT. [retryAfterMs] 뒤 같은 발화 번호로 다시 묻는다. */
    data class Wait(val retryAfterMs: Long) : GoalStep

    /**
     * 목표가 깨졌거나 서버 근거가 없다. 다음 확인 단계로 넘기지 않고 이전 목표를 유지한다.
     * [goal]은 앱이 아직 믿는 목표다.
     */
    data class Hold(val verdict: GoalVerdict, val goal: GuideGoal?) : GoalStep

    /** 같은 응답을 다시 받았거나 다른 세션 · 모르는 명령이다. 아무것도 하지 않는다. */
    data class Ignore(val verdict: GoalVerdict) : GoalStep

    /**
     * 이 단계에서 다루지 않는 응답(안내 밖 말 알림 · DONE 등). 다음 단계(안내 엔진)로 넘긴다.
     * [notices]는 DONE · STOP과 같이 온 알림이다. [GuideAction.Notify]는 알림을 이미 갖고 있어 비워 둔다.
     */
    data class PassOn(val action: GuideAction, val notices: List<C1Notice> = emptyList()) : GoalStep
}

/** 사용자의 답 하나를 서버로 보낼 내용. 같은 세션에서 새 발화로 보낸다. */
data class GoalAnswer(val sessionId: String, val promptKey: String, val text: String)

/** 상태 기록 한 줄. 받은 응답과 내보낸 답이 차례로 쌓인다. */
sealed interface GoalLogLine {
    data class Received(val judgement: GoalJudgement, val step: GoalStep) : GoalLogLine
    data class Answered(val answer: GoalAnswer) : GoalLogLine
}

/** 안내 한 번(세션 하나)의 목표 확인 대화. 안내마다 새로 만든다. */
class GoalConversation {
    private val keeper = GoalKeeper()
    private var session: String? = null
    private var shown: GoalStep? = null
    private var answeredKey: String? = null
    private val lines = mutableListOf<GoalLogLine>()

    /** 지금 앱이 믿는 목표 */
    val goal: GuideGoal? get() = keeper.goal

    /** 지금 화면에 둔 질문 또는 확인. 없으면 null */
    val prompt: GoalStep? get() = shown

    val log: List<GoalLogLine> get() = lines.toList()

    /** 서버로 내보낸 답 수. 새 요청을 끼워 넣지 않았는지 이 수로 본다. */
    val answersSent: Int get() = lines.count { it is GoalLogLine.Answered }

    @Synchronized
    fun receive(r: C1IntentResponse): GoalStep {
        val judgement = keeper.accept(r)
        val step = stepFor(r, judgement)
        if (judgement.applied) session = r.sessionId
        if (step is GoalStep.Question || step is GoalStep.Confirm) {
            if (step != shown) answeredKey = null
            shown = step
        } else if (step is GoalStep.PassOn && keeper.keepsQuestion(r, step.action, judgement.verdict)) {
            // 알림은 하던 것을 그대로 둔다. 기다리던 질문이 있으면 방금 한 말은 답이 아니었으므로 다시 답할 수 있다.
            // 한도 질문은 말이 아니라 후보를 고른 것이라 답한 상태를 지킨다.
            if ((shown as? GoalStep.Question)?.limitReached != true) answeredKey = null
        } else if (step is GoalStep.OpenApp || step is GoalStep.PassOn) {
            // 앱을 열거나 취소 · 중단 · 수정 결과로 넘긴 뒤에는 이전 질문에 답하지 않는다.
            shown = null
        }
        lines += GoalLogLine.Received(judgement, step)
        return step
    }

    /**
     * 화면의 질문에 답한다. 후보 버튼 · 말 · 글자 모두 여기로 온다.
     * 질문 하나에 첫 답만 돌려주고, 같은 질문에 다시 답하면 null이다.
     * 되묻기 한도에 닿은 질문은 보여 준 후보만 답으로 받는다.
     */
    @Synchronized
    fun answer(raw: String?): GoalAnswer? {
        val sid = session ?: return null
        val key = when (val p = shown) {
            is GoalStep.Question -> p.key
            is GoalStep.Confirm -> p.key
            else -> return null
        }
        if (answeredKey == key) return null
        val text = raw?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val limited = (shown as? GoalStep.Question)?.takeIf { it.limitReached }
        if (limited != null && text !in AnswerPrompt.limitOptions(limited.options)) return null
        answeredKey = key
        return GoalAnswer(sid, key, text).also { lines += GoalLogLine.Answered(it) }
    }

    private fun stepFor(r: C1IntentResponse, j: GoalJudgement): GoalStep = when (j.verdict) {
        GoalVerdict.REJECTED, GoalVerdict.DUPLICATE -> GoalStep.Ignore(j.verdict)
        GoalVerdict.WAITING -> GoalStep.Wait(r.retryAfterMs ?: 0)
        // 세션 · 중복 · 유효성 검사를 통과한 취소(DONE)와 중단(STOP)은 goal이 없어도 목표 비교에 막히지 않는다.
        // 원래 동작과 사유를 그대로 다음 처리기로 넘긴다. 취소는 종료, 확인 거절은 세션을 두고 진행만 멈춘다.
        else -> when (val action = GuideResponseInterpreter.intent(r)) {
            // 안내를 이어 가라는 GUIDE도 넘긴다. 받을 목표인지는 GoalKeeper가 이미 정했다.
            is GuideAction.Notify -> when {
                j.verdict != GoalVerdict.BROKEN -> GoalStep.PassOn(action)
                action.notices.isNotEmpty() -> GoalStep.PassOn(action.copy(goal = null))
                else -> GoalStep.Hold(j.verdict, keeper.goal)
            }
            is GuideAction.Done, is GuideAction.Stop -> GoalStep.PassOn(action, r.notices)
            else -> when (j.verdict) {
                // 첫 응답에 goal이 없으면 비교할 목표도 없다. 질문은 그대로 보여 준다(07 빈 목표).
                // 목표가 있어도 goal 없는 되묻기(QUESTION)는 보여 준다. 확인에 「아니요」 뒤 「어떻게 바꿀까요?」가 이 경우다.
                // 묻기만 하고 목표는 바꾸지 않으며, 그 답 뒤의 goal은 지금 목표와 다시 비교한다(#38 리뷰).
                // goal 없는 확인(CONFIRM) · 앱 열기는 근거 없이 다음 단계로 가므로 그대로 Hold다.
                GoalVerdict.UNVERIFIED ->
                    if (keeper.goal == null || isQuestion(r)) forward(r) else GoalStep.Hold(j.verdict, keeper.goal)
                GoalVerdict.BROKEN -> GoalStep.Hold(j.verdict, keeper.goal)
                else -> forward(r)
            }
        }
    }

    /** QUESTION이라고 분명히 적힌 되묻기만. 모르는 ask.type은 질문으로 치지 않는다. */
    private fun isQuestion(r: C1IntentResponse): Boolean =
        (GuideResponseInterpreter.intent(r) as? GuideAction.Ask)?.ask?.type == QUESTION

    private fun forward(r: C1IntentResponse): GoalStep = when (val action = GuideResponseInterpreter.intent(r)) {
        is GuideAction.Ask -> if (action.ask.type == CONFIRM) {
            GoalStep.Confirm(r.utteranceId, action.ask.text, r.notices)
        } else {
            GoalStep.Question(r.utteranceId, action.ask.text, action.ask.options, r.notices, action.limitReached)
        }
        is GuideAction.OpenApp -> GoalStep.OpenApp(action.packageName)
        else -> GoalStep.PassOn(action)
    }

    private companion object {
        const val CONFIRM = "CONFIRM"
        const val QUESTION = "QUESTION"
    }
}
