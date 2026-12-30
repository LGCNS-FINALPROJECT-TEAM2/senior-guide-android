package kr.co.lgcns.dotori.guide.response

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal data class GuideHttpError(val status: Int, val code: String?, val retryAfterSeconds: Long?) {
    val serverBusy: Boolean get() = status == 503 && code == "SERVER_BUSY"
}

/**
 * C1 안내 응답을 [GuideAction]으로 바꾼다. intent GUIDE는 0.18.0의 두 가지 형태를 지원한다.
 *
 * 원칙: 확실히 아는 모양만 실행 결과로 내보낸다. 모르는 값이나 계약과 다른 모양은 [GuideAction.Reject]로 돌려
 * 강조 · 음성 · 재조회를 하지 않게 한다. status를 먼저 보고, 그다음 reason을 본다.
 */
object GuideResponseInterpreter {

    /** C1 오류 응답은 WAIT와 별개다. 개발자용 메시지와 추적 번호는 보관하지 않는다. */
    internal fun httpError(status: Int, body: String?, retryAfter: String?): GuideHttpError {
        val root = try {
            body?.let { Json.parseToJsonElement(it) as? JsonObject }
        } catch (_: IllegalArgumentException) {
            null
        }
        val code = (root?.get("error") as? JsonObject)?.get("code") as? JsonPrimitive
        val seconds = retryAfter?.trim()?.toLongOrNull()?.takeIf { it > 0 }
        return GuideHttpError(status, code?.takeIf { it.isString }?.content, seconds)
    }

    internal fun consentRevoked(action: GuideAction): Boolean =
        action is GuideAction.Stop && action.reason == NO_AI_CONSENT

    private val json = Json {
        // 서버가 칸을 더 보내도 읽기는 성공시킨다(새 버전 칸 · timing 등 측정용 칸).
        ignoreUnknownKeys = true
    }

    fun next(body: String): InterpretedResponse {
        val response = decode<C1NextResponse>(body) ?: return unreadable(body)
        return InterpretedResponse(response.requestId, response.snapshotId, next(response))
    }

    internal fun decodeIntent(body: String): C1IntentResponse? = decode<C1IntentResponse>(body)

    fun intent(body: String): InterpretedResponse {
        val response = decodeIntent(body) ?: return unreadable(body)
        return InterpretedResponse(response.requestId, response.utteranceId, intent(response))
    }

    fun end(body: String): InterpretedResponse {
        val response = decode<C1EndResponse>(body) ?: return unreadable(body)
        val action = if (response.status == DONE) {
            GuideAction.Done(response.say, userCancelled = false)
        } else {
            unknown("end status", response.status)
        }
        return InterpretedResponse(null, response.sessionId, action)
    }

    fun next(r: C1NextResponse): GuideAction = when (r.status) {
        GUIDE -> guide(r)
        CONFIRM -> when {
            r.target == null || r.confirm == null -> mismatch("CONFIRM에는 target과 confirm이 필요")
            r.scroll != null -> mismatch("CONFIRM에는 scroll이 오지 않음")
            !isSure(r) -> unsure()
            else -> GuideAction.ConfirmBeforeTap(r.target, r.confirm)
        }
        ASK -> when {
            r.ask == null -> mismatch("ASK에는 ask가 필요")
            r.target != null || r.scroll != null -> mismatch("next의 ASK에는 target · scroll이 오지 않음")
            else -> GuideAction.Ask(r.ask, r.say, r.reason)
        }
        OPEN_APP -> when {
            r.app == null -> mismatch("OPEN_APP에는 app이 필요")
            r.target != null || r.scroll != null -> mismatch("next의 OPEN_APP에는 target · scroll이 오지 않음")
            else -> GuideAction.OpenApp(r.app.packageName, r.app.deeplink, r.say)
        }
        PICK_BY_USER -> pickByUser(r.reason, r.say)
        NEED_IMAGE -> when {
            r.target != null || r.scroll != null -> mismatch("NEED_IMAGE에는 target · scroll이 오지 않음")
            else -> GuideAction.NeedImage(r.say)
        }
        WAIT -> waitAction(r.reason, r.retryAfterMs, r.say)
        STOP -> stop(r.reason, r.say, r.blocked, r.sensitiveKind)
        DONE -> GuideAction.Done(r.say, userCancelled = r.reason == USER_CANCELLED)
        else -> unknown("status", r.status)
    }

