package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.UUID
import kr.co.lgcns.dotori.data.remote.GuideTransport
import kotlin.coroutines.resumeWithException

private fun id() = UUID.randomUUID().toString()
internal const val RAIL = kr.co.lgcns.dotori.perception.privacy.PrivacyGuard.RAIL
// shortcut: 12월 서버 등록 앱 2개를 고정한다. GET /v1/maps를 받게 되면 그 목록으로 바꾼다.
internal const val BAEMIN = "com.sampleapp"
internal val GUIDE_APPS = listOf(RAIL, BAEMIN)
// 조회가 실패하면 "깔린 앱 없음"([])과 구분되게 null을 준다.
internal fun installedGuideApps(canOpen: (String) -> Boolean): List<String>? =
    try { GUIDE_APPS.filter(canOpen) } catch (_: RuntimeException) { null }
internal val sample by lazy {
    val file = checkNotNull(GuideApi::class.java.getResourceAsStream("/korail-p0.json"))
    file.bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
}
internal val elements get() = sample.getAsJsonObject("screen").getAsJsonArray("elements").map { it.asJsonObject }
internal fun JsonObject.str(name: String) = get(name)?.takeUnless { it.isJsonNull }?.asString
private fun JsonObject.optionalObject(name: String) = get(name)?.takeUnless { it.isJsonNull }?.asJsonObject
private const val CLARIFY_LIMIT = "CLARIFY_LIMIT"

// Gson also converts single-element arrays to strings. C1 requires a numeric
// index and an optional string, both in diagnostics and at the drawing boundary.
internal fun JsonObject.targetIndex(): Int {
    val index = get("idx")
    require(index != null && index.isJsonPrimitive && index.asJsonPrimitive.isNumber)
    val text = get("text")
    require(text == null || text.isJsonNull || (text.isJsonPrimitive && text.asJsonPrimitive.isString))
    return requireNotNull(index.asString.toIntOrNull())
}

internal fun bearer(raw: String) = kr.co.lgcns.dotori.data.remote.bearer(raw)

internal class GuideFailure(val detail: String) : IOException(detail)

internal class GuideApi(base: String, raw: String, private val calls: Call.Factory = GuideTransport.client) {
    private val token = requireNotNull(bearer(raw))

    private val connection by lazy { requireNotNull(GuideTransport.Connection.create(base, token)) }

    fun request(route: String, body: JsonObject): Request =
        connection.request(route, body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))

    suspend fun post(route: String, body: JsonObject): JsonObject = suspendCancellableCoroutine { cont ->
        val call = calls.newCall(request(route, body))
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cont.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        if (!it.isSuccessful) throw GuideFailure(when (it.code) {
                            401 -> "HTTP 401 · JWT가 잘못됐거나 만료됐습니다. 초기화 후 새 토큰을 입력하세요."
                            404 -> "HTTP 404 · 주소 또는 세션을 확인하세요."
                            else -> "HTTP ${it.code} · ${statusLabel(it.code)}"
                        })
                        val data = it.peekBody(65537).string()
                        require(data.length <= 65536 && !data.contains(token))
                        JsonParser.parseString(data).asJsonObject
                    }
                }
                cont.resumeWith(result)
            }
        })
    }
}

internal data class Reply(
    val session: String = "",
    val status: String = "",
    val message: String = "",
    val options: List<String> = emptyList(),
    val highlight: Int? = null,
    val reason: String? = null,
    val packageName: String? = null
) {
    val clarificationEnded get() = status == "STOP" && reason == CLARIFY_LIMIT

    // A null choice means free text or speech. Only the server counts questions.
    fun acceptsInput(choice: String? = null): Boolean {
        if (status != "ASK") return session.isEmpty() && choice == null && !clarificationEnded
        if (choice != null) return choice in options
        return reason != CLARIFY_LIMIT && "YES" !in options
    }
}

internal class GuideFlow(private val post: suspend (String, JsonObject) -> JsonObject) {
    fun intent(session: String, text: String, button: Boolean = false, voice: Boolean = false,
               installed: List<String>? = null) = JsonObject().apply {
        require(text.isNotBlank() && text.length <= 500)
        addProperty("sessionId", session.ifEmpty { null })
        addProperty("utteranceId", id())
        add("input", JsonObject().apply {
            addProperty("type", when { button -> "BUTTON"; voice -> "VOICE"; else -> "TEXT" })
            addProperty(if (button) "value" else "text", text)
        })
        // 서버는 요청마다 이 목록으로 앱 보기를 거른다. 확인하지 못했으면(null) 칸을 뺀다(C1 정보 없음).
        installed?.let { apps -> add("installedApps", com.google.gson.JsonArray().apply { apps.forEach { add(it) } }) }
    }

    fun next(session: String, frame: JsonObject = sample) = frame.deepCopy().apply {
        addProperty("sessionId", session)
        addProperty("snapshotId", id())
        addProperty("stuck", "NONE")
    }

    // C1 requires a nonempty lookup ID even when the server creates a session from goal.
    fun startRailGoal(frame: JsonObject) = next(id(), frame).apply {
        add("goal", fixedRailGoal())
    }

