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

internal class HttpFailure(val error: GuideHttpError) : IOException()

internal fun Response.guideBody(): String {
    if (!isSuccessful) {
        val body = if (code == 503) try {
            peekBody(65537).bytes().takeIf { it.size <= 65536 }?.decodeToString()
        } catch (_: IOException) {
            null // 본문이 잘려도 HTTP 상태와 재시도 헤더는 전달한다.
        } else null
        throw HttpFailure(GuideResponseInterpreter.httpError(code, body, header("Retry-After")))
    }
    val bytes = peekBody(65537).bytes()
    require(bytes.size <= 65536)
    return bytes.decodeToString(throwOnInvalidSequence = true)
}

internal fun httpSender(dispatch: (() -> Unit) -> Unit) = GuideSender { request, receive ->
    val call = GuideTransport.client.newCall(request)
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = dispatch { receive(Result.failure(e)) }
        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.use { it.guideBody() } }
            dispatch { receive(result) }
        }
    })
    Cancelable { call.cancel() }
}

/** One explicit guide, owned on the main thread. Only a pending next can retain a frame. */
internal class GuideSession(
    private val connection: GuideTransport.Connection,
    private val sender: GuideSender,
    private val timer: RetryTimer,
    private val result: (GuideAction, RailFrame?) -> Unit,
    private val failed: (GuideHttpError?) -> Unit,
    private val ended: (Boolean) -> Unit,
    private val retryAvailable: (Boolean) -> Unit,
) {
    private data class Booking(
        val target: Int, val question: C1Confirm? = null, val approved: Boolean = false,
    )
    private data class Pending(
        val kind: RetryKind, val key: String, val fields: JsonObject, val frame: RailFrame?,
        val booking: Booking? = null,
    )
    private var question: Pending? = null
    private var expiry: Cancelable? = null
    private var session: String? = null
    private var pending: Pending? = null
    private var call: Cancelable? = null
    private var busyRetry: (() -> Unit)? = null
    private var closed = false
    private val gate = GuideCloseGate()
    private val retry = WaitRetry(timer, { request ->
        pending?.let { send(it.copy(), request.requestId, waiting = true) }
    }, object : RetryListener {
        override fun onWaiting(say: String?) = Unit
        override fun onResult(action: GuideAction) = finish(action)
        override fun onProblem(detail: String) = fail(null)
        override fun onAskAgainOnNewScreen() = Unit
        override fun onStopped() = Unit
    })

    fun guideIntent(text: String, type: GuideInput, installed: Set<String>): Boolean {
        if (closed || pending != null || text.isBlank() || text.length > 500) return false
        discardBooking()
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

    fun guideNext(frame: RailFrame, env: RailEnvironment): Boolean =
        question == null && next(frame, env, null)

    // The caller must resolve the booking button before asking. Never infer it from home labels.
    fun requestBooking(frame: RailFrame, env: RailEnvironment, target: Int): Boolean =
        question == null && frame.buttons.keys.any { it.idx == target } &&
            next(frame, env, Booking(target))

    // Re-read through the tracker. An unchanged screen retains its original frame identity.
    fun answerBooking(confirm: C1Confirm, approved: Boolean, env: RailEnvironment, read: () -> RailFrame?): Boolean {
        val prompt = question ?: return false
        val booking = prompt.booking ?: return false
        if (booking.question !== confirm) return false
        val frame = read()
        if (question !== prompt) return false
        question = null
        if (frame != null && frame === prompt.frame && next(frame, env, booking.copy(approved = approved))) {
            return true
        }
        discardBooking()
        return false
    }

    // Editing the journey is local. Never encode EDIT as a server answer.
    fun discardBooking() {
        question = null
        expiry?.cancel()
        expiry = null
        if (pending?.booking != null) cancelNext()
    }

    private fun next(frame: RailFrame, env: RailEnvironment, booking: Booking?): Boolean {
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
            booking?.question?.let {
                putJsonObject("confirmation") {
                    put("confirmId", it.confirmId)
                    put("answer", if (booking.approved) "YES" else "NO")
                }
            }
        }
        send(Pending(RetryKind.NEXT, id(), fields, frame, booking))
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
            val raw = response.getOrElse {
                val error = (it as? HttpFailure)?.error
                if (error?.serverBusy == true && item.booking == null) {
                    return@receive offerRetry(item, requestId, waiting, error)
                }
                return@receive fail(error)
            }
            val reply = if (next) GuideResponseInterpreter.next(raw) else GuideResponseInterpreter.intent(raw)
            if (reply.requestId != requestId || reply.key != item.key || reply.action is GuideAction.Reject)
                return@receive fail(null)
            // The resolver also knows child ids, but this request advertised parents only.
            val action = reply.action
            val booking = item.booking
            val target = when (action) {
                is GuideAction.ConfirmBeforeTap -> {
                    if (booking == null || booking.question != null || action.confirm.kind != "BOOK" ||
                        action.confirm.confirmId.isBlank() || action.confirm.say.isBlank() ||
                        (action.confirm.expiresInMs ?: 1) <= 0) return@receive fail(null)
                    action.target
                }
                is GuideAction.Highlight -> {
                    if (booking != null) {
                        if (!booking.approved || action.tapPolicy != TapPolicy.CONFIRM_THEN_GUIDE ||
                            action.confirmedId != booking.question?.confirmId) return@receive fail(null)
                    } else if (action.tapPolicy == TapPolicy.CONFIRM_THEN_GUIDE || action.confirmedId != null) {
                        return@receive fail(null)
                    }
                    action.target
                }
                else -> {
                    // Never replay an answer on WAIT or expose alternate targets through a choice.
                    if (booking != null && action !is GuideAction.Stop && action !is GuideAction.Done &&
                        !(action is GuideAction.Wait && booking.question == null)) return@receive fail(null)
                    null
                }
            }
            if (target != null) {
                if (booking != null && booking.target != target.idx) return@receive fail(null)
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
                reply.action is GuideAction.Wait -> {
                    pending = item.copy()
                    retry.begin(item.kind, requireNotNull(session), item.key, reply.action)
                }
                else -> finish(reply.action)
            }
        }
    }

    // 503은 기존 요청을 사용자가 다시 보낸다. WAIT처럼 새 번호를 발급하지 않는다.
    private fun offerRetry(item: Pending, requestId: String, waiting: Boolean, error: GuideHttpError) {
        // 같은 번호로 재전송해도 이전 호출의 콜백은 참조 비교로 걸러낸다.
        val paused = item.copy()
        pending = paused
        val seconds = error.retryAfterSeconds ?: 10L
        if (seconds <= Long.MAX_VALUE / 1000) {
            call = timer.schedule(seconds * 1000) {
                if (pending !== paused || closed) return@schedule
                call = null
                busyRetry = { send(paused.copy(), requestId, waiting) }
                retryAvailable(true)
            }
        }
        failed(error)
    }

    fun retryBusy(): Boolean {
        val resend = busyRetry ?: return false
        clearBusyRetry()
        resend()
        return true
    }

    private fun clearBusyRetry() {
        if (busyRetry == null) return
        busyRetry = null
        retryAvailable(false)
    }

    private fun finish(action: GuideAction) {
        val item = pending ?: return
        val frame = item.frame
        pending = null
        if (action is GuideAction.ConfirmBeforeTap) {
            val booking = requireNotNull(item.booking)
            question = item.copy(booking = booking.copy(question = action.confirm))
            action.confirm.expiresInMs?.let { ms ->
                expiry = timer.schedule(ms) {
                    if (question?.booking?.question === action.confirm ||
                        pending?.booking?.question === action.confirm) {
                        discardBooking()
                        failed(null)
                    }
                }
            }
        } else if (item.booking != null) discardBooking()
        if (GuideResponseInterpreter.consentRevoked(action)) {
            // 서버가 이미 종료했다. UI의 닫기 콜백보다 먼저 후속 송신을 막는다.
            closed = true
            session = null
            retry.cancel()
            result(action, null)
            return
        }
        result(action, frame)
    }

    private fun fail(error: GuideHttpError?) {
        pending = null
        discardBooking()
        retry.cancel()
        failed(error)
    }

    fun screenChanged() {
        discardBooking()
        cancelNext()
    }

    private fun cancelNext() {
        if (pending?.kind != RetryKind.NEXT) return
        pending = null
        clearBusyRetry()
        retry.onScreenChanged()
        call?.cancel()
        call = null
    }

    fun guideEnd(completed: Boolean = false) {
        if (closed) return
        closed = true
        discardBooking()
        pending = null
        clearBusyRetry()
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