    fun intent(r: C1IntentResponse): GuideAction = when (r.status) {
        GUIDE -> continueIntent(r)
        CONFIRM -> mismatch("intent는 CONFIRM을 주지 않음")
        NEED_IMAGE -> mismatch("intent는 NEED_IMAGE를 주지 않음")
        ASK -> if (r.ask == null) mismatch("ASK에는 ask가 필요") else GuideAction.Ask(r.ask, r.say, r.reason)
        OPEN_APP -> if (r.app == null) {
            mismatch("OPEN_APP에는 app이 필요")
        } else {
            val goal = r.goal
            if (goal != null && (!validGoal(goal) || openAppMismatch(r)))
                mismatch("OPEN_APP 목표와 앱 정보 불일치")
            else GuideAction.OpenApp(r.app.packageName, r.app.deeplink, r.say, goal)
        }
        PICK_BY_USER -> pickByUser(r.reason, r.say)
        WAIT -> waitAction(r.reason, r.retryAfterMs, r.say)
        STOP -> stop(r.reason, r.say, blocked = null)
        DONE -> GuideAction.Done(r.say, userCancelled = r.reason == USER_CANCELLED)
        else -> unknown("status", r.status)
    }

    internal fun openAppMismatch(r: C1IntentResponse): Boolean =
        r.status == OPEN_APP && r.app != null && r.goal != null && validGoal(r.goal) &&
            r.goal["package"] != JsonPrimitive(r.app.packageName)

    private fun validGoal(goal: JsonObject): Boolean =
        listOf("package", "task").all { field ->
            val value = goal[field] as? JsonPrimitive
            value != null && value.isString && value.content.isNotBlank()
        } && ("slots" !in goal || goal["slots"] is JsonObject)

    private fun continueIntent(r: C1IntentResponse): GuideAction {
        val goal = r.goal
        if (goal != null && !validGoal(goal)) return mismatch("GUIDE 목표 형식 오류")
        if (r.notices.size > 5 || r.notices.any { it.text.isBlank() || it.text.length > 200 })
            return mismatch("GUIDE 알림 개수 또는 문구 오류")
        if (r.notices.isEmpty() && (goal == null || r.say.isNullOrBlank()))
            return mismatch("알림 없는 intent GUIDE에는 goal과 say가 필요")
        return GuideAction.Notify(r.notices, goal, r.say.takeIf { r.notices.isEmpty() })
    }

    private fun guide(r: C1NextResponse): GuideAction {
        // target과 scroll 중 정확히 하나만 와야 한다(C1 NextResponse allOf 첫 줄).
        if ((r.target == null) == (r.scroll == null)) {
            return mismatch("GUIDE에는 target과 scroll 중 하나만 와야 함")
        }
        r.scroll?.let { scroll ->
            val forward = when (scroll.dir) {
                "NEXT" -> true
                "PREV" -> false
                else -> return unknown("scroll.dir", scroll.dir)
            }
            val auto = when (scroll.mode) {
                "AUTO" -> true
                "USER" -> false
                else -> return unknown("scroll.mode", scroll.mode)
            }
            return GuideAction.Scroll(forward, auto, r.say)
        }
        val target = r.target ?: return mismatch("GUIDE에는 target과 scroll 중 하나만 와야 함")
        val policy = TapPolicy.entries.firstOrNull { it.name == r.tapPolicy }
            ?: return unknown("tapPolicy", r.tapPolicy)
        if (policy == TapPolicy.CONFIRM_THEN_GUIDE && r.confirmedId == null) {
            return mismatch("CONFIRM_THEN_GUIDE에는 confirmedId가 필요")
        }
        if (!isSure(r)) return unsure()
        return GuideAction.Highlight(target, policy, r.say, r.sub, r.confirmedId)
    }

