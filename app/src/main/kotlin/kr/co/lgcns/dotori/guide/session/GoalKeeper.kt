package kr.co.lgcns.dotori.guide.session

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kr.co.lgcns.dotori.guide.response.C1Ask
import kr.co.lgcns.dotori.guide.response.C1IntentResponse
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter

/*
 * 3.5.2.2 되묻기와 추가 답변 뒤 목표 유지 판정.
 *
 * intent 응답이 올 때마다 직전 목표(goal)와 새 목표를 비교해, 바뀐 값 · 그대로인 값 · 사라진 값을 적는다.
 * 앱은 목표를 새로 만들지 않는다. 서버가 보낸 goal만 비교하고, goal이 없으면 「미검증」으로 남긴다.
 */

/** 서버 goal을 `package` · `task` · `slots.<이름>` 키로 펼친 값. 비어 있는(null) 칸은 뺀다. */
data class GuideGoal(val values: Map<String, JsonElement>) {
    companion object {
        fun from(goal: JsonObject?): GuideGoal? {
            if (goal == null) return null
            val flat = linkedMapOf<String, JsonElement>()
            for ((key, value) in goal) if (key != SLOTS) flat[key] = value
            (goal[SLOTS] as? JsonObject)?.forEach { (key, value) -> flat["$SLOTS.$key"] = value }
            return GuideGoal(flat.filterValues { it !is JsonNull })
        }

        private const val SLOTS = "slots"
    }
}

/**
 * 앱이 받은 질문의 종류.
 * C1 0.11.0의 `ask.type`은 QUESTION · CONFIRM 둘뿐이라, QUESTION이 무엇을 묻는지는 그때의 goal로 짐작한다.
 * goal에 앱이 없으면 APP(07), 앱은 있고 할 일이 없으면 TASK(08), 둘 다 있으면 CONDITION이다.
 */
enum class AskKind { APP, TASK, CONDITION, CONFIRM }

enum class GoalVerdict {
    /** 바뀐 값 없이 모두 유지 */
    KEPT,

    /** 물어본 범위 안의 값만 바뀌거나 채워지고 나머지는 유지 */
    CHANGED,

    /** 고치지 않은 조건이 사라졌거나, 물어보지 않은 값이 바뀜. 앱은 이전 목표를 그대로 둔다 */
    BROKEN,

    /** 서버가 goal을 보내지 않아 유지 여부를 알 수 없음 */
    UNVERIFIED,

    /** WAIT. 아직 답이 아니라서 같은 발화 번호로 다시 묻는다. 처리한 번호로 치지 않는다 */
    WAITING,

    /** 이미 처리한 발화 번호. 다시 반영하지 않는다 */
    DUPLICATE,

    /** 다른 세션이거나 모르는 값(모르는 질문 유형 포함). 실행하지 않는다 */
    REJECTED,
}

/** 응답 하나의 판정 결과. 판정표 한 줄이 된다. */
data class GoalJudgement(
    val utteranceId: String,
    /** 이 응답 바로 앞에 받은 질문 종류. 첫 응답이면 null */
    val asked: AskKind?,
    val sameSession: Boolean,
    val newUtterance: Boolean,
    val kept: Set<String> = emptySet(),
    val changed: Set<String> = emptySet(),
    val filled: Set<String> = emptySet(),
    val lost: Set<String> = emptySet(),
    val verdict: GoalVerdict,
    /** 앱 상태(세션 · 목표 · 다음 질문)에 반영했는지 */
    val applied: Boolean,
    /** OPEN_APP의 app.package가 확인한 목표 앱(goal.package)과 다름 */
    val appMismatch: Boolean = false,
)

/** 안내 한 번(세션 하나)의 목표를 지킨다. 안내마다 새로 만든다. */
class GoalKeeper {
    private var session: String? = null
    private val handled = mutableSetOf<String>()
    private var pending: AskKind? = null

    /** 지금 앱이 믿는 목표. BROKEN · UNVERIFIED 응답은 이 값을 바꾸지 않는다 */
    var goal: GuideGoal? = null
        private set

    /** 안내 중인 목표. 안내 중 고친 값을 「아니요」로 물리면 서버가 이 목표를 돌려보낸다(C1 0.18.0) */
    private var running: GuideGoal? = null
    private var openedWithoutGoal: String? = null

    private val history = mutableListOf<GoalJudgement>()

    /** 받은 응답마다 한 줄씩 쌓인 상태 기록 */
    val log: List<GoalJudgement> get() = history.toList()

    /**
     * 응답 하나를 판정한다. 앱은 직전 goal과 새 goal의 항목별 변경 · 유지 · 누락만 본다.
     * 사용자가 실제로 요청한 변경과 일치하는지는 AI · 플랫폼이 검증한다(12/22 석주 · 우진 협의). 앱은 발화를 해석하지 않는다.
     */
    @Synchronized
    fun accept(r: C1IntentResponse): GoalJudgement {
        val sameSession = session == null || session == r.sessionId
        val newUtterance = r.utteranceId !in handled
        // 일반 해석기는 다른 앱 실행을 거절한다. 목표 비교에서는 같은 불일치를 BROKEN으로 보류한다.
        val action = GuideResponseInterpreter.intent(r)
        val appMismatch = GuideResponseInterpreter.openAppMismatch(r)

        val judgement = when {
            !sameSession || (action is GuideAction.Reject && !appMismatch) || isUnknownAsk(action) ->
                skip(r, sameSession, newUtterance, GoalVerdict.REJECTED)
            !newUtterance -> skip(r, sameSession, newUtterance = false, GoalVerdict.DUPLICATE)
            action is GuideAction.Wait -> skip(r, sameSession, newUtterance, GoalVerdict.WAITING)
            else -> compare(r, action, appMismatch)
        }
        history += judgement
        return judgement
    }

