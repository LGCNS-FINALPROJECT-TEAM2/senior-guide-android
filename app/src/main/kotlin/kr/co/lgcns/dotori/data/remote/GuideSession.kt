package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.perception.scroll.toScrollResult
import kr.co.lgcns.dotori.guide.input.AnswerPrompt
import kr.co.lgcns.dotori.guide.engine.ServerScroll
import kr.co.lgcns.dotori.perception.scroll.ScrollOutcome
import java.io.IOException
import java.util.UUID
import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.data.route.AppSupport
import kr.co.lgcns.dotori.guide.engine.ConfirmCommand
import kr.co.lgcns.dotori.guide.engine.ConfirmRequest
import kr.co.lgcns.dotori.guide.engine.ContinuousGuide
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.session.GuideCloseGate
import kr.co.lgcns.dotori.guide.state.GoalConversation
import kr.co.lgcns.dotori.guide.state.GoalStep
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

    fun sendObserved(request: Request, onResponse: (String?) -> Unit, receive: (Result<String>) -> Unit): Cancelable =
        send(request) { result ->
            if (result.isSuccess) onResponse(null)
            receive(result)
        }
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

/** [observe]는 응답마다 경로, HTTP 상태(응답이 없으면 null), 추적번호만 받는다. 본문과 인증값은 넘기지 않는다. */
internal fun httpSender(
    observe: (path: String, status: Int?, trace: String?) -> Unit = { _, _, _ -> },
    dispatch: (() -> Unit) -> Unit,
): GuideSender = object : GuideSender {
    override fun send(request: Request, receive: (Result<String>) -> Unit) = sendObserved(request, {}, receive)

    override fun sendObserved(
        request: Request, onResponse: (String?) -> Unit, receive: (Result<String>) -> Unit,
    ): Cancelable {
        val call = GuideTransport.client.newCall(request)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) observe(request.url.encodedPath, null, null)
                dispatch { receive(Result.failure(e)) }
            }
            override fun onResponse(call: Call, response: Response) {
                val traceId = response.header("X-Trace-Id")
                observe(request.url.encodedPath, response.code, traceId)
                val result = runCatching { response.use { it.guideBody() } }
                dispatch {
                    onResponse(traceId)
                    receive(result)
                }
            }
        })
        return Cancelable { call.cancel() }
    }
}

/**
 * 인터넷 단절로 볼 수 있는 실패인지(406, 3.4.2.3). 서버가 답한 HTTP 오류([HttpFailure])와 연결된 채 응답이 늦은
 * 시간 초과([java.io.InterruptedIOException])는 단절이 아니다. 주소를 못 찾거나(DNS) 망에 닿지 못한 경우만 단절로 본다.
 * 서버가 연결을 거부한 경우(ConnectException)는 서버 문제일 수 있어 넣지 않는다.
 */
internal fun isConnectionLoss(error: Throwable): Boolean = when (error) {
    is HttpFailure, is java.io.InterruptedIOException -> false
    is java.net.UnknownHostException, is java.net.NoRouteToHostException -> true
    is java.net.SocketException -> error.message.orEmpty().let { "ENETUNREACH" in it || "Network is unreachable" in it }
    else -> false
}

/** One server instruction. Identity also distinguishes an old callback from a later instruction. */
internal class ScrollTurn(val snapshotId: String, val requestId: String, val window: Int)