    /**
     * 칸을 짚어도 되는지(C1 0.17.0). AI 판단은 점수가 [SURE] 이상일 때만이고, 점수가 없으면 확실하지 않은 것으로 본다.
     * 지도(MAP)와 규칙(RULE)은 점수에 뜻이 없어 보지 않는다. source가 없거나 다른 값이면 AI처럼 점수를 본다.
     */
    private fun isSure(r: C1NextResponse): Boolean =
        r.source == "MAP" || r.source == "RULE" || (r.confidence != null && r.confidence >= SURE)

    /** 서버의 말은 짚을 칸을 가리키므로 읽지 않는다. 표시 쪽이 「직접 골라 주세요」를 쓴다. */
    private fun unsure() = GuideAction.PickByUser(AI_UNSURE, canRetry = false, say = null)

    /** 후보를 받지 않는다(C1 0.17.3). 옛 서버가 choices를 보내도 개수와 상관없이 무시한다. */
    private fun pickByUser(reason: String?, say: String?): GuideAction = when {
        reason == null -> mismatch("PICK_BY_USER에는 reason이 필요")
        else -> GuideAction.PickByUser(reason, canRetry = reason == AI_RETRY_EXHAUSTED, say)
    }

    private fun waitAction(reason: String?, retryAfterMs: Long?, say: String?): GuideAction = when {
        reason == null || retryAfterMs == null -> mismatch("WAIT에는 reason과 retryAfterMs가 필요")
        retryAfterMs < 0 -> mismatch("retryAfterMs는 0 이상")
        else -> GuideAction.Wait(retryAfterMs, reason, say)
    }

    private fun stop(
        reason: String?, say: String?, blocked: C1Blocked?, sensitiveKind: String? = null,
    ): GuideAction = when {
        reason == null -> mismatch("STOP에는 reason이 필요")
        reason == SCREEN_BLOCKED && blocked == null -> mismatch("SCREEN_BLOCKED에는 blocked가 필요")
        reason != SCREEN_BLOCKED && blocked != null -> mismatch("blocked는 SCREEN_BLOCKED일 때만")
        else -> GuideAction.Stop(reason, say, blocked, sensitiveKind)
    }

    private inline fun <reified T> decode(body: String): T? = try {
        json.decodeFromString<T>(body)
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private fun unreadable(body: String) = InterpretedResponse(
        requestId = null,
        key = null,
        action = GuideAction.Reject(RejectCause.UNREADABLE, "응답을 읽지 못함(길이 ${body.length})"),
    )

    private fun unknown(field: String, value: String) =
        GuideAction.Reject(RejectCause.UNKNOWN_VALUE, "모르는 $field: $value")

    private fun mismatch(detail: String) = GuideAction.Reject(RejectCause.CONTRACT_MISMATCH, detail)

    private const val SURE = 0.9

    private const val GUIDE = "GUIDE"
    private const val CONFIRM = "CONFIRM"
    private const val ASK = "ASK"
    private const val OPEN_APP = "OPEN_APP"
    private const val PICK_BY_USER = "PICK_BY_USER"
    private const val WAIT = "WAIT"
    private const val STOP = "STOP"
    private const val DONE = "DONE"
    private const val NEED_IMAGE = "NEED_IMAGE"

    private const val AI_RETRY_EXHAUSTED = "AI_RETRY_EXHAUSTED"
    private const val AI_UNSURE = "AI_UNSURE"
    private const val NO_AI_CONSENT = "NO_AI_CONSENT"
    private const val SCREEN_BLOCKED = "SCREEN_BLOCKED"
    private const val USER_CANCELLED = "USER_CANCELLED"
}