    fun end(reply: Reply) = JsonObject().apply {
        addProperty("sessionId", reply.session)
        addProperty("endType", when {
            reply.reason == "OUT_OF_SCOPE" -> "OUT_OF_SCOPE"
            reply.status == "DONE" && reply.reason != "USER_CANCELLED" -> "COMPLETED"
            else -> "USER_STOP"
        })
    }

    // C1 0.11.0: poll the same AI job, with a fresh request ID on every WAIT.
    suspend fun run(
        route: String,
        initial: JsonObject,
        audit: RailAudit? = null,
        diagnostics: ProbeDiagnostics? = null,
        progress: (Reply) -> Unit,
    ): Reply {
        val body = initial.deepCopy()
        var polls = 0
        var waited = 0L
        var previousRequest: String? = null
        var expectedSession: String? = null
        val key = if (route == "next") "snapshotId" else "utteranceId"
        val originalKey = body.str(key)
        while (true) {
            body.addProperty("requestId", id())
            currentCoroutineContext().ensureActive()
            val outgoing = body.deepCopy()
            currentCoroutineContext().ensureActive()
            if (route == "next") {
                if (audit != null) audit.evidence.check(outgoing, audit) else verifyNext(outgoing, null)
            }
            if (polls > 0) {
                val matches = outgoing.str("requestId") != previousRequest &&
                    outgoing.str("sessionId") == expectedSession &&
                    !originalKey.isNullOrBlank() && outgoing.str(key) == originalKey
                diagnostics?.retry(matches)
                if (!matches) throw GuideFailure("재조회 번호 불일치 · 전송 중단")
            }
            previousRequest = outgoing.str("requestId")
            currentCoroutineContext().ensureActive()
            if (route == "end") diagnostics?.sentEnd()
            if (route == "intent" && polls == 0) {
                diagnostics?.recordApps(outgoing.getAsJsonArray("installedApps")?.map { it.asString })
            }
            val r = post(route, outgoing)
            // 취소한 뒤 도착한 답은 화면에 알리거나 다시 묻는 데 쓰지 않는다.
            currentCoroutineContext().ensureActive()
            val status = requireNotNull(r.str("status"))
            val sid = requireNotNull(r.str("sessionId") ?: body.str("sessionId"))
            if (route == "next" && body.has("goal")) {
                require(sid.isNotBlank() && sid.length <= 64 && r.str("sessionId") == sid && sid != body.str("sessionId"))
                body.remove("goal")
            } else {
                require(sid.isNotBlank() && (body.str("sessionId") ?: sid) == sid)
            }
            if (route == "end") {
                require(status == "DONE" && r.str("sessionId") == sid)
                return Reply(status = "DONE", message = r.str("say") ?: "세션 종료 완료")
            }
            if (route == "next") audit?.evidence?.compare(outgoing, r)
            require(body.str("requestId") == r.str("requestId"))
            if (route == "intent") {
                require(r.str("sessionId") == sid && body.str("utteranceId") == r.str("utteranceId"))
            } else require(body.str("snapshotId") == r.str("snapshotId"))
            if (status != "WAIT") return decode(sid, status, r, initial)
            val ms = (r.str("retryAfterMs")?.toLongOrNull() ?: 3000L).coerceAtLeast(250L)
            if (++polls > 6 || ms > 30000L - waited) throw GuideFailure("대기 한도에 도달했습니다. 세션을 종료하세요.")
            waited += ms
            expectedSession = sid
            progress(Reply(sid, "WAIT", "${ms}ms 후 재조회 · $polls/6", reason = r.str("reason")))
            delay(ms)
            body.addProperty("sessionId", sid)
            body.addProperty("stuck", "WAITING")
            if (route == "intent") body.remove("input")
        }
    }

    private fun decode(sid: String, status: String, r: JsonObject, request: JsonObject): Reply {
        require(status in setOf("ASK","OPEN_APP","GUIDE","PICK_BY_USER","STOP","DONE"))
        val ask = r.getAsJsonObject("ask")
        val reason = r.str("reason")
        val choices = if (status == "ASK") {
            ask?.getAsJsonArray("options")?.map { it.asString }?.filter { it.isNotBlank() }?.distinct().orEmpty()
        } else emptyList()
        if (reason == CLARIFY_LIMIT) {
            require(status == "STOP" || (status == "ASK" && ask?.str("type") == "QUESTION" && choices.isNotEmpty()))
        }
        val target = r.optionalObject("target")
        val scroll = r.optionalObject("scroll")
        val idx = if (status == "GUIDE" && target != null) {
            val n = target.targetIndex()
            val sent = request.getAsJsonObject("screen").getAsJsonArray("elements")
            val element = requireNotNull(sent.singleOrNull { it.asJsonObject["idx"].asInt == n }).asJsonObject
            require(element["clickable"].asBoolean && element["enabled"]?.asBoolean != false)
            require(target.str("text").isNullOrBlank() || target.str("text") == element.str("text"))
            n
        } else null
        val notices = r.getAsJsonArray("notices")?.mapNotNull { it.asJsonObject.str("text") }.orEmpty()
        val msg = notices + listOfNotNull(ask?.str("text") ?: r.str("say"), scroll?.str("dir"))
        return Reply(sid, status, msg.joinToString("\n"), choices, idx, reason,
            r.getAsJsonObject("app")?.str("package"))
    }
}