/** One explicit guide, owned on the main thread. Only a pending next can retain a frame. */
internal class GuideSession(
    private val connection: GuideTransport.Connection,
    private val sender: GuideSender,
    private val timer: RetryTimer,
    private val result: (GuideAction, RailFrame?) -> Unit,
    private val failed: (GuideHttpError?) -> Unit,
    private val ended: (Boolean) -> Unit,
    private val retryAvailable: (Boolean) -> Unit,
    // Explicit Debug opt-in for servers supporting the scroll result contract.
    private val scrollReportsEnabled: Boolean = false,
    private val onWait: () -> Unit = {},
    private val testClicks: BaeminTestClicks? = null,
    /**
     * 406(3.4.2.3): 지금 요청이 인터넷 단절로 실패했을 때만 부른다. [requesting]이면 요청 중(intent), 아니면 안내 중(next).
     * true를 돌려주면 받는 쪽이 406을 띄운 것으로 보고 기존 오류 경로([failed])로 보내지 않는다.
     * 서버 오류(HttpFailure) · 응답 번호 불일치 · 연결된 채 응답 지연(시간 초과) · 지난 요청의 콜백은 부르지 않는다.
     */
    private val connectionLost: ((requesting: Boolean) -> Boolean)? = null,
) {
    private data class Pending(
        val kind: RetryKind, val key: String, val fields: JsonObject, val frame: RailFrame?,
        val requestId: String, val scrollStuck: String? = null, val booking: BookingFlow? = null,
        val noticeWindow: Int? = null,
        val mapless: MaplessRequest? = null,
        val onAmbiguous: ((GuideAction) -> Unit)? = null,
    )
    private class MaplessRequest(
        val screen: MaplessScreen, val clickScreen: BaeminTestClicks.Screen?, val answer: (MaplessAnswer) -> Unit,
    )

    /** 한 앱에 지원 상태를 한 번 물은 기록. 답이 오면 이 안내 동안 다시 묻지 않는다. */
    private class SupportCheck(val packageName: String) {
        var call: Cancelable? = null
        var decision: AppSupport? = null
        var announced = false
    }
    private var support: SupportCheck? = null
    private val serverScroll = ServerScroll(::id)
    var scrollTurn: ScrollTurn? = null
        private set
    private var flow: BookingFlow? = null
    val bookingSlots: Map<String, String>?
        get() {
            val goal = currentGoal ?: return null
            if ((goal["task"] as? JsonPrimitive)?.contentOrNull != "book_ticket" ||
                (goal["package"] as? JsonPrimitive)?.contentOrNull != PrivacyGuard.RAIL) return null
            val slots = goal["slots"] as? JsonObject
            return listOf("arrival", "departure", "date", "passengers", "seat_class").mapNotNull { key ->
                (slots?.get(key) as? JsonPrimitive)?.contentOrNull?.let { key to it }
            }.toMap()
        }
    private var session: String? = null
    // The server owns the session goal. Do not echo arbitrary response fields into a screen payload.
    var currentGoal: JsonObject? = null
        private set
    private val conversation = GoalConversation()
    private var held = false
    var pendingQuestion: GuideAction.Ask? = null
        private set
    // 한도 질문에 답을 보냈으면 알림이 오거나 응답을 확인하지 못해도 같은 질문에 다시 보내지 않는다.
    private var picked = false

    /** 되묻기 한도에 닿은 질문에서 지금 누를 수 있는 후보. 한도 질문이 아니면 null, 이미 골랐으면 빈 목록이다. */
    val pickOptions: List<String>?
        get() = pendingQuestion?.takeIf { it.limitReached }
            ?.let { if (picked) emptyList() else AnswerPrompt.limitOptions(it.ask.options) }
    private var pending: Pending? = null
    private var call: Cancelable? = null
    // The timer must not capture a request body or frame after navigation.
    private class PausedRetry(val polling: Boolean, var ready: Boolean = false)
    private var pausedRetry: PausedRetry? = null
    val needsFreshHome: Boolean get() = pausedRetry != null && pending == null
    private var closed = false
    private var interrupted = false
    private data class Protection(val blockedWindow: Int?, val deviceDetected: Boolean)
    private var protection: Protection? = null
    val isProtected: Boolean get() = protection != null
    private val gate = GuideCloseGate()
    private val retry = WaitRetry(timer, { request ->
        // Keep the utterance id but invalidate callbacks from every previous poll.
        pending?.let { send(it.copy(requestId = request.requestId), waiting = true) }
    }, object : RetryListener {
        override fun onWaiting(say: String?) = onWait()
        override fun onResult(action: GuideAction) = finish(action)
        override fun onProblem(detail: String) = fail(null)
        override fun onAskAgainOnNewScreen() = Unit
        override fun onStopped() = Unit
    })

    fun guideIntent(text: String, type: GuideInput, installed: Set<String>): Boolean {
        if (closed || interrupted || isProtected || pending != null || pausedRetry != null || text.isBlank() || text.length > 500)
            return false
        val choices = pickOptions
        if (choices != null) {
            if (type != GuideInput.BUTTON || text !in choices) return false
            picked = true
        }
        detachBooking()
        cancelSupportCheck()
        testClicks?.clear()
        val fields = buildJsonObject {
            putJsonArray("installedApps") { supportedPackages.filter { it in installed }.forEach { add(it) } }
            putJsonObject("input") {
                put("type", type.name)
                put(if (type == GuideInput.BUTTON) "value" else "text", text)
            }
        }
        scrollTurn = null
        send(Pending(RetryKind.INTENT, id(), fields, null, requestId = id()))
        return true
    }

    fun guideNext(frame: RailFrame, env: RailEnvironment): Boolean =
        nextScreen(frame, env, snapshotId = id(), requestId = id(), scrollStuck = null)

    // #64 owns the result request ID. Never replace it with a transport-generated ID.
    fun guideAfterScroll(
        turn: ScrollTurn, snapshotId: String, requestId: String, stuck: String,
        frame: RailFrame, env: RailEnvironment,
    ): Boolean {
        if (!scrollReportsEnabled || scrollTurn !== turn) return false
        scrollTurn = null
        if (requestId.isBlank() || requestId.length > 64 || requestId == turn.requestId) return false
        if (frame.window != turn.window || frame.window < 0 || snapshotId.isBlank() || snapshotId.length > 64)
            return false
        when (stuck) {
            "NONE" -> if (snapshotId == turn.snapshotId) return false
            "NO_MOVE" -> if (snapshotId != turn.snapshotId) return false
            else -> return false
        }
        return nextScreen(frame, env, snapshotId, requestId, stuck)
    }

    // Only the instruction that owned this settled read can authorize a report.
    fun finishScroll(turn: ScrollTurn, outcome: ScrollOutcome, frame: RailFrame?, env: RailEnvironment?): Boolean {
        if (scrollTurn !== turn) return false
        if (frame != null && frame.window == turn.window && env != null &&
            serverScroll.order(turn.snapshotId, turn.requestId)) {
            val request = serverScroll.result(turn.snapshotId, outcome.toScrollResult())
            if (request != null) {
                return guideAfterScroll(turn, request.snapshotId, request.requestId, request.stuck, frame, env)
            }
        }
        cancelScroll(turn)
        return false
    }

    fun cancelScroll(turn: ScrollTurn) {
        if (scrollTurn === turn) scrollTurn = null
    }

    private fun nextScreen(
        frame: RailFrame, env: RailEnvironment, snapshotId: String, requestId: String, scrollStuck: String?,
    ): Boolean {
        if (closed || interrupted || isProtected || held || flow != null || pendingQuestion != null || session == null || pending != null || pausedRetry != null ||
            env.versionName.isBlank() || env.versionCode <= 0) return false
        if (currentGoal?.get("package")?.jsonPrimitive?.content?.let { it != PrivacyGuard.RAIL } == true) return false
        // Use the current window measured for this frame, not the maximum display size.
        val device = DeviceInfo.of(env.fontScale, env.screenW, env.screenH) ?: return false
        if (!frame.valid(device.screenW, device.screenH)) return false
        val fields = buildJsonObject {
            putJsonObject("app") {
                put("package", PrivacyGuard.RAIL)
                put("versionName", env.versionName)
                put("versionCode", env.versionCode)
            }
            put("device", device.toJson())
            put("screen", PayloadValidator.screen(frame, PayloadValidator.Contract.BUTTONS_ONLY))
        }
        scrollTurn = null
        send(Pending(RetryKind.NEXT, snapshotId, fields, frame, requestId, scrollStuck))
        return true
    }

    /** 커넥톰이 폰에 없는 앱의 지원 상태를 묻는다. 답을 받지 못해도 [AppSupport.Hold]로 알린다. */
    fun checkSupport(decided: (AppSupport) -> Unit): Boolean {
        val packageName = maplessPackage() ?: return false
        if (!canAskWithoutMap()) return false
        val known = support?.takeIf { it.packageName == packageName }
        known?.decision?.let { decided(it); return true }
        if (known != null) return false
        cancelSupportCheck()
        val request = connection.appSupport(packageName)?.newBuilder()
            ?.header("X-App-Version", BuildConfig.VERSION_CODE.toString())?.build() ?: return false
        val check = SupportCheck(packageName)
        support = check
        val started = sender.send(request) receive@{ response ->
            // 취소했거나 목표 앱이 바뀐 뒤 늦게 온 답은 쓰지 않는다.
            if (support !== check || check.decision != null || closed || maplessPackage() != packageName)
                return@receive
            check.call = null
            val decision = response.getOrNull()?.let { AppSupport.read(packageName, it) } ?: AppSupport.Hold
            if (decision == AppSupport.Hold) support = null else check.decision = decision
            decided(decision)
        }
        if (support === check && check.decision == null) check.call = started
        return true
    }

    /** 지원 상태가 LEARNING인 앱에서만 지금 화면의 다음 행동을 묻는다. 보낼 수 없으면 요청 없이 false다. */
    fun guideNextWithoutMap(
        screen: MaplessScreen, env: RailEnvironment, answer: (MaplessAnswer) -> Unit,
    ): Boolean {
        val packageName = maplessPackage() ?: return false
        if (!canAskWithoutMap() || screen.packageName != packageName ||
            env.versionName.isBlank() || env.versionCode <= 0) return false
        val check = support?.takeIf { it.packageName == packageName } ?: return false
        if (check.decision != AppSupport.Learning) return false
        val device = DeviceInfo.of(env.fontScale, env.screenW, env.screenH) ?: return false
        val payload = screen.payload(device.screenW, device.screenH) ?: return false
        val fields = buildJsonObject {
            putJsonObject("app") {
                put("package", packageName)
                put("versionName", env.versionName)
                put("versionCode", env.versionCode)
            }
            put("device", device.toJson())
            put("screen", payload)
        }
        scrollTurn = null
        val mapless = MaplessRequest(screen, testClicks?.submitted(screen), answer)
        send(Pending(RetryKind.NEXT, screen.snapshotId, fields, null, id(), mapless = mapless))
        return true
    }

    private fun canAskWithoutMap() = !closed && !interrupted && !isProtected && !held && flow == null &&
        pendingQuestion == null && session != null && pending == null && pausedRetry == null

    private fun maplessPackage(): String? =
        (currentGoal?.get("package") as? JsonPrimitive)?.contentOrNull?.takeIf { it != PrivacyGuard.RAIL }

    private fun cancelSupportCheck() {
        val check = support?.takeIf { it.decision == null } ?: return
        support = null
        check.call?.cancel()
    }

    fun bindBooking(
        guide: ContinuousGuide, read: () -> BookingScreen?, emit: (ConfirmCommand) -> Unit,
        settleCardWindow: Boolean = false,
    ): BookingFlow? {
        if (closed || interrupted || isProtected || held || pendingQuestion != null || session == null || pending != null ||
            pausedRetry != null || flow != null || !guide.isGuiding) return null
        return BookingFlow(guide, timer, read, emit, ::sendBooking, ::cancelBookingRequest, ::id, settleCardWindow)
            .also { flow = it }
    }

    private fun detachBooking() {
        val owner = flow
        flow = null
        owner?.stop()
    }

    private fun cancelBookingRequest() {
        if (pending?.booking == null) return
        pending = null
        call?.cancel()
        call = null
    }

    private fun canSendBooking(owner: BookingFlow) = owner === flow && !closed && !interrupted &&
        !isProtected && !held && pendingQuestion == null && session != null && pending == null && pausedRetry == null

    // Mixed payment/notice match. Rebuild the screen from one known control, never raw labels.
    fun askAboutClose(
        owner: BookingFlow, env: RailEnvironment, notice: PaymentNotice,
        read: () -> PaymentNotice?, answer: (GuideAction) -> Unit,
    ): Boolean {
        fun current() = read()?.let { it.window == notice.window && it.bounds == notice.bounds } == true
        val box = notice.bounds
        if (owner.waitingForInput || !canSendBooking(owner) || !box.valid ||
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
        val fields = bookingFields(env, screen, request) ?: return false
        owner.invalidate()
        if (!current() || owner.waitingForInput || !canSendBooking(owner)) return false
        send(Pending(RetryKind.NEXT, request.snapshotId, fields, null, request.requestId,
            booking = owner, noticeWindow = notice.window) { action ->
            if (flow === owner && !owner.waitingForInput && current()) answer(action)
        })
        return true
    }

    private fun sendBooking(owner: BookingFlow, request: ConfirmRequest, screen: BookingScreen): Boolean {
        if (!canSendBooking(owner)) return false
        val fields = bookingFields(screen.env, screen.payload() ?: return false, request) ?: return false
        send(Pending(RetryKind.NEXT, request.snapshotId, fields, null, request.requestId, booking = owner))
        return true
    }

    private fun bookingFields(env: RailEnvironment, payload: JsonObject, request: ConfirmRequest): JsonObject? {
        if (env.versionName.isBlank() || env.versionCode <= 0) return null
        val device = DeviceInfo.of(env.fontScale, env.screenW, env.screenH) ?: return null
        return buildJsonObject {
            putJsonObject("app") {
                put("package", PrivacyGuard.RAIL)
                put("versionName", env.versionName)
                put("versionCode", env.versionCode)
            }
            put("device", device.toJson())
            put("screen", payload)
            put("stuck", request.stuck)
            if (request.answer != null) {
                putJsonObject("confirmation") {
                    put("confirmId", requireNotNull(request.confirmId))
                    put("answer", request.answer)
                }
            }
        }
    }

    private fun request(route: String, body: JsonObject): Request {
        val json = body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        return connection.request(route, json).newBuilder()
            .header("X-App-Version", BuildConfig.VERSION_CODE.toString()).build()
    }

    private fun send(item: Pending, waiting: Boolean = false) {
        val requestId = item.requestId
        pending = item
        val next = item.kind == RetryKind.NEXT
        val body = buildJsonObject {
            put("sessionId", session)
            put("requestId", requestId)
            put(if (next) "snapshotId" else "utteranceId", item.key)
            if (item.booking == null && (waiting || next)) put("stuck", if (waiting) "WAITING" else item.scrollStuck ?: "NONE")
            item.fields.forEach { (k, v) -> if (!waiting || k != "input") put(k, v) }
        }
        val outgoing = request(if (next) "next" else "intent", body)
        call = sender.sendObserved(outgoing, { traceId ->
            if (pending === item && !closed) testClicks?.response(item.mapless?.clickScreen, traceId)
        }) receive@{ response ->
            if (pending !== item || closed) return@receive
            call = null
            val raw = response.getOrElse {
                val error = (it as? HttpFailure)?.error
                if (error?.serverBusy == true && item.booking == null) {
                    return@receive offerRetry(item, waiting, error)
                }
                // 406: 인터넷 단절이면 기존 오류 대신 연결 복구 화면으로 넘긴다. 스크롤 보고의 응답 유실은 아래의 재전송 경로를 그대로 쓴다.
                if (item.scrollStuck == null && isConnectionLoss(it) &&
                    connectionLost?.invoke(item.kind == RetryKind.INTENT) == true
                ) {
                    pending = null
                    flow?.invalidate()
                    retry.cancel()
                    return@receive
                }
                // Lost response: retry only on explicit request, with the original IDs and frozen body.
                if (item.scrollStuck != null && it is IOException && it !is HttpFailure) {
                    val paused = item.copy()
                    pending = paused
                    pausedRetry = PausedRetry(waiting, ready = true)
                    failed(null)
                    if (pending === paused && !closed) retryAvailable(true)
                    return@receive
                }
                return@receive fail(error)
            }
            val reply = if (next) GuideResponseInterpreter.next(raw) else {
                val intent = GuideResponseInterpreter.decodeIntent(raw) ?: return@receive fail(null)
                if (intent.requestId != requestId || intent.utteranceId != item.key ||
                    intent.sessionId.isBlank() || intent.sessionId.length > 64 ||
                    session != null && session != intent.sessionId) return@receive fail(null)
                val action = acceptIntent(intent) ?: return@receive fail(null)
                InterpretedResponse(requestId, item.key, action)
            }
            if (reply.requestId != requestId || reply.key != item.key || reply.action is GuideAction.Reject)
                return@receive fail(null)
            // The resolver also knows child ids, but this request advertised parents only.
            val highlight = reply.action as? GuideAction.Highlight
            if (item.booking == null && (reply.action is GuideAction.ConfirmBeforeTap ||
                    highlight?.tapPolicy == TapPolicy.CONFIRM_THEN_GUIDE || highlight?.confirmedId != null))
                return@receive fail(null)
            val target = highlight?.target
            if (target != null && item.mapless != null) {
                if (!item.mapless.screen.accepts(target)) return@receive fail(null)
            } else if (target != null && item.booking == null) {
                val control = item.frame?.buttons?.keys?.singleOrNull { it.idx == target.idx }
                if (control == null || !target.text.isNullOrBlank() && target.text != control.label)
                    return@receive fail(null)
            }
            if (next) {
                val returned = Json.parseToJsonElement(raw).jsonObject["sessionId"]?.jsonPrimitive?.contentOrNull
                if (returned != null && returned != session) return@receive fail(null)
                val stop = reply.action as? GuideAction.Stop
                if (stop?.reason == "SENSITIVE_SCREEN") {
                    protectScreen(item.frame?.window ?: item.mapless?.screen?.window ?: item.noticeWindow)
                    result(stop, item.frame)
                    return@receive
                }
            }
            if (item.booking != null) {
                pending = null
                val action = reply.action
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
                waiting -> retry.onResponse(requestId, reply)
                reply.action is GuideAction.Wait -> {
                    pending = item.copy()
                    retry.begin(item.kind, requireNotNull(session), item.key, reply.action)
                }
                else -> finish(reply.action)
            }
        }
    }

    private fun acceptIntent(intent: C1IntentResponse): GuideAction? {
        val step = conversation.receive(intent)
        if (step is GoalStep.Ignore || step is GoalStep.Hold) {
            held = true
            return null
        }
        session = intent.sessionId
        val action = if (step is GoalStep.PassOn) step.action else GuideResponseInterpreter.intent(intent)
        if (action is GuideAction.Wait) return action
        if (action is GuideAction.Ask) {
            // 알림만 온 때는 풀지 않는다. 새 질문이 와야 다시 고를 수 있다.
            picked = false
            pendingQuestion = action
            val prefix = intent.notices.joinToString("\n") { it.text }
            return if (prefix.isBlank()) action else action.copy(ask = action.ask.copy(text = prefix + "\n" + action.ask.text))
        }
        if (conversation.prompt == null) pendingQuestion = null
        // An informational notice may echo the proposed edit before the user confirms it.
        if (pendingQuestion != null && action is GuideAction.Notify) return action.copy(goal = null)
        if (action is GuideAction.OpenApp || action is GuideAction.Notify && action.goal != null) held = false
        return action
    }

    // 503은 기존 요청을 사용자가 다시 보낸다. WAIT처럼 새 번호를 발급하지 않는다.
    private fun offerRetry(item: Pending, waiting: Boolean, error: GuideHttpError) {
        // 같은 번호로 재전송해도 이전 호출의 콜백은 참조 비교로 걸러낸다.
        pending = item.copy()
        val delay = PausedRetry(waiting)
        pausedRetry = delay
        val seconds = error.retryAfterSeconds ?: 10L
        if (seconds <= Long.MAX_VALUE / 1000) {
            call = timer.schedule(seconds * 1000) {
                if (pausedRetry !== delay || delay.ready || closed) return@schedule
                call = null
                delay.ready = true
                retryAvailable(true)
            }
        }
        failed(error)
    }

    fun retryBusy(): Boolean {
        val delay = pausedRetry?.takeIf { it.ready } ?: return false
        val owner = pending ?: return false
        clearBusyRetry()
        if (closed || pending !== owner) return false
        send(owner.copy(), delay.polling)
        return true
    }

    /** Explicit user action only. The caller must collect a new, stable home. */
    fun takeFreshHomeRetry(): Boolean {
        if (closed || !needsFreshHome || pausedRetry?.ready != true) return false
        clearBusyRetry()
        return !closed
    }

    private fun clearBusyRetry() {
        val old = pausedRetry ?: return
        pausedRetry = null
        if (old.ready) retryAvailable(false)
    }

    private fun finish(action: GuideAction) {
        val item = pending ?: return
        val frame = item.frame
        if (action is GuideAction.Scroll && item.scrollStuck == "NO_MOVE") return fail(null)
        if (scrollReportsEnabled && action is GuideAction.Scroll && frame != null && frame.window >= 0)
            scrollTurn = ScrollTurn(item.key, item.requestId, frame.window)
        pending = null
        if (action is GuideAction.OpenApp && item.kind == RetryKind.INTENT) {
            currentGoal = action.goal
        }
        if (action is GuideAction.Notify && action.goal != null) currentGoal = action.goal
        if (GuideResponseInterpreter.consentRevoked(action) || action is GuideAction.Stop && action.limitReached) {
            // 서버가 이미 종료했다. UI의 닫기 콜백보다 먼저 후속 송신을 막는다.
            closed = true
            session = null
            currentGoal = null
            testClicks?.clear()
            retry.cancel()
            result(action, null)
            return
        }
        if (item.mapless != null) return answerWithoutMap(item.mapless, action)
        result(action, frame)
    }

    private fun answerWithoutMap(request: MaplessRequest, action: GuideAction) {
        // 「익히는 중」은 support가 정한다. 응답의 source가 LEARN이어도 여기서 보지 않는다.
        val guides = action is GuideAction.Highlight || action is GuideAction.Scroll || action is GuideAction.PickByUser
        val check = support
        val first = guides && check?.decision == AppSupport.Learning && !check.announced
        if (first) check?.announced = true
        request.answer(MaplessAnswer(action, request.screen, first))
    }

    private fun fail(error: GuideHttpError?) {
        testClicks?.clear()
        pending = null
        flow?.invalidate()
        retry.cancel()
        failed(error)
    }

    fun screenChanged() {
        testClicks?.clear()
        scrollTurn = null
        flow?.invalidate()
        val old = pending ?: return
        if (old.kind != RetryKind.NEXT) return
        pending = null
        retry.onScreenChanged()
        // Preserve Retry-After only for a 503 on the home route, never a scroll report.
        if (pausedRetry != null && old.scrollStuck == null) {
            if (pausedRetry?.ready == true) retryAvailable(true)
            return
        }
        clearBusyRetry()
        call?.cancel()
        call = null
    }

    /** 503 keeps the session and goal while discarding all work from the old screen. */
    fun interrupt() {
        if (closed || interrupted) return
        interrupted = true
        discardCurrentWork()
    }

    fun protectScreen(blockedWindow: Int? = null, deviceDetected: Boolean = false) {
        if (closed || interrupted || session == null) return
        val previous = protection
        if (previous != null) {
            protection = Protection(previous.blockedWindow ?: blockedWindow, previous.deviceDetected || deviceDetected)
            return
        }
        protection = Protection(blockedWindow, deviceDetected)
        discardCurrentWork()
    }

    /** Only a freshly verified home can release protection. A STOP still applies to its original window. */
    fun recoverProtection(frame: RailFrame): Boolean = recoverProtectionAt(frame.window)

    /** The booking coordinator matches a freshly read booking screen before calling this. */
    fun recoverBookingProtection(window: Int): Boolean = recoverProtectionAt(window)

    private fun recoverProtectionAt(window: Int): Boolean {
        val heldScreen = protection ?: return false
        if (closed || interrupted || (window == heldScreen.blockedWindow && !heldScreen.deviceDetected)) return false
        protection = null
        return true
    }

    private fun discardCurrentWork() {
        testClicks?.clear()
        scrollTurn = null
        detachBooking()
        cancelSupportCheck()
        pending = null
        clearBusyRetry()
        retry.cancel()
        call?.cancel()
        call = null
    }

    /** The caller must collect a fresh screen before requesting the next step. */
    fun resume(): Boolean {
        if (closed || !interrupted) return false
        interrupted = false
        return true
    }

    fun guideEnd(completed: Boolean = false) {
        if (closed) return
        closed = true
        protection = null
        currentGoal = null
        discardCurrentWork()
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