    /** C1의 ask.type은 QUESTION · CONFIRM 둘뿐이다. 모르는 유형은 목표와 질문 상태를 바꾸기 전에 막는다(#38 리뷰). */
    private fun isUnknownAsk(action: GuideAction) = action is GuideAction.Ask && action.ask.type != QUESTION && action.ask.type != CONFIRM

    private fun skip(r: C1IntentResponse, sameSession: Boolean, newUtterance: Boolean, verdict: GoalVerdict) =
        GoalJudgement(r.utteranceId, pending, sameSession, newUtterance, verdict = verdict, applied = false)

    private fun compare(r: C1IntentResponse, action: GuideAction, appMismatch: Boolean): GoalJudgement {
        val asked = pending
        val before = goal?.values.orEmpty()
        val after = GuideGoal.from(r.goal)

        val now = after?.values.orEmpty()
        val kept = before.keys.filter { it in now && now[it] == before[it] }.toSet()
        val changed = before.keys.filter { it in now && now[it] != before[it] }.toSet()
        val lost = if (after == null) emptySet() else before.keys - now.keys
        val filled = now.keys - before.keys

        val isNotice = action is GuideAction.Notify

        // CHANGED는 값이 바뀌었다는 뜻이다. 사용자가 요청한 변경과 일치하는지까지 보장하지 않는다.
        // 여러 조건이 함께 바뀌었다는 이유만으로 막지 않는다(#38 리뷰 ③).
        val verdict = when {
            after == null -> GoalVerdict.UNVERIFIED
            // 안내를 이어 가라는 응답은 새 목표를 만들지 않는다. 지금 목표이거나 안내하던 목표로 돌아갈 때만 받는다.
            // 목표 없이 앱을 연 이전 서버 응답은 같은 앱의 첫 재개 응답에서만 목표를 채울 수 있다.
            isNotice && r.notices.isEmpty() && goal == null && openedWithoutGoal != null &&
                now[PACKAGE] == JsonPrimitive(openedWithoutGoal) -> GoalVerdict.CHANGED
            isNotice -> when (after) {
                goal -> GoalVerdict.KEPT
                running -> GoalVerdict.CHANGED
                else -> GoalVerdict.BROKEN
            }
            lost.isNotEmpty() -> GoalVerdict.BROKEN
            changed.any { !allowed(asked, it) } -> GoalVerdict.BROKEN
            appMismatch -> GoalVerdict.BROKEN
            changed.isEmpty() && filled.isEmpty() -> GoalVerdict.KEPT
            else -> GoalVerdict.CHANGED
        }

        session = r.sessionId
        handled += r.utteranceId
        if (action is GuideAction.OpenApp && after == null && goal == null) openedWithoutGoal = action.packageName
        else if (after != null || action !is GuideAction.Notify) openedWithoutGoal = null
        if (verdict == GoalVerdict.KEPT || verdict == GoalVerdict.CHANGED) goal = after
        // 알림이 없는 GUIDE는 안내 중 수정에 「네」 · 「아니요」로 답한 결과다. 그때부터 그 목표로 안내한다.
        val accepted = verdict == GoalVerdict.KEPT || verdict == GoalVerdict.CHANGED
        if (accepted && (action is GuideAction.OpenApp || isNotice && r.notices.isEmpty())) running = goal
        if (!keepsQuestion(r, action, verdict)) pending = (action as? GuideAction.Ask)?.let { kindOf(it.ask, goal) }

        return GoalJudgement(
            utteranceId = r.utteranceId,
            asked = asked,
            sameSession = true,
            newUtterance = true,
            kept = kept,
            changed = changed,
            filled = filled,
            lost = lost,
            verdict = verdict,
            applied = true,
            appMismatch = appMismatch,
        )
    }

    /** 안내 밖 말 알림은 기다리던 질문을 그대로 둔다. 목표가 되돌아갔으면 그 질문은 끝난 것이다. */
    internal fun keepsQuestion(r: C1IntentResponse, action: GuideAction, verdict: GoalVerdict) =
        action is GuideAction.Notify && r.notices.isNotEmpty() && verdict != GoalVerdict.CHANGED

    /** 질문 종류마다 바뀌어도 되는 값. 비어 있던 값을 채우는 것은 언제나 된다. */
    private fun allowed(asked: AskKind?, key: String): Boolean = when (asked) {
        AskKind.APP -> key == PACKAGE
        AskKind.TASK -> key == TASK
        // 조건 되묻기 · 확인 질문 뒤 「도착지는 부산으로」처럼 고치는 말 · 질문 없이 들어온 말: 조건만 바뀔 수 있다.
        AskKind.CONDITION, AskKind.CONFIRM, null -> key.startsWith(SLOT_PREFIX)
    }

    private fun kindOf(ask: C1Ask, goal: GuideGoal?): AskKind = when {
        ask.type == CONFIRM -> AskKind.CONFIRM
        goal?.values?.get(PACKAGE) == null -> AskKind.APP
        goal.values[TASK] == null -> AskKind.TASK
        else -> AskKind.CONDITION
    }

    private companion object {
        const val PACKAGE = "package"
        const val TASK = "task"
        const val SLOT_PREFIX = "slots."
        const val CONFIRM = "CONFIRM"
        const val QUESTION = "QUESTION"
    }
}
