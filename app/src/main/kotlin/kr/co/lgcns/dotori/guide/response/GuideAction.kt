package kr.co.lgcns.dotori.guide.response

import kotlinx.serialization.json.JsonObject

/**
 * 서버 응답 하나를 앱이 할 일 하나로 바꾼 결과.
 * 강조 · 음성 · 재조회를 실제로 실행하는 것은 이 값을 받는 쪽(M01 안내 엔진)이다.
 */
sealed interface GuideAction {

    /** 누를 칸을 강조하고 [say]를 읽는다. 누르는 것은 어르신이다. */
    data class Highlight(
        val target: C1Target,
        val tapPolicy: TapPolicy,
        val say: String?,
        val sub: String?,
        val confirmedId: String?,
    ) : GuideAction

    /** 화면을 넘겨 더 본다. [auto]가 false면 「밀어 주세요」만 안내한다. */
    data class Scroll(val forward: Boolean, val auto: Boolean, val say: String?) : GuideAction

    /** 강조하지 않고 확인 질문을 먼저 읽는다(next 전용). */
    data class ConfirmBeforeTap(val target: C1Target, val confirm: C1Confirm) : GuideAction

    /** 질문을 보여 주고 대답을 intent로 보낸다. */
    data class Ask(val ask: C1Ask, val say: String?, val reason: String?) : GuideAction {
        /** 서버가 되묻기 한도에 닿았다고 알린 질문이다(C4 clarify_limit). 횟수는 서버가 세고 앱은 이 값만 본다. */
        val limitReached: Boolean get() = reason == CLARIFY_LIMIT && ask.type == "QUESTION"
    }

    /** 앱을 열거나 목표 앱으로 돌아간다. */
    data class OpenApp(
        val packageName: String, val deeplink: String?, val say: String?, val goal: JsonObject? = null,
    ) : GuideAction

    /**
     * 강조 없이 직접 고르게 한다. 서버는 후보를 주지 않는다. 커넥톰의 고르기(열차 · 좌석 개별 강조)와는 다른 것이다.
     * [say]가 null이면 표시 쪽의 기본 말(「직접 골라 주세요」)을 쓴다.
     * [canRetry]면 [다시 해 볼게요] 버튼을 함께 보여 준다(`AI_RETRY_EXHAUSTED`).
     */
    data class PickByUser(
        val reason: String,
        val canRetry: Boolean,
        val say: String?,
    ) : GuideAction

    /** 이 화면 사진을 한 번 붙여 다시 보낸다(next 전용). */
    data class NeedImage(val say: String?) : GuideAction

    /** [retryAfterMs] 뒤 같은 것을 `stuck: WAITING`으로 다시 묻는다. */
    data class Wait(val retryAfterMs: Long, val reason: String, val say: String?) : GuideAction

    /** 강조를 멈춘다. [blocked]는 `SCREEN_BLOCKED`일 때 읽어 줄 이유다. */
    data class Stop(
        val reason: String, val say: String?, val blocked: C1Blocked?, val sensitiveKind: String? = null,
    ) : GuideAction {
        /** 되묻기 한도에 닿았고 고를 후보도 없다. 서버는 이 답을 보내며 세션을 이미 끝냈다. */
        val limitReached: Boolean get() = reason == CLARIFY_LIMIT
    }

    /** intent GUIDE. 목표를 먼저 반영한 뒤 알림과 say 중 한 쪽만 읽고 현재 화면을 다시 확인한다. */
    data class Notify(
        val notices: List<C1Notice>,
        val goal: JsonObject? = null,
        val say: String? = null,
    ) : GuideAction {
        val messages: List<String> get() = if (notices.isNotEmpty()) notices.map { it.text } else listOfNotNull(say)
    }

    /** 안내를 끝낸다. */
    data class Done(val say: String?, val userCancelled: Boolean) : GuideAction

    /**
     * 아무것도 실행하지 않는다. 화면에는 「잠시 문제가 있어요」만 보인다(C1 Status 설명 · C4 compat).
     * 모르는 값이나 계약과 다른 모양을 받았을 때 엉뚱한 칸을 강조하지 않기 위한 결과다.
     */
    data class Reject(val cause: RejectCause, val detail: String) : GuideAction
}

private const val CLARIFY_LIMIT = "CLARIFY_LIMIT"

enum class TapPolicy { GUIDE, CONFIRM_THEN_GUIDE, SELF_INPUT }

enum class RejectCause {
    /** JSON이 깨졌거나 계약상 꼭 있어야 하는 칸이 없다. */
    UNREADABLE,

    /** 계약에 없는 status · tapPolicy · 넘기기 방향이다. */
    UNKNOWN_VALUE,

    /** 값은 알지만 status에 필요한 칸이 빠졌거나 같이 오면 안 되는 칸이 왔다. */
    CONTRACT_MISMATCH,
}

/**
 * 해석 결과와 응답을 맞춰 볼 번호.
 * [key]는 next면 `snapshotId`, intent면 `utteranceId`다. 늦게 온 응답을 버리는 일은 이 번호로 호출한 쪽이 한다.
 */
data class InterpretedResponse(
    val requestId: String?,
    val key: String?,
    val action: GuideAction,
)
