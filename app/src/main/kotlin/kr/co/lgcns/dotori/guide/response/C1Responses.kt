package kr.co.lgcns.dotori.guide.response

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/*
 * 계약 C1 0.11.0의 안내 응답(next · intent · end) 중 앱이 읽는 칸.
 * 실제 서버는 값이 없는 칸(target, confidence 등)을 빼고 보낼 수 있어 계약상 필수가 아닌 칸은 모두 기본값을 둔다.
 * status · reason · tapPolicy는 문자열로 받는다. 모르는 값이 와도 읽기는 성공시키고 판단은 GuideResponseInterpreter가 한다.
 */

@Serializable
data class C1Target(val idx: Int, val text: String? = null)

@Serializable
data class C1Scroll(val dir: String, val mode: String = "AUTO")

@Serializable
data class C1Ask(val type: String, val text: String, val options: List<String> = emptyList())

@Serializable
data class C1App(
    @SerialName("package") val packageName: String,
    val deeplink: String? = null,
)

@Serializable
data class C1Confirm(
    val confirmId: String,
    val say: String,
    val kind: String,
    val amount: String? = null,
    val recipient: String? = null,
    val expiresInMs: Long? = null,
)

@Serializable
data class C1Blocked(val reason: String, val message: String)

@Serializable
data class C1Notice(val reason: String, val text: String)

/** `POST /v1/guide/next` 응답 */
@Serializable
data class C1NextResponse(
    val requestId: String,
    val snapshotId: String,
    val status: String,
    val sessionId: String? = null,
    val target: C1Target? = null,
    val scroll: C1Scroll? = null,
    val say: String? = null,
    val sub: String? = null,
    val tapPolicy: String = "GUIDE",
    val confirmedId: String? = null,
    val confirm: C1Confirm? = null,
    val app: C1App? = null,
    val ask: C1Ask? = null,
    val reason: String? = null,
    val blocked: C1Blocked? = null,
    /** `SENSITIVE_SCREEN`일 때만: PAYMENT · TRANSFER · AUTH · LOGIN · SIGNUP. 앱은 문구만 가른다. */
    val sensitiveKind: String? = null,
    val retryAfterMs: Long? = null,
    val source: String? = null,
    val confidence: Double? = null,
    val expectNext: String? = null,
)

/** `POST /v1/guide/intent` 응답 */
@Serializable
data class C1IntentResponse(
    val sessionId: String,
    val requestId: String,
    val utteranceId: String,
    val status: String,
    val notices: List<C1Notice> = emptyList(),
    val retryAfterMs: Long? = null,
    val ask: C1Ask? = null,
    val app: C1App? = null,
    val goal: JsonObject? = null,
    val say: String? = null,
    val reason: String? = null,
)

/** `POST /v1/guide/end` 응답 */
@Serializable
data class C1EndResponse(
    val sessionId: String,
    val status: String,
    val say: String? = null,
    val alreadyEnded: Boolean = false,
)
