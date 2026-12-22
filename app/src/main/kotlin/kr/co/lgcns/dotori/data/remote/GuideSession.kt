package kr.co.lgcns.dotori.data.remote

import java.io.IOException
import java.util.UUID
import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.session.GuideCloseGate
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.privacy.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

internal enum class GuideInput { TEXT, VOICE, BUTTON }
internal val supportedPackages = setOf(PrivacyGuard.RAIL, "com.sampleapp")

internal data class RailEnvironment(
    val versionName: String, val versionCode: Long,
    val fontScale: Float, val screenW: Int, val screenH: Int,
)

internal fun interface GuideSender {
    fun send(request: Request, receive: (Result<String>) -> Unit): Cancelable
}

internal class HttpFailure(val status: Int) : IOException()

internal fun httpSender(dispatch: (() -> Unit) -> Unit) = GuideSender { request, receive ->
    val call = GuideTransport.client.newCall(request)
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = dispatch { receive(Result.failure(e)) }
        override fun onResponse(call: Call, response: Response) {
            val result = runCatching {
                response.use {
                    if (!it.isSuccessful) throw HttpFailure(it.code)
                    val bytes = it.peekBody(65537).bytes()
                    require(bytes.size <= 65536)
                    bytes.decodeToString(throwOnInvalidSequence = true)
                }
            }
            dispatch { receive(result) }
        }
    })
    Cancelable { call.cancel() }
}

/** One explicit guide, owned on the main thread. Only a pending next can retain a frame. */
internal class GuideSession(
    private val connection: GuideTransport.Connection,
    private val sender: GuideSender,
    timer: RetryTimer,
    private val result: (GuideAction, RailFrame?) -> Unit,
    private val failed: (Int?) -> Unit,
    private val ended: (Boolean) -> Unit,
) {
    private class Pending(val kind: RetryKind, val key: String, val fields: JsonObject, val frame: RailFrame?)
    private var session: String? = null
    private var pending: Pending? = null
    private var call: Cancelable? = null
    private var closed = false
    private val gate = GuideCloseGate()
    private val retry = WaitRetry(timer, { request ->
        pending?.let { send(it, request.requestId, waiting = true) }
    }, object : RetryListener {
        override fun onWaiting(say: String?) = Unit
        override fun onResult(action: GuideAction) = finish(action)
        override fun onProblem(detail: String) = fail(null)
        override fun onAskAgainOnNewScreen() = Unit
        override fun onStopped() = Unit
    })

    fun guideIntent(text: String, type: GuideInput, installed: Set<String>): Boolean {
        if (closed || pending != null || text.isBlank() || text.length > 500) return false
        val fields = buildJsonObject {
            putJsonArray("installedApps") { supportedPackages.filter { it in installed }.forEach { add(it) } }
            putJsonObject("input") {
                put("type", type.name)
                put(if (type == GuideInput.BUTTON) "value" else "text", text)
            }
        }
        send(Pending(RetryKind.INTENT, id(), fields, null))
        return true
    }

    fun guideNext(frame: RailFrame, env: RailEnvironment): Boolean {
        if (closed || session == null || pending != null || !frame.valid(env.screenW, env.screenH) ||
            !env.fontScale.isFinite() || env.fontScale <= 0 || env.versionName.isBlank() || env.versionCode <= 0
        ) return false
        val fields = buildJsonObject {
            putJsonObject("app") {
                put("package", PrivacyGuard.RAIL)
                put("versionName", env.versionName)
                put("versionCode", env.versionCode)
            }
            putJsonObject("device") {
                put("fontScale", env.fontScale)
                put("screenW", env.screenW)
                put("screenH", env.screenH)
            }
            put("screen", PayloadValidator.screen(frame, PayloadValidator.Contract.BUTTONS_ONLY))
        }
        send(Pending(RetryKind.NEXT, id(), fields, frame))
        return true
    }

    private fun request(route: String, body: JsonObject): Request {
        val json = body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        return connection.request(route, json).newBuilder()
            .header("X-App-Version", BuildConfig.VERSION_CODE.toString()).build()
    }

    private fun send(item: Pending, requestId: String = id(), waiting: Boolean = false) {
        pending = item
        val next = item.kind == RetryKind.NEXT
        val body = buildJsonObject {
            put("sessionId", session)
            put("requestId", requestId)
            put(if (next) "snapshotId" else "utteranceId", item.key)
            if (waiting || next) put("stuck", if (waiting) "WAITING" else "NONE")
            item.fields.forEach { (k, v) -> if (!waiting || k != "input") put(k, v) }
        }
        call = sender.send(request(if (next) "next" else "intent", body)) receive@{ response ->
            if (pending !== item || closed) return@receive
            call = null
            val raw = response.getOrElse { return@receive fail((it as? HttpFailure)?.status) }
            val reply = if (next) GuideResponseInterpreter.next(raw) else GuideResponseInterpreter.intent(raw)
            if (reply.requestId != requestId || reply.key != item.key || reply.action is GuideAction.Reject)
                return@receive fail(null)
            // The resolver also knows child ids, but this request advertised parents only.
            val target = (reply.action as? GuideAction.Highlight)?.target
            if (target != null) {
                val control = item.frame?.buttons?.keys?.singleOrNull { it.idx == target.idx }
                if (control == null || !target.text.isNullOrBlank() && target.text != control.label)
                    return@receive fail(null)
            }
            val returned = Json.parseToJsonElement(raw).jsonObject["sessionId"]?.jsonPrimitive?.contentOrNull
            if ((!next && returned.isNullOrBlank()) || (returned != null &&
                    (returned.length !in 1..64 || session != null && session != returned))) return@receive fail(null)
            if (session == null) session = returned
            when {
                waiting -> retry.onResponse(reply)
                reply.action is GuideAction.Wait -> retry.begin(item.kind, requireNotNull(session), item.key, reply.action)
                else -> finish(reply.action)
            }
        }
    }

    private fun finish(action: GuideAction) {
        val frame = pending?.frame
        pending = null
        result(action, frame)
    }

    private fun fail(status: Int?) {
        pending = null
        retry.cancel()
        failed(status)
    }

    fun screenChanged() {
        if (pending?.kind != RetryKind.NEXT) return
        pending = null
        retry.onScreenChanged()
        call?.cancel()
        call = null
    }

    fun guideEnd(completed: Boolean = false) {
        if (closed) return
        closed = true
        pending = null
        retry.cancel()
        call?.cancel()
        call = null
        val key = session ?: return
        if (!gate.claim(GuideCloseGate.Event.CLOSE, key)) return
        sender.send(request("end", buildJsonObject {
            put("sessionId", key)
            put("requestId", id())
            put("endType", if (completed) "COMPLETED" else "USER_STOP")
        })) { response ->
            val reply = response.getOrNull()?.let { GuideResponseInterpreter.end(it) }
            ended(reply?.key == key && reply.action is GuideAction.Done)
        }
    }

    private fun id() = UUID.randomUUID().toString()
}
