package kr.co.lgcns.dotori.data.remote

import java.io.IOException
import java.util.UUID
import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.session.GuideCloseGate
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.privacy.*
import kr.co.lgcns.dotori.perception.bounds.PixelBox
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
    private data class Pending(
        val kind: RetryKind, val key: String, val fields: JsonObject, val frame: RailFrame?,
        val booking: BookingFlow? = null,
        val onAmbiguous: ((GuideAction) -> Unit)? = null,
    )
    private var flow: BookingFlow? = null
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
        detachBooking()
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
        if (flow != null || !canSend(env) || !frame.valid(env.screenW, env.screenH)) return false
        val screen = PayloadValidator.screen(frame, PayloadValidator.Contract.BUTTONS_ONLY)
        val fields = nextFields(env, screen, null) ?: return false
        send(Pending(RetryKind.NEXT, id(), fields, frame))
        return true
    }

    /** Hand off the active session to the continuous guide. Only this flow owns 313 requests. */
    fun bindBooking(
        guide: ContinuousGuide, read: () -> BookingScreen?, emit: (ConfirmCommand) -> Unit,
    ): BookingFlow? {
        if (closed || session == null || pending != null || flow != null || !guide.isGuiding) return null
        return BookingFlow(guide, timer, read, emit, ::sendBooking, ::cancelNext, ::id).also { flow = it }
    }

    private fun detachBooking() {
        val old = flow
        flow = null
        old?.stop()
    }

    private fun canSend(env: RailEnvironment) = !closed && session != null && pending == null &&
        env.versionName.isNotBlank() && env.versionCode > 0

    // Mixed payment/notice match. Rebuild the screen from one known control, never raw labels.
    fun askAboutClose(
        owner: BookingFlow, env: RailEnvironment, notice: PaymentNotice,
        read: () -> PaymentNotice?, answer: (GuideAction) -> Unit,
    ): Boolean {
        fun current() = read()?.let { it.window == notice.window && it.bounds == notice.bounds } == true
        val box = notice.bounds
        if (owner.waitingForInput || flow !== owner || !canSend(env) || !box.valid ||
            !PixelBox(0, 0, env.screenW, env.screenH).contains(box)) return false
        val screen = buildJsonObject {
            putJsonArray("elements") {
                addJsonObject {
                    put("idx", 0)
                    put("role", "BUTTON")
                    put("text", "닫기")
                    put("src", "A11Y")
                    put("clickable", true)
                    putJsonArray("bounds") { box.pixels().forEach { add(it) } }
                }
            }
        }
        val request = ConfirmRequest(id(), id())
        val fields = nextFields(env, screen, request) ?: return false
        owner.invalidate()
        if (!current() || flow !== owner || owner.waitingForInput || !canSend(env)) return false
        send(Pending(RetryKind.NEXT, request.snapshotId, fields, null, owner) { action ->
            if (flow === owner && !owner.waitingForInput && current()) answer(action)
        }, request.requestId)
        return true
    }

    private fun sendBooking(owner: BookingFlow, request: ConfirmRequest, screen: BookingScreen): Boolean {
        if (owner !== flow || !canSend(screen.env)) return false
        val fields = nextFields(screen.env, screen.payload() ?: return false, request) ?: return false
        val item = Pending(RetryKind.NEXT, request.snapshotId, fields, null, owner)
        send(item, request.requestId)
        return true
    }

    private fun nextFields(env: RailEnvironment, screen: JsonObject, request: ConfirmRequest?): JsonObject? {
        val device = DeviceInfo.of(env.fontScale, env.screenW, env.screenH) ?: return null
        return buildJsonObject {
            putJsonObject("app") {
                put("package", PrivacyGuard.RAIL)
                put("versionName", env.versionName)
                put("versionCode", env.versionCode)
            }
            put("device", device.toJson())
            put("screen", screen)
            if (request != null) {
                put("stuck", request.stuck)
                if (request.answer != null) {
                    require(request.stuck == "NONE" && request.answer in setOf("YES", "NO"))
                    putJsonObject("confirmation") {
                        put("confirmId", requireNotNull(request.confirmId))
                        put("answer", request.answer)
                    }
                }
            }
        }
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
            if (item.booking == null && (waiting || next)) put("stuck", if (waiting) "WAITING" else "NONE")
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
            val action = reply.action
            if (item.booking == null) {
                if (action is GuideAction.ConfirmBeforeTap) return@receive fail(null)
                if (action is GuideAction.Highlight) {
                    if (action.tapPolicy == TapPolicy.CONFIRM_THEN_GUIDE || action.confirmedId != null)
                        return@receive fail(null)
                    val target = action.target
                    val control = item.frame?.buttons?.keys?.singleOrNull { it.idx == target.idx }
                    if (control == null || !target.text.isNullOrBlank() && target.text != control.label)
                        return@receive fail(null)
                }
            }
            val returned = Json.parseToJsonElement(raw).jsonObject["sessionId"]?.jsonPrimitive?.contentOrNull
            if ((!next && returned.isNullOrBlank()) || (returned != null &&
                    (returned.length !in 1..64 || session != null && session != returned))) return@receive fail(null)
            if (session == null) session = returned
            if (item.booking != null) {
                pending = null
                if (item.onAmbiguous != null && !GuideResponseInterpreter.consentRevoked(action)) {
                    when (action) {
                        is GuideAction.Stop, is GuideAction.Ask, is GuideAction.PickByUser -> item.onAmbiguous.invoke(action)
                        else -> Unit
                    }
                } else if (GuideResponseInterpreter.consentRevoked(action) || action is GuideAction.Done) {
                    closed = true
                    session = null
                    detachBooking()
                    result(action, null)
                } else if (!item.booking.receive(reply)) {
                    fail(null)
                }
                return@receive
            }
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
        flow?.invalidate()
        retry.cancel()
        failed(error)
    }

    fun screenChanged() {
        flow?.invalidate()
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
        detachBooking()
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
