package kr.co.lgcns.dotori.data.remote

import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.*
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class GuideSessionTest {
    private class Sent(val request: Request, val callback: (Result<String>) -> Unit) {
        var cancelled = false
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        fun reply(status: String, extra: JsonObjectBuilder.() -> Unit = {}) {
            callback(Result.success(buildJsonObject {
                put("sessionId", "s")
                put("status", status)
                for (k in listOf("requestId", "utteranceId", "snapshotId")) body[k]?.let { put(k, it) }
                extra()
            }.toString()))
        }
    }

    private val sent = mutableListOf<Sent>()
    private val results = mutableListOf<Pair<GuideAction, RailFrame?>>()
    private val errors = mutableListOf<GuideHttpError?>()
    private val ended = mutableListOf<Boolean>()
    private var tick: (() -> Unit)? = null
    private var delayMs = 0L
    private var canRetry = false
    private val session = GuideSession(
        GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
        GuideSender { request, callback ->
            val item = Sent(request, callback)
            sent.add(item)
            Cancelable { item.cancelled = true }
        },
        RetryTimer { ms, task -> delayMs = ms; tick = task; Cancelable { tick = null } },
        { a, f -> results.add(a to f) }, { errors.add(it) }, { ended.add(it) },
        retryAvailable = { canRetry = it },
    )
    private val env = RailEnvironment("6.0", 600, 1.3f, 1080, 2400)
    private val frame = RailFrame(1, mapOf(
        RailControl.FROM to listOf(10, 20, 100, 70),
        RailControl.TO to listOf(200, 20, 300, 70),
        RailControl.SEARCH to listOf(10, 300, 300, 380),
    ), mapOf(RailControl.TO to listOf(220, 25, 280, 65)))

    private fun open(type: GuideInput = GuideInput.TEXT) {
        assertTrue(session.guideIntent("기차표 예매", type, setOf(PrivacyGuard.RAIL, "other.package")))
        sent.last().reply("OPEN_APP") { putJsonObject("app") { put("package", PrivacyGuard.RAIL) } }
        assertTrue(results.last().first is GuideAction.OpenApp)
    }

    private fun Sent.guide() = reply("GUIDE") {
        put("source", "MAP")
        put("confidence", 1.0)
        putJsonObject("target") { put("idx", 4); put("text", "도착") }
    }

    private fun Sent.waiting() = reply("WAIT") {
        put("reason", "AI_PENDING")
        put("retryAfterMs", 300)
    }

    private fun Sent.http(status: Int, body: String, retryAfter: String? = null) {
        val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(status).message("test").body(body.toResponseBody())
            .apply { retryAfter?.let { header("Retry-After", it) } }.build()
        callback(runCatching { response.use { it.guideBody() } })
    }

    // Use the existing synthetic target 4 to test transport only. It is not a booking mapping.
    private fun prompt(): C1Confirm {
        open()
        assertTrue(session.requestBooking(frame, env, 4))
        sent.last().reply("CONFIRM") {
            putJsonObject("target") { put("idx", 4) }
            putJsonObject("confirm") {
                put("kind", "BOOK")
                put("say", "가상 여정 정보")
                put("confirmId", "c1")
                put("expiresInMs", 5000)
            }
        }
        return (results.last().first as GuideAction.ConfirmBeforeTap).confirm
    }

    private fun Sent.confirmed(extra: JsonObjectBuilder.() -> Unit = {}) = reply("GUIDE") {
        putJsonObject("target") { put("idx", 4) }
        put("tapPolicy", "CONFIRM_THEN_GUIDE")
        put("confirmedId", "c1")
        extra()
    }

    private fun noHighlight() = assertTrue(results.none { it.first is GuideAction.Highlight })

    @Test fun bookingApprovalSendsOnlyDecisionAndFreshIdsAndReturnsOnce() {
        val confirm = prompt()
        val initial = sent.last().body
        assertFalse("confirmation" in initial)
        assertFalse(session.guideNext(frame, env))
        assertTrue(session.answerBooking(confirm, true, env) { frame })
        assertFalse(session.answerBooking(confirm, true, env) { frame })
        val answer = sent.last().body
        for (key in listOf("requestId", "snapshotId")) assertNotEquals(initial[key], answer[key])
        assertEquals(initial["screen"], answer["screen"])
        assertEquals(buildJsonObject { put("confirmId", "c1"); put("answer", "YES") }, answer["confirmation"])
        assertFalse(answer.toString().contains(confirm.say))
        noHighlight()
        sent.last().confirmed()
        sent.last().confirmed()
        assertEquals(1, results.count { it.first is GuideAction.Highlight })
        assertSame(frame, results.last().second)
        assertNull(tick)
    }

    @Test fun invalidDeviceBlocksBookingAndInvalidatesPendingApproval() {
        val confirm = prompt()
        val count = sent.size
        assertFalse(session.answerBooking(confirm, true, env.copy(fontScale = Float.NaN)) { frame })
        assertFalse(session.answerBooking(confirm, true, env) { frame })
        assertFalse(session.requestBooking(frame, env.copy(screenH = 379), 4))
        assertEquals(count, sent.size)
        assertNull(tick)
        noHighlight()
    }

    @Test fun bookingAnswerUsesOnlyCurrentDeviceFieldsForBothChoices() {
        for (approved in listOf(true, false)) {
            val confirm = prompt()
            val initial = sent.last().body
            assertEquals(DeviceInfo.KEYS.toSet(), initial["device"]!!.jsonObject.keys)
            val updated = env.copy(fontScale = 2f)
            assertTrue(session.answerBooking(confirm, approved, updated) { frame })
            val body = sent.last().body
            assertEquals(Json.parseToJsonElement("""{"fontScale":2.0,"screenW":1080,"screenH":2400}"""), body["device"])
            assertNotEquals(initial["snapshotId"], body["snapshotId"])
            assertEquals(JsonPrimitive(if (approved) "YES" else "NO"), body["confirmation"]!!.jsonObject["answer"])
            session.screenChanged()
        }
        noHighlight()
    }

    @Test fun rejectCannotBeConvertedToApproval() {
        val confirm = prompt()
        assertTrue(session.answerBooking(confirm, false, env) { frame })
        assertEquals(JsonPrimitive("NO"), sent.last().body["confirmation"]!!.jsonObject["answer"])
        sent.last().confirmed()
        noHighlight()
    }

    @Test fun editOrReplacedFrameCannotSendOldAnswer() {
        val old = prompt()
        session.discardBooking()
        assertFalse(session.answerBooking(old, true, env) { frame })
        val fresh = prompt()
        val count = sent.size
        assertFalse(session.answerBooking(old, true, env) { frame })
        assertFalse(session.answerBooking(fresh, true, env) { frame.copy() })
        assertFalse(session.answerBooking(fresh, true, env) { frame })
        assertEquals(count, sent.size)
        noHighlight()
    }

    @Test fun screenChangeEndOrExpiryCancelsApproval() {
        for (cancel in listOf<() -> Unit>({ session.screenChanged() }, { tick!!() }, { session.guideEnd() })) {
            val confirm = prompt()
            assertTrue(session.answerBooking(confirm, true, env) { frame })
            val request = sent.last()
            cancel()
            assertTrue(request.cancelled)
            request.confirmed()
            noHighlight()
        }
    }

    @Test fun unapprovedGuideAndUnknownTargetAreBlocked() {
        open()
        assertFalse(session.requestBooking(frame, env, 99))
        assertTrue(session.requestBooking(frame, env, 4))
        sent.last().guide()
        assertTrue(session.guideNext(frame, env))
        sent.last().confirmed()
        assertTrue(session.requestBooking(frame, env, 4))
        sent.last().confirmed()
        assertEquals(3, errors.size)
        noHighlight()
    }

    @Test fun wrongIdsPolicyTargetOrSessionNeverHighlight() {
        val changes = listOf<JsonObjectBuilder.() -> Unit>(
            { put("confirmedId", "other") }, { put("tapPolicy", "GUIDE") },
            { put("requestId", "old") }, { put("snapshotId", "old") }, { put("sessionId", "old") },
            { putJsonObject("target") { put("idx", 3) } },
            { putJsonObject("target") { put("idx", 4); put("text", "다른 버튼") } },
        )
        for (change in changes) {
            val confirm = prompt()
            assertTrue(session.answerBooking(confirm, true, env) { frame })
            sent.last().confirmed(change)
        }
        assertEquals(changes.size, errors.size)
        noHighlight()
    }

    @Test fun waitingOrBusyCannotReplayAnswer() {
        val confirm = prompt()
        assertTrue(session.answerBooking(confirm, true, env) { frame })
        sent.last().waiting()
        assertNull(tick)
        val next = prompt()
        assertTrue(session.answerBooking(next, true, env) { frame })
        sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "4")
        assertTrue(errors.last()!!.serverBusy)
        assertFalse(session.retryBusy())
        assertNull(tick)
        noHighlight()
    }

    @Test fun expiredOrChangedQuestionCannotBeAnswered() {
        val expired = prompt()
        tick!!()
        assertFalse(session.answerBooking(expired, true, env) { frame })
        val changed = prompt()
        val count = sent.size
        assertFalse(session.answerBooking(changed, true, env) {
            session.screenChanged()
            frame
        })
        assertEquals(count, sent.size)
        noHighlight()
    }

    @Test fun revokedIntentClosesLocallyWithoutEndOrFurtherRequests() {
        session.guideIntent("예매", GuideInput.TEXT, supportedPackages)
        sent.single().reply("STOP") { put("reason", "NO_AI_CONSENT") }
        assertTrue(GuideResponseInterpreter.consentRevoked(results.single().first))
        assertFalse(session.guideIntent("다시", GuideInput.TEXT, supportedPackages))
        assertFalse(session.guideNext(frame, env))
        session.guideEnd()
        session.guideEnd(true)
        assertEquals(1, sent.size)
        assertTrue(ended.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test fun revokedNextAfterWaitDropsFrameAndIgnoresLateCallbacks() {
        open()
        session.guideNext(frame, env)
        sent.last().waiting()
        val timer = tick!!
        timer()
        val poll = sent.last()
        poll.reply("STOP") { put("reason", "NO_AI_CONSENT") }
        session.guideEnd()
        timer()
        poll.guide()
        assertEquals(3, sent.size)
        assertEquals(2, results.size)
        assertTrue(GuideResponseInterpreter.consentRevoked(results.last().first))
        assertNull(results.last().second)
        assertFalse(session.guideNext(frame, env))
    }

    @Test fun unrelatedStopAndNonStopConsentReasonDoNotSuppressNormalEnd() {
        open()
        session.guideNext(frame, env)
        sent.last().reply("PICK_BY_USER") { put("reason", "NO_AI_CONSENT") }
        assertTrue(results.last().first is GuideAction.PickByUser)
        assertTrue(session.guideNext(frame, env))
        sent.last().reply("STOP") { put("reason", "OUT_OF_SCOPE") }
        session.guideEnd()
        assertEquals("end", sent.last().request.url.pathSegments.last())
    }

    @Test fun busyIntentIsNotWaitOrRevocation() {
        session.guideIntent("예매", GuideInput.TEXT, supportedPackages)
        sent.single().http(503, """{"error":{"code":"SERVER_BUSY","message":"internal"},"traceId":"t"}""", "17")
        assertEquals(GuideHttpError(503, "SERVER_BUSY", 17), errors.single())
        assertTrue(errors.single()!!.serverBusy)
        assertEquals(17000L, delayMs)
        assertFalse(session.retryBusy())
        assertFalse(canRetry)
        assertTrue(results.isEmpty())
        assertEquals(1, sent.size)
        val timer = tick!!
        timer()
        assertTrue(canRetry)
        assertEquals(1, sent.size)
        assertTrue(session.retryBusy())
        timer()
        assertFalse(canRetry)
        assertFalse(session.retryBusy())
        assertEquals(sent.first().body, sent.last().body)
        assertEquals(2, sent.size)
        sent.first().reply("STOP") { put("reason", "NO_AI_CONSENT") }
        assertTrue(results.isEmpty())
        sent.last().reply("STOP") { put("reason", "NO_AI_CONSENT") }
        session.guideEnd()
        assertEquals(2, sent.size)
        assertTrue(GuideResponseInterpreter.consentRevoked(results.single().first))
    }

    @Test fun busyDuringNextPollKeepsSessionButStopsPolling() {
        open()
        session.guideNext(frame, env)
        sent.last().waiting()
        val timer = tick!!
        timer()
        sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "4")
        timer()
        assertEquals(GuideHttpError(503, "SERVER_BUSY", 4), errors.single())
        assertEquals(3, sent.size)
        assertEquals(1, results.size)
        assertEquals(4000L, delayMs)
        val poll = sent.last().body
        tick!!()
        assertTrue(session.retryBusy())
        assertEquals(poll, sent.last().body)
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
        sent.last().guide()
        assertTrue(results.last().first is GuideAction.Highlight)
        session.guideEnd()
        assertEquals("end", sent.last().request.url.pathSegments.last())
    }

    @Test fun invalidErrorDataDoesNotInventConsentOrRetryTiming() {
        open()
        for (value in listOf(null, "bad", "-1", "0", "9999999999999999999999")) {
            assertTrue(session.guideNext(frame, env))
            sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", value)
            assertEquals(GuideHttpError(503, "SERVER_BUSY", null), errors.last())
            assertEquals(10000L, delayMs)
            session.screenChanged()
        }
        for (body in listOf("{", "x".repeat(65537), """{"error":"SERVER_BUSY"}""")) {
            session.guideNext(frame, env)
            sent.last().http(503, body, "8")
            assertEquals(GuideHttpError(503, null, 8), errors.last())
            assertFalse(errors.last()!!.serverBusy)
        }
        assertNull(tick)
        assertEquals(1, results.size)
    }

    @Test fun navigationAndCloseInvalidateBusyRetriesBeforeAndAfterDelay() {
        open()
        for (ready in listOf(false, true)) {
            assertTrue(session.guideNext(frame, env))
            sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
            val timer = tick!!
            if (ready) timer()
            session.screenChanged()
            timer()
            assertFalse(canRetry)
            assertFalse(session.retryBusy())
        }
        assertTrue(session.guideIntent("예매", GuideInput.TEXT, supportedPackages))
        sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
        val late = tick!!
        session.guideEnd()
        late()
        assertFalse(canRetry)
        assertFalse(session.retryBusy())
        assertEquals(listOf("intent", "next", "next", "intent", "end"), sent.map { it.request.url.pathSegments.last() })
    }

    @Test fun realFieldsAndParentOnlyWithDotoriVersionOnEveryRoute() {
        open()
        assertTrue(session.guideNext(frame, env))
        val body = sent.last().body
        assertEquals(JsonPrimitive("s"), body["sessionId"])
        assertFalse(body.containsKey("goal"))
        assertEquals(Json.parseToJsonElement("""{"fontScale":1.3,"screenW":1080,"screenH":2400}"""), body["device"])
        assertTrue(PayloadValidator.matches(frame, body["app"], body["screen"], "6.0", 600))
        sent.last().guide()
        assertSame(frame, results.last().second)
        assertEquals(C1Target(4, "도착"), (results.last().first as GuideAction.Highlight).target)
        session.guideEnd()
        session.guideEnd()
        sent.last().reply("DONE")
        assertEquals(listOf(true), ended)
        assertEquals(listOf("intent","next","end"), sent.map { it.request.url.pathSegments.last() })
        sent.forEach { assertEquals(BuildConfig.VERSION_CODE.toString(), it.request.header("X-App-Version")) }
    }

    @Test fun boundsRecoverySendsFreshDeviceAndStationCancelsThePendingPoll() {
        open()
        var screen = PositionSamples.screen
        var currentEnv = env
        val tracker = RailScreenTracker({ true }, { screen }) {}
        val window = screen.window
        val send: (RailFrame) -> Unit = { assertTrue(session.guideNext(it, currentEnv)) }
        fun resize(): () -> Unit {
            session.screenChanged()
            return tracker.windowChanged(window, true, false, send) { window }!!
        }
        tracker.changed(PrivacyGuard.RAIL, window, send)!!.invoke()
        val first = sent.last()
        val stale = resize()
        assertTrue(first.cancelled)
        val fresh = resize()
        currentEnv = env.copy(fontScale = 2f, screenW = 2400, screenH = 1080)
        stale()
        assertEquals(2, sent.size)
        fresh()
        val next = sent.last()
        assertEquals(3, sent.size)
        assertNotEquals(first.body["snapshotId"], next.body["snapshotId"])
        assertEquals(Json.parseToJsonElement("""{"fontScale":2.0,"screenW":2400,"screenH":1080}"""), next.body["device"])
        first.guide()
        assertEquals(1, results.size)
        next.waiting()
        val late = requireNotNull(tick)
        screen = screen.copy(station = true)
        session.screenChanged()
        tracker.changed(PrivacyGuard.RAIL, window, send)!!.invoke()
        late()
        assertEquals(3, sent.size)
        assertEquals(1, results.size)
        assertTrue(errors.isEmpty())
    }

    @Test fun measuredDeviceMatchesRequestAndWaitRetry() {
        open()
        val sample = requireNotNull(javaClass.classLoader?.getResource("device/korail-home-1222.json"))
        val expected = Json.parseToJsonElement(sample.readText())
        assertTrue(session.guideNext(frame, env.copy(fontScale = 1f, screenH = 2340)))
        assertEquals(expected, sent.last().body["device"])
        sent.last().waiting()
        tick!!()
        assertEquals(expected, sent.last().body["device"])
    }

    @Test fun rejectBadDeviceAndOutOfWindowControlsBeforeSending() {
        open()
        val count = sent.size
        for (bad in listOf(env.copy(screenW = 0), env.copy(screenH = -1), env.copy(screenW = 299),
            env.copy(screenH = 379), env.copy(fontScale = Float.POSITIVE_INFINITY), env.copy(fontScale = 0f))) {
            assertFalse(session.guideNext(frame, bad))
        }
        assertEquals(count, sent.size)
    }

    @Test fun voiceAndTextShareTheSameInputAndPackageFilter() {
        open(GuideInput.VOICE)
        open()
        val inputs = sent.map { it.body.getValue("input").jsonObject }
        assertEquals(inputs.first()["text"], inputs.last()["text"])
        assertEquals(listOf("VOICE","TEXT"), inputs.map { it.getValue("type").jsonPrimitive.content })
        sent.forEach { assertEquals(JsonArray(listOf(JsonPrimitive(PrivacyGuard.RAIL))), it.body["installedApps"]) }
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
    }

    @Test fun waitPreservesAppsButDoesNotResendInput() {
        session.guideIntent("주문 취소", GuideInput.TEXT, supportedPackages)
        val first = sent.single().body
        sent.single().waiting()
        tick!!()
        val poll = sent.last().body
        assertEquals(first["installedApps"], poll["installedApps"])
        assertEquals(2, poll.getValue("installedApps").jsonArray.size)
        assertFalse(poll.containsKey("input"))
        assertEquals(first["utteranceId"], poll["utteranceId"])
        assertNotEquals(first["requestId"], poll["requestId"])
        assertEquals(JsonPrimitive("WAITING"), poll["stuck"])
        sent.last().reply("ASK") { putJsonObject("ask") { put("type", "APP"); put("text", "어느 앱인가요?") } }
        assertTrue(session.guideIntent("배달의민족", GuideInput.BUTTON, setOf("com.sampleapp")))
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
        assertEquals(JsonPrimitive("배달의민족"), sent.last().body.getValue("input").jsonObject["value"])
    }

    @Test fun screenChangeCancelsOldCallAndOnlyNewFrameCanReachRenderer() {
        open()
        session.guideNext(frame, env)
        val old = sent.last()
        session.screenChanged()
        assertTrue(old.cancelled)
        val fresh = frame.copy(buttons = frame.buttons + (RailControl.DATE to listOf(10, 110, 300, 160)))
        session.guideNext(fresh, env)
        assertNotEquals(old.body["snapshotId"], sent.last().body["snapshotId"])
        old.guide()
        assertEquals(1, results.size)
        sent.last().guide()
        assertSame(fresh, results.last().second)
    }

    @Test fun endDuringWaitCancelsTimerAndSuppressesLateCallback() {
        open()
        session.guideNext(frame, env)
        sent.last().waiting()
        val late = tick!!
        session.guideEnd()
        assertNull(tick)
        late()
        assertEquals(3, sent.size)
        assertFalse(session.guideNext(frame, env))
    }

    @Test fun mismatchedReplyNeverReachesRenderer() {
        open()
        for (key in listOf("sessionId", "snapshotId", "requestId")) {
            session.guideNext(frame, env)
            sent.last().reply("GUIDE") {
                put("source", "MAP")
                put("confidence", 1.0)
                put(key, "other")
                putJsonObject("target") { put("idx", 4) }
            }
        }
        assertEquals(3, errors.size)
        assertEquals(1, results.size)
    }

    @Test fun nextWaitReusesSnapshotUntilNavigation() {
        open()
        session.guideNext(frame, env)
        val first = sent.last().body
        sent.last().waiting()
        tick!!()
        val poll = sent.last().body
        for (k in listOf("app", "device", "screen", "snapshotId", "sessionId")) assertEquals(first[k], poll[k])
        assertNotEquals(first["requestId"], poll["requestId"])
        sent.last().waiting()
        val late = tick!!
        session.screenChanged()
        late()
        assertEquals(3, sent.size)
        assertEquals(1, results.size)
    }

    @Test fun childNotSentAndMismatchedLabelAreRejected() {
        open()
        for (idx in listOf(104, 3)) {
            session.guideNext(frame, env)
            sent.last().reply("GUIDE") {
                put("source", "MAP")
                put("confidence", 1.0)
                putJsonObject("target") { put("idx", idx); put("text", "도착") }
            }
        }
        assertEquals(2, errors.size)
        assertEquals(1, results.size)
    }

    @Test fun expiredAuthenticationAndInvalidFramesDoNotHighlight() {
        assertFalse(session.guideNext(frame, env))
        open()
        assertFalse(session.guideNext(frame, env.copy(screenW = 100)))
        assertFalse(session.guideNext(frame, env.copy(fontScale = Float.NaN)))
        assertTrue(session.guideNext(frame, env))
        sent.last().http(401, "")
        assertEquals(401, errors.single()?.status)
        assertEquals(1, results.size)
    }
}
