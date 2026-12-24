package kr.co.lgcns.dotori.data.remote

import kotlinx.serialization.json.*
import java.time.LocalDate
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.ShadeRefresh
import kr.co.lgcns.dotori.perception.UnlockRefresh
import kr.co.lgcns.dotori.perception.parser.RailScreen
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
    private var scheduled: (() -> Unit)? = null
    private val homeTimer = RetryTimer { ms, action ->
        assertEquals(350L, ms)
        assertNull(scheduled)
        scheduled = action
        Cancelable { if (scheduled === action) scheduled = null }
    }
    private fun settleHome() {
        val action = checkNotNull(scheduled)
        scheduled = null
        action()
    }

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

    private fun Sent.changed(arrival: String, session: String = "s") = reply("GUIDE") {
        put("sessionId", session)
        putJsonObject("goal") {
            put("package", PrivacyGuard.RAIL)
            put("task", "book_ticket")
            putJsonObject("slots") { put("arrival", arrival) }
        }
        put("say", "이어서 안내할게요")
    }

    @Test fun waitAndDuplicateCallbacksCannotReplaceAcceptedGoal() {
        open()
        assertTrue(session.guideIntent("YES", GuideInput.BUTTON, supportedPackages))
        val initial = sent.last()
        initial.waiting()
        tick!!()
        val poll = sent.last()
        initial.changed("잘못된 역")
        assertNull(session.currentGoal)
        poll.changed("부산")
        poll.changed("대전")
        assertTrue(errors.isEmpty())
        assertEquals(1, results.count { it.first is GuideAction.Notify })
        assertEquals("부산", session.currentGoal!!["slots"]!!.jsonObject["arrival"]!!.jsonPrimitive.content)
        assertTrue(session.guideIntent("글자 크기", GuideInput.TEXT, supportedPackages))
        sent.last().reply("GUIDE") {
            putJsonArray("notices") { addJsonObject { put("reason", "DEVICE_SETTING"); put("text", "설정에서 바꿔 주세요") } }
        }
        assertEquals("부산", session.currentGoal!!["slots"]!!.jsonObject["arrival"]!!.jsonPrimitive.content)
        session.guideEnd()
        assertNull(session.currentGoal)
    }

    @Test fun intentResumeUsesOnlyTheNewFrameAndSameSession() {
        open()
        assertTrue(session.guideNext(frame, env))
        val old = sent.last()
        session.screenChanged()
        assertTrue(session.guideIntent("NO", GuideInput.BUTTON, supportedPackages))
        session.screenChanged()
        sent.last().changed("대전")
        val fresh = frame.copy(window = 9)
        assertTrue(session.guideNext(fresh, env))
        val next = sent.last()
        assertEquals("s", next.body["sessionId"]!!.jsonPrimitive.content)
        assertNotEquals(old.body["snapshotId"], next.body["snapshotId"])
        assertFalse(next.body.toString().contains("대전"))
        old.guide()
        next.guide()
        assertSame(fresh, results.single { it.first is GuideAction.Highlight }.second)
    }

    @Test fun mismatchedSessionAndClosedGuideCannotAdoptGoal() {
        open()
        assertTrue(session.guideIntent("YES", GuideInput.BUTTON, supportedPackages))
        val request = sent.last()
        request.changed("부산", "other")
        assertEquals(1, errors.size)
        session.guideEnd()
        request.changed("부산")
        assertNull(session.currentGoal)
        assertTrue(results.none { it.first is GuideAction.Notify })
    }

    private fun Sent.http(status: Int, body: String, retryAfter: String? = null) {
        val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(status).message("test").body(body.toResponseBody())
            .apply { retryAfter?.let { header("Retry-After", it) } }.build()
        callback(runCatching { response.use { it.guideBody() } })
    }

    private val commands = mutableListOf<ConfirmCommand>()
    private lateinit var flow: BookingFlow
    private val seats = listOf("좌석 선택", "순방향", "창측", "내측").map { UiText("TEXT", it) } +
        listOf(UiText("BUTTON", "예매"), UiText("BUTTON", "닫기"))
    private val target = BookingButton(7, "예매", PixelBox(10, 300, 300, 380))
    private val journey = Journey("서울", "대전", "12월 24일", "15:45", "가상 좌석", "어른 1명")
    private var page: BookingScreen? = BookingScreen(target, env, seats, journey)
    private var onRead: () -> Unit = {}
    private val highlights get() = commands.filterIsInstance<ConfirmCommand.Highlight>()

    private fun startBooking() {
        open()
        val guide = ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }) { KorailV6.map }
        assertTrue(guide.start("book_ticket", mapOf("arrival" to "대전", "date" to "2026-12-24")))
        flow = requireNotNull(session.bindBooking(guide, { onRead(); page }, { commands.add(it) }))
        fun buttons(vararg labels: String) = labels.map { UiText("BUTTON", it) }
        flow.onScreen(listOf(UiText("TEXT", "어디로 떠나볼까요?")) +
            buttons("열차 조회", "장바구니", "출발역 서울", "출발역 도착역 바꾸기", "도착역 대전",
                "가는날 2026년 12월 24일 (목) 15:20", "인원, 어른 1명", "좌석 일반석"))
        val trains = buttons("이전날", "다음날", "조회옵션", "새로고침")
        flow.onScreen(trains)
        flow.onScreen(trains + buttons("좌석 선택", "바로 예매", "운행 정보", "일반실"))
        flow.onScreen(seats)
        guide.onPicked()
        flow.onScreen(seats)
    }

    private fun Sent.question(id: String = "c1", source: String? = "MAP") = reply("CONFIRM") {
        source?.let { put("source", it) }
        putJsonObject("target") { put("idx", 7) }
        putJsonObject("confirm") {
            put("kind", "BOOK")
            put("say", "가상 여정 정보")
            put("confirmId", id)
            put("expiresInMs", 5000)
        }
    }

    private fun prompt(): ConfirmCommand.ShowCard {
        startBooking()
        sent.last().question()
        return commands.last() as ConfirmCommand.ShowCard
    }

    private fun Sent.confirmed(extra: JsonObjectBuilder.() -> Unit = {}) = reply("GUIDE") {
        put("source", "MAP")
        putJsonObject("target") { put("idx", 7); put("text", "예매") }
        put("tapPolicy", "CONFIRM_THEN_GUIDE")
        put("confirmedId", "c1")
        extra()
    }

    private fun choose(choice: ConfirmChoice = ConfirmChoice.APPROVE) = flow.onChoice("c1", choice)

    private fun noHighlight() {
        assertTrue(highlights.isEmpty())
        assertTrue(results.none { it.first is GuideAction.Highlight })
    }

    @Test fun bookingApprovalSendsOnlyDecisionAndFreshIdsAndReturnsOnce() {
        val card = prompt()
        val initial = sent.last().body
        assertFalse("confirmation" in initial)
        assertFalse(session.guideNext(frame, env))
        choose()
        choose()
        assertEquals(3, sent.size)
        val answer = sent.last().body
        for (key in listOf("requestId", "snapshotId")) assertNotEquals(initial[key], answer[key])
        assertEquals(initial["screen"], answer["screen"])
        assertEquals(buildJsonObject { put("confirmId", "c1"); put("answer", "YES") }, answer["confirmation"])
        for (privateText in listOf(card.confirm.say, "가상 좌석", "대전", "15:45", "닫기"))
            assertFalse(answer.toString().contains(privateText))
        noHighlight()
        sent.last().confirmed()
        sent.last().confirmed()
        assertEquals(answer["snapshotId"], JsonPrimitive(highlights.single().snapshotId))
        assertEquals(7, highlights.single().target.idx)
        assertNull(tick)
    }

    @Test fun invalidDeviceBlocksBookingAndInvalidatesPendingApproval() {
        prompt()
        val count = sent.size
        page = BookingScreen(target, env.copy(fontScale = Float.NaN), seats, journey)
        choose()
        page = BookingScreen(target, env, seats, journey)
        choose()
        assertEquals(count, sent.size)
        assertNull(tick)
        noHighlight()
    }

    @Test fun bookingAnswerUsesOnlyCurrentDeviceFieldsForBothChoices() {
        for (choice in listOf(ConfirmChoice.APPROVE, ConfirmChoice.EDIT)) {
            prompt()
            val initial = sent.last().body
            assertEquals(DeviceInfo.KEYS.toSet(), initial["device"]!!.jsonObject.keys)
            page = BookingScreen(target, env.copy(fontScale = 2f), seats, journey)
            choose(choice)
            val body = sent.last().body
            assertEquals(Json.parseToJsonElement("""{"fontScale":2.0,"screenW":1080,"screenH":2400}"""), body["device"])
            assertNotEquals(initial["snapshotId"], body["snapshotId"])
            assertEquals(JsonPrimitive(if (choice == ConfirmChoice.APPROVE) "YES" else "NO"),
                body["confirmation"]!!.jsonObject["answer"])
            session.screenChanged()
        }
        noHighlight()
    }

    @Test fun rejectCannotBeConvertedToApproval() {
        prompt()
        choose(ConfirmChoice.EDIT)
        assertEquals(JsonPrimitive("NO"), sent.last().body["confirmation"]!!.jsonObject["answer"])
        sent.last().confirmed()
        noHighlight()
    }

    @Test fun declineKeepsSessionAndEditingResumesOnlyChangedField() {
        prompt()
        choose(ConfirmChoice.EDIT)
        assertTrue(ConfirmCommand.AskWhatToChange in commands)
        sent.last().reply("STOP") { put("reason", "USER_DECLINED") }
        flow.onEdited(mapOf("date" to "2026-12-25"))
        assertEquals(ConfirmCommand.ReadScreen, commands.last())
        assertTrue(errors.isEmpty())
        assertTrue(ended.isEmpty())
        noHighlight()
    }

    @Test fun editOrReplacedFrameCannotSendOldAnswer() {
        prompt()
        val count = sent.size
        flow.onChoice("old", ConfirmChoice.APPROVE)
        page = BookingScreen(BookingButton(7, "예매", target.bounds), env, seats, journey)
        choose()
        choose()
        assertEquals(count, sent.size)
        noHighlight()
    }

    @Test fun screenChangeEndOrExpiryCancelsApproval() {
        for (cancel in listOf<() -> Unit>({ session.screenChanged() }, { tick!!() }, { session.guideEnd() })) {
            prompt()
            choose()
            val request = sent.last()
            cancel()
            assertTrue(request.cancelled)
            request.confirmed()
            noHighlight()
        }
    }

    @Test fun unapprovedGuideAndUnknownTargetAreBlocked() {
        open()
        assertTrue(session.guideNext(frame, env))
        sent.last().confirmed()
        startBooking()
        sent.last().confirmed()
        startBooking()
        sent.last().guide()
        assertEquals(3, errors.size)
        noHighlight()
    }

    @Test fun wrongIdsPolicyTargetOrSessionNeverHighlight() {
        val changes = listOf<JsonObjectBuilder.() -> Unit>(
            { put("confirmedId", "other") }, { put("tapPolicy", "GUIDE") },
            { put("requestId", "old") }, { put("snapshotId", "old") }, { put("sessionId", "old") },
            { putJsonObject("target") { put("idx", 3) } },
            { putJsonObject("target") { put("idx", 7); put("text", "다른 버튼") } },
            { put("source", "AI"); put("confidence", 0.89) },
        )
        for (change in changes) {
            prompt()
            choose()
            sent.last().confirmed(change)
        }
        assertEquals(changes.size, errors.size)
        noHighlight()
    }

    @Test fun repeatedWaitCannotReplayAnswer() {
        prompt()
        choose()
        val answer = sent.last()
        repeat(2) {
            val previous = sent.last()
            previous.waiting()
            assertEquals(300L, delayMs)
            val callback = tick!!
            callback()
            callback()
            assertEquals(4 + it, sent.size)
            val poll = sent.last().body
            assertEquals(answer.body["snapshotId"], poll["snapshotId"])
            assertNotEquals(previous.body["requestId"], poll["requestId"])
            assertEquals(JsonPrimitive("WAITING"), poll["stuck"])
            assertEquals(answer.body["device"], poll["device"])
            assertFalse("confirmation" in poll)
            previous.confirmed()
            noHighlight()
        }
        sent.last().confirmed()
        assertEquals(1, highlights.size)
    }

    @Test fun deviceChangeDuringWaitCancelsPoll() {
        prompt()
        choose()
        sent.last().waiting()
        page = BookingScreen(target, env.copy(fontScale = 2f), seats, journey)
        tick!!()
        assertEquals(3, sent.size)
        assertEquals(ConfirmCommand.Clear, commands.last())
        noHighlight()
    }

    @Test fun busyDoesNotAutomaticallyReplayApproval() {
        prompt()
        choose()
        sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "4")
        assertTrue(errors.last()!!.serverBusy)
        assertFalse(session.retryBusy())
        assertNull(tick)
        noHighlight()
    }

    @Test fun expiredOrChangedQuestionCannotBeAnswered() {
        prompt()
        tick!!()
        val count = sent.size
        choose()
        assertEquals(count, sent.size)
        prompt()
        onRead = session::screenChanged
        choose()
        assertEquals(count + 2, sent.size)
        noHighlight()
    }

    @Test fun staleWaitingCallbackAndExpiryCannotSendAgain() {
        for (expire in listOf(false, true)) {
            prompt()
            val timeout = tick!!
            choose()
            sent.last().waiting()
            val late = tick!!
            val count = sent.size
            if (expire) timeout() else session.screenChanged()
            late()
            assertEquals(count, sent.size)
            noHighlight()
        }
    }

    @Test fun checkedOnlyForIncompleteJourney() {
        page = BookingScreen(target, env, seats, journey.copy(seat = null))
        assertTrue(prompt().direct)
        choose()
        assertEquals(2, sent.size)
        choose(ConfirmChoice.CHECKED)
        sent.last().confirmed()
        assertEquals(1, highlights.size)
    }

    @Test fun changedConfirmationRequiresNewChoice() {
        prompt()
        val previousTimeout = tick!!
        choose()
        sent.last().question("c2")
        previousTimeout()
        assertEquals("c2", (commands.last() as ConfirmCommand.ShowCard).confirm.confirmId)
        choose()
        assertEquals(3, sent.size)
        noHighlight()
        flow.onChoice("c2", ConfirmChoice.APPROVE)
        sent.last().confirmed { put("confirmedId", "c2") }
        assertEquals(1, highlights.size)
    }

    @Test fun reusedQuestionCannotAuthorizeAnotherAnswer() {
        prompt()
        choose()
        sent.last().question()
        choose()
        assertEquals(3, sent.size)
        noHighlight()
    }

    @Test fun unknownSourceWithoutScoreDoesNotPrompt() {
        startBooking()
        sent.last().question(source = null)
        assertTrue(commands.none { it is ConfirmCommand.ShowCard })
        noHighlight()
    }

    @Test fun invalidAmbiguousOrSensitiveScreenDoesNotSend() {
        for (bad in listOf(
            BookingScreen(target, env.copy(screenH = 379), seats, journey),
            BookingScreen(target, env, seats + UiText("BUTTON", "예매"), journey),
            BookingScreen(target, env, seats + UiText("TEXT", "비밀번호", true), journey),
            BookingScreen(BookingButton(7, "결제", target.bounds), env, seats, journey),
        )) {
            page = bad
            val count = sent.size
            startBooking()
            assertEquals(count + 1, sent.size)
        }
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

    private fun sixButtons(offset: Int) = RailFrame(7, RailControl.entries.associateWith {
        val y = it.idx * 100
        listOf(20 + offset, y, 250 + offset, y + 60)
    })

    @Test fun movingLaunchBoundsSendOnlyFinalSixButtons() {
        open()
        var screen = sixButtons(24)
        val home = FirstHomeRequest({ screen }, { env }, homeTimer, session::guideNext)
        home.start()
        assertTrue(home.isActive)
        val early = checkNotNull(scheduled)
        assertTrue(home.checkCurrent())
        assertSame(early, scheduled)
        screen = sixButtons(0)
        assertFalse(home.unchanged(7))
        home.invalidate()
        session.screenChanged()
        home.ready(screen)
        early()
        assertEquals(1, sent.size)
        settleHome()
        home.checkCurrent()
        assertEquals(2, sent.size)
        assertEquals(PayloadValidator.screen(screen, PayloadValidator.Contract.BUTTONS_ONLY), sent.last().body["screen"])
        sent.last().guide()
        assertSame(screen, results.last().second)
    }

    @Test fun silentMotionAndEnvironmentChangeRequireAnotherStableRead() {
        open()
        var screen = sixButtons(18)
        var device = env
        val home = FirstHomeRequest({ screen }, { device }, homeTimer, session::guideNext)
        home.start()
        screen = sixButtons(0)
        settleHome()
        device = env.copy(fontScale = 1.5f)
        settleHome()
        assertEquals(1, sent.size)
        settleHome()
        assertEquals(2, sent.size)
        assertTrue(home.unchanged(7))
    }

    @Test fun hiddenHomeAndClosedGuideDropScheduledFirstSend() {
        open()
        var screen: RailFrame? = frame
        val home = FirstHomeRequest({ screen }, { env }, homeTimer, session::guideNext)
        home.start()
        screen = null
        settleHome()
        assertNull(scheduled)
        screen = frame
        home.checkCurrent()
        val stale = checkNotNull(scheduled)
        home.reset()
        assertFalse(home.isActive)
        assertNull(scheduled)
        stale()
        home.checkCurrent()
        assertEquals(1, sent.size)
    }

    @Test fun shadeBeforeFirstSendCancelsEvenWhenWindowReturns() {
        open()
        val panel = ShadeReturn()
        panel.home.start()
        val stale = checkNotNull(scheduled)
        panel.expand()
        assertNull(scheduled)
        panel.resume().invoke()
        stale()
        assertEquals(1, sent.size)
        settleHome()
        assertEquals(2, sent.size)
    }

    @Test fun confirmedGoalReadsAlreadyOpenHomeOnceAndKeepsTheResponse() {
        val screen = PositionSamples.screen
        var reads = 0
        val tracker = RailScreenTracker({ true }, { reads++; screen }) {}
        val home = FirstHomeRequest(tracker::readHome, { env }, homeTimer, session::guideNext)
        home.checkCurrent()
        home.ready(frame)
        assertEquals(0, reads)
        assertTrue(sent.isEmpty())
        open(GuideInput.VOICE)
        home.start()
        assertEquals(1, reads)
        settleHome()
        assertEquals(screen.window, tracker.trackedWindow)
        val request = sent.last()
        assertTrue(home.unchanged(screen.window))
        home.ready(tracker.readHome()!!)
        home.checkCurrent()
        assertFalse(request.cancelled)
        request.guide()
        home.reset()
        home.ready(tracker.readHome()!!)
        assertEquals(listOf("intent", "next"), sent.map { it.request.url.pathSegments.last() })
        assertSame(tracker.readHome(), results.last().second)
    }

    @Test fun delayedLaunchCheckAndWindowEventSendOnceInEitherOrder() {
        open()
        var visible = false
        val tracker = RailScreenTracker({ visible }, { PositionSamples.screen }) {}
        val home = FirstHomeRequest(tracker::readHome, { env }, homeTimer, session::guideNext)
        for (eventFirst in listOf(true, false)) {
            visible = false
            home.start()
            val before = sent.size
            visible = true
            val event = tracker.changed(PrivacyGuard.RAIL, 7, home::ready)!!
            if (eventFirst) event()
            home.checkCurrent()
            if (!eventFirst) event()
            assertEquals(before, sent.size)
            settleHome()
            assertEquals(before + 1, sent.size)
            sent.last().guide()
            home.reset()
            assertSame(tracker.readHome(), results.last().second)
        }
    }

    @Test fun protectedStationAndClosedGuideDoNotSendALateFirstScreen() {
        open()
        var screen = PositionSamples.screen.copy(station = true)
        var active = true
        val tracker = RailScreenTracker({ active }, { screen }) {}
        val home = FirstHomeRequest(tracker::readHome, { env }, homeTimer, session::guideNext)
        home.start()
        screen = PositionSamples.screen.copy(scrolling = true)
        home.checkCurrent()
        active = false
        screen = PositionSamples.screen
        home.checkCurrent()
        active = true
        val late = tracker.changed(PrivacyGuard.RAIL, 7, home::ready)!!
        home.reset()
        session.guideEnd()
        late()
        home.checkCurrent()
        assertEquals(listOf("intent", "end"), sent.map { it.request.url.pathSegments.last() })
    }

    @Test fun unlockOnSameWindowSendsOneFreshSnapshotAndDropsPreLockAnswer() {
        open()
        val owner = Any()
        val unlock = UnlockRefresh()
        val screen = PositionSamples.screen
        var state = RailScreen.NONE
        val tracker = RailScreenTracker({ true }, { screen }) { state = it }
        val home = FirstHomeRequest(tracker::readHome, { env }, homeTimer, session::guideNext)
        home.start()
        settleHome()
        val old = sent.last()
        old.waiting()
        val latePoll = requireNotNull(tick)
        unlock.screenOff(owner)
        home.invalidate()
        session.screenChanged()
        tracker.changed(null, -1, home::ready)
        latePoll()
        assertNull(unlock.takeWindow(owner, state, false) { error("locked") })
        assertEquals(2, sent.size)
        val window = requireNotNull(unlock.takeWindow(owner, state, true) { screen.window })
        tracker.changed(PrivacyGuard.RAIL, window, home::ready)!!.invoke()
        settleHome()
        val fresh = sent.last()
        assertNotEquals(old.body["snapshotId"], fresh.body["snapshotId"])
        assertNull(unlock.takeWindow(owner, state, true) { error("duplicate unlock") })
        assertTrue(home.unchanged(window))
        old.guide()
        assertEquals(1, results.size)
        fresh.guide()
        assertSame(tracker.readHome(), results.last().second)
        assertEquals(3, sent.size)
    }

    // Exercise the real tracker, first request and session with a simulated system panel.
    private inner class ShadeReturn {
        private val owner = Any()
        private val shade = ShadeRefresh()
        private val window = PositionSamples.screen.window
        private var state = RailScreen.NONE
        var visible = true
        val tracker = RailScreenTracker({ true }, { PositionSamples.screen.takeIf { visible } }) { state = it }
        val home = FirstHomeRequest(tracker::readHome, { env }, homeTimer, session::guideNext)

        fun expand() {
            shade.systemUi(owner, tracker.trackedWindow.takeIf { state == RailScreen.HOME }, false)
            systemChange()
            shade.systemUi(owner, null, true)
        }

        fun systemChange() {
            home.invalidate()
            session.screenChanged()
            tracker.changed(null)
        }

        fun resume(): () -> Unit {
            shade.railResumed(owner, window)
            assertTrue(shade.pending(owner))
            return checkNotNull(tracker.changed(PrivacyGuard.RAIL, window, home::ready))
        }

        fun settle() {
            val id = shade.takeWindow(owner, state, true) { window } ?: return
            checkNotNull(tracker.changed(PrivacyGuard.RAIL, id, home::ready)).invoke()
        }
    }

    @Test fun shadeReturnDropsOldWaitAndSendsOneFreshScreenAfterEarlyEmptyRead() {
        open()
        val panel = ShadeReturn()
        panel.home.start()
        settleHome()
        val old = sent.last()
        old.waiting()
        val oldPoll = checkNotNull(tick)
        panel.expand()
        assertNull(tick)
        panel.visible = false
        panel.resume().invoke()
        panel.systemChange()
        oldPoll()
        assertEquals(2, sent.size)
        panel.visible = true
        panel.settle()
        panel.settle()
        panel.home.checkCurrent()
        settleHome()
        val fresh = sent.last()
        assertEquals(listOf("intent", "next", "next"), sent.map { it.request.url.pathSegments.last() })
        assertNotEquals(old.body["snapshotId"], fresh.body["snapshotId"])
        assertNotEquals(old.body["requestId"], fresh.body["requestId"])
        assertEquals(old.body["sessionId"], fresh.body["sessionId"])
        old.guide()
        assertEquals(1, results.size)
        fresh.guide()
        assertSame(panel.tracker.readHome(), results.last().second)
    }

    @Test fun ordinaryShadeReturnAndLaunchCheckCannotDuplicatePendingWait() {
        open()
        val panel = ShadeReturn()
        panel.home.start()
        settleHome()
        val original = sent.last()
        panel.expand()
        assertTrue(original.cancelled)
        panel.resume().invoke()
        settleHome()
        val current = sent.last()
        current.waiting()
        val poll = checkNotNull(tick)
        panel.settle()
        panel.home.checkCurrent()
        panel.home.ready(checkNotNull(panel.tracker.readHome()))
        assertEquals(3, sent.size)
        assertSame(poll, tick)
        poll()
        assertEquals(4, sent.size)
        assertEquals(current.body["snapshotId"], sent.last().body["snapshotId"])
        assertNotEquals(current.body["requestId"], sent.last().body["requestId"])
    }

    @Test fun reopeningShadeInvalidatesQueuedReadBeforeFinalReturn() {
        open()
        val panel = ShadeReturn()
        panel.home.start()
        settleHome()
        panel.expand()
        val queued = panel.resume()
        panel.expand()
        queued()
        assertEquals(2, sent.size)
        panel.resume().invoke()
        panel.settle()
        settleHome()
        assertEquals(3, sent.size)
        assertTrue(panel.home.unchanged(PositionSamples.screen.window))
    }

    @Test fun closingGuideBeforeShadeSettlesSuppressesAllLateSends() {
        open()
        val panel = ShadeReturn()
        panel.home.start()
        settleHome()
        val old = sent.last()
        panel.expand()
        val queued = panel.resume()
        panel.home.reset()
        panel.tracker.clear()
        session.guideEnd()
        queued()
        panel.settle()
        panel.home.checkCurrent()
        old.guide()
        assertEquals(listOf("intent", "next", "end"), sent.map { it.request.url.pathSegments.last() })
        assertEquals(1, results.size)
    }

    @Test fun duplicateHomeDuringWaitPreservesSnapshotAndOnlyTimerPolls() {
        open()
        val tracker = RailScreenTracker({ true }, { PositionSamples.screen }) {}
        val home = FirstHomeRequest(tracker::readHome, { env }, homeTimer, session::guideNext)
        home.start()
        settleHome()
        val first = sent.last()
        first.waiting()
        assertTrue(home.unchanged(7))
        home.ready(tracker.readHome()!!)
        assertEquals(2, sent.size)
        tick!!()
        assertEquals(3, sent.size)
        assertEquals(first.body["snapshotId"], sent.last().body["snapshotId"])
        assertNotEquals(first.body["requestId"], sent.last().body["requestId"])
    }

    @Test fun changedDeviceOrLostHomeCancelsOldRequestAndRejectsItsLateAnswer() {
        open()
        var currentEnv = env
        var screen = PositionSamples.screen
        val tracker = RailScreenTracker({ true }, { screen }) {}
        val home = FirstHomeRequest(tracker::readHome, { currentEnv }, homeTimer, session::guideNext)
        home.start()
        settleHome()
        val first = sent.last()
        assertFalse(home.unchanged(-1))
        assertFalse(home.unchanged(8))
        currentEnv = env.copy(fontScale = 2f)
        assertFalse(home.unchanged(7))
        home.invalidate()
        session.screenChanged()
        tracker.windowChanged(7, true, false, home::ready) { 7 }!!.invoke()
        settleHome()
        val second = sent.last()
        assertTrue(first.cancelled)
        assertNotEquals(first.body["snapshotId"], second.body["snapshotId"])
        screen = screen.copy(station = true)
        assertFalse(home.unchanged(7))
        home.invalidate()
        session.screenChanged()
        home.checkCurrent()
        first.guide()
        second.guide()
        assertTrue(second.cancelled)
        assertEquals(3, sent.size)
        assertEquals(1, results.size)
    }

    @Test fun failedFrameValidationAllowsAValidHomeToFollow() {
        open()
        var device = env.copy(screenW = 0)
        val home = FirstHomeRequest({ frame }, { device }, homeTimer, session::guideNext)
        home.start()
        settleHome()
        assertEquals(1, sent.size)
        device = env
        home.ready(frame)
        home.ready(frame)
        settleHome()
        assertEquals(2, sent.size)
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
