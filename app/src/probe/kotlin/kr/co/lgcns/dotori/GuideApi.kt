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
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

private fun id() = UUID.randomUUID().toString()
internal const val RAIL = "com.korail.talk"
// shortcut: 12월 서버 등록 앱 2개를 고정한다. GET /v1/maps를 받게 되면 그 목록으로 바꾼다.
internal val GUIDE_APPS = listOf(RAIL, "com.sampleapp")
internal val sample by lazy {
    val file = checkNotNull(GuideApi::class.java.getResourceAsStream("/korail-p0.json"))
    file.bufferedReader().use { JsonParser.parseReader(it).asJsonObject }
}
internal val elements get() = sample.getAsJsonObject("screen").getAsJsonArray("elements").map { it.asJsonObject }
internal fun JsonObject.str(name: String) = get(name)?.takeUnless { it.isJsonNull }?.asString

internal fun bearer(raw: String): String? = raw.trim().replace(Regex("(?i)^Bearer +"), "")
    .takeIf { Regex("[A-Za-z0-9_-]+[.][A-Za-z0-9_-]+[.][A-Za-z0-9_-]+").matches(it) }

internal class GuideFailure(val detail: String) : IOException(detail)

internal class GuideApi(private val base: String, raw: String, private val calls: Call.Factory = client) {
    private val token = requireNotNull(bearer(raw))

    private companion object {
        val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(13, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS).readTimeout(11, TimeUnit.SECONDS).build()
    }

    fun request(route: String, body: JsonObject): Request {
        require(route in setOf("intent", "next", "end"))
        val url = requireNotNull(endpoint(base, "/v1/guide/$route"))
        return Request.Builder().url(url).header("Authorization", "Bearer $token")
            .header("Cache-Control", "no-store").header("Accept", "application/json")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
    }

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
)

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
        add("goal", JsonObject().apply {
            addProperty("task", "book_ticket")
            add("slots", JsonObject().apply { addProperty("arrival", "부산") })
        })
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
    suspend fun run(route: String, initial: JsonObject, progress: (Reply) -> Unit): Reply {
        val body = initial.deepCopy()
        var polls = 0
        var waited = 0L
        while (true) {
            body.addProperty("requestId", id())
            val r = post(route, body.deepCopy())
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
            require(body.str("requestId") == r.str("requestId"))
            if (route == "intent") {
                require(r.str("sessionId") == sid && body.str("utteranceId") == r.str("utteranceId"))
            } else require(body.str("snapshotId") == r.str("snapshotId"))
            if (status != "WAIT") return decode(sid, status, r, initial)
            val ms = (r.str("retryAfterMs")?.toLongOrNull() ?: 3000L).coerceAtLeast(250L)
            if (++polls > 6 || ms > 30000L - waited) throw GuideFailure("대기 한도에 도달했습니다. 세션을 종료하세요.")
            waited += ms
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
        val choices = ask?.getAsJsonArray("options")?.map { it.asString }.orEmpty()
        val target = r.getAsJsonObject("target")
        val idx = if (status == "GUIDE" && target != null) {
            val n = requireNotNull(target.str("idx")?.toIntOrNull())
            val sent = request.getAsJsonObject("screen").getAsJsonArray("elements")
            val element = requireNotNull(sent.singleOrNull { it.asJsonObject["idx"].asInt == n }).asJsonObject
            require(element["clickable"].asBoolean && element["enabled"]?.asBoolean != false)
            require(target.str("text").isNullOrBlank() || target.str("text") == element.str("text"))
            n
        } else null
        val notices = r.getAsJsonArray("notices")?.mapNotNull { it.asJsonObject.str("text") }.orEmpty()
        val msg = notices + listOfNotNull(ask?.str("text") ?: r.str("say"), r.getAsJsonObject("scroll")?.str("dir"))
        return Reply(sid, status, msg.joinToString("\n"), choices, idx, r.str("reason"),
            r.getAsJsonObject("app")?.str("package"))
    }
}
