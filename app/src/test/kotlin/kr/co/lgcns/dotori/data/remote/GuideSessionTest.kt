package kr.co.lgcns.dotori.data.remote

import java.time.LocalDate
import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.ShadeRefresh
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.resolver.ButtonHit
import kr.co.lgcns.dotori.perception.scroll.ScrollOutcome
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
    private val session = testSession(enableScroll = true)
    private fun testSession(enableScroll: Boolean) = GuideSession(
        GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
        GuideSender { request, callback ->
            val item = Sent(request, callback)
            sent.add(item)
            Cancelable { item.cancelled = true }
        },
        RetryTimer { ms, task -> delayMs = ms; tick = task; Cancelable { tick = null } },
        { a, f -> results.add(a to f) }, { errors.add(it) }, { ended.add(it) },
        retryAvailable = { canRetry = it },
        scrollReportsEnabled = enableScroll,
    )
    private var scheduled: (() -> Unit)? = null
    private var homeDelay = 0L
    private val homeTimer = RetryTimer { ms, action ->
        homeDelay = ms
        assertNull(scheduled)
        scheduled = action
        Cancelable { if (scheduled === action) scheduled = null }
    }
    private fun advanceHome(expectedDelay: Long) {
        assertEquals(expectedDelay, homeDelay)
        val action = checkNotNull(scheduled)
        scheduled = null
        action()
    }
    private fun settleHome() {
        advanceHome(350L)
        advanceHome(150L)
    }

    private val env = RailEnvironment("6.0", 600, 1.3f, 1080, 2400)
    private val frame = RailFrame(1, mapOf(
        RailControl.FROM to listOf(10, 20, 100, 70),
        RailControl.TO to listOf(200, 20, 300, 70),
        RailControl.SEARCH to listOf(10, 300, 300, 380),
    ), mapOf(RailControl.TO to listOf(220, 25, 280, 65)))

    @Test fun openAppGoalIsLocalAndNeverCopiedIntoNext() {
        assertTrue(session.guideIntent("기차표 예매", GuideInput.VOICE, setOf(PrivacyGuard.RAIL)))
        sent.single().reply("OPEN_APP") {
            putJsonObject("app") { put("package", PrivacyGuard.RAIL) }
            putJsonObject("goal") {
                put("package", PrivacyGuard.RAIL)
                put("task", "book_ticket")
                putJsonObject("slots") { put("arrival", "대전") }
            }
        }
        assertEquals(JsonPrimitive("대전"), session.currentGoal?.get("slots")?.jsonObject?.get("arrival"))
        assertTrue(session.guideNext(frame, env))
        assertFalse(sent.last().body.containsKey("goal"))
        assertFalse("대전" in sent.last().body.toString())
        session.guideEnd()
        assertNull(session.currentGoal)
    }

    @Test fun mismatchedOpenAppGoalCannotStartEitherRoute() {
        assertTrue(session.guideIntent("기차표 예매", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
        sent.single().reply("OPEN_APP") {
            putJsonObject("app") { put("package", PrivacyGuard.RAIL) }
            putJsonObject("goal") { put("package", "another.app"); put("task", "book_ticket") }
        }
        assertNull(session.currentGoal)
        assertEquals(1, errors.size)
        assertTrue(results.isEmpty())
        assertFalse(session.guideNext(frame, env))
    }

    private fun JsonObjectBuilder.railGoal(arrival: String) {
        putJsonObject("goal") {
            put("package", PrivacyGuard.RAIL)
            put("task", "book_ticket")
            putJsonObject("slots") { put("arrival", arrival) }
        }
    }

    private fun askForConfirmation() {
        assertTrue(session.guideIntent("대전까지", GuideInput.VOICE, supportedPackages))
        sent.last().reply("ASK") {
            railGoal("대전")
            putJsonObject("ask") { put("type", "CONFIRM"); put("text", "대전인가요?") }
        }
        assertTrue(results.last().first is GuideAction.Ask)
        assertFalse(session.guideNext(frame, env))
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

    private class Display : BookingDisplay {
        var card: ReserveCard? = null
        var choose: ((Boolean) -> Unit)? = null
        var beginListening: (() -> ((String) -> Unit)?)? = null
        val shown = mutableListOf<PixelBox>()
        var highlighted: PixelBox? = null
            private set
        var edits = 0
        var paymentNotices = 0
        var paymentSpeechStarted: (() -> Unit)? = null
        override fun clear() { card = null; choose = null; beginListening = null; highlighted = null }
        override fun card(card: ReserveCard, select: (Boolean) -> Unit, beginVoice: () -> ((String) -> Unit)?) {
            this.card = card
            choose = select
            beginListening = beginVoice
        }
        override fun edit() { edits++ }
        override fun paymentEntry(line: String, button: PixelBox, started: () -> Unit) {
            paymentNotices++
            paymentSpeechStarted = started
        }
        override fun highlight(box: PixelBox, step: String) { shown += box; highlighted = box }
    }

    private val display = Display()
    private var observed: BookingObservation? = null
    private var coordinator = BookingCoordinator(KorailV6.map, { observed }, { env }, display)

    private fun observe(vararg text: String, buttons: List<String> = emptyList()): BookingObservation {
        val labels = BookingLabels()
        text.forEach { assertTrue(labels.accept(it)) }
        buttons.forEachIndexed { index, value -> assertTrue(labels.accept(value, index, target.bounds)) }
        return requireNotNull(labels.finish(42, PixelBox(0, 0, 1080, 2400), emptyList()))
    }

    private fun seatPage(seat: String?) = observe(
        "좌석 선택", "순방향", "창측", "내측", seat?.let { "선택한 좌석 $it" } ?: "좌석 미확인",
        buttons = listOf("예매", "닫기"),
    )

    private fun toRealCard(
        seat: String? = "18호차 6C",
        updatedDate: String? = null,
        seatObservation: BookingObservation = seatPage(seat),
    ) {
        assertTrue(session.guideIntent("가상 요청", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
        sent.last().reply("OPEN_APP") {
            putJsonObject("app") { put("package", PrivacyGuard.RAIL) }
            putJsonObject("goal") {
                put("package", PrivacyGuard.RAIL)
                put("task", "book_ticket")
                putJsonObject("slots") { put("arrival", "대전"); put("date", "2026-12-24") }
            }
        }
        assertTrue(session.guideNext(frame, env))
        sent.last().guide()
        assertTrue(coordinator.attach(session, requireNotNull(session.bookingSlots)))
        val trains = listOf("이전날", "다음날", "조회옵션", "새로고침")
        listOf(
            observe("어디로 떠나볼까요?", buttons = listOf("열차 조회", "장바구니", "출발역 서울 선택됨",
                "도착역 대전 선택됨", "출발역 도착역 바꾸기", "가는날, 2026년 12월 24일(목) 12:00", "인원, 어른 1명, 버튼")),
            observe(buttons = trains + listOfNotNull(updatedDate)),
            observe("출발 시각 15:45", buttons = trains + listOf("좌석 선택", "바로 예매", "운행 정보", "일반실")),
            seatObservation,
        ).forEach { observed = it; coordinator.refresh() }
        assertEquals(3, sent.size)
        sent.last().reply("CONFIRM") {
            put("source", "MAP")
            putJsonObject("target") { put("idx", 0) }
            putJsonObject("confirm") { put("kind", "BOOK"); put("confirmId", "c313"); put("say", "확인") }
        }
        assertNotNull(display.card)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313ReadsCompositeKorailSeatLabelsAndKeepsTheCardBeforeApproval() {
        val seatObservation = observe(
            "좌석 선택", "창측 순방향 가상 좌석 A", "내측 순방향 가상 좌석 B",
            buttons = listOf("예매", "닫기"),
        )
        assertTrue(seatObservation.elements.none { "가상 좌석" in it.text })
        toRealCard(seatObservation = seatObservation)
        val pendingCard = display.card

        coordinator.refresh()

        assertSame(pendingCard, display.card)
        assertEquals(3, sent.size)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313ChangingSelectedCompositeSeatRequiresFreshApproval() {
        assertCompositeSeatChangeRequiresFreshApproval("")
    }

    @Test fun integrated313ChangingCompositeSeatWithSelectedSuffixRequiresFreshApproval() {
        assertCompositeSeatChangeRequiresFreshApproval(" 선택됨")
    }

    @Test fun integrated313ChangingCompositeSeatWithCommaSelectedSuffixRequiresFreshApproval() {
        assertCompositeSeatChangeRequiresFreshApproval(", 선택됨")
    }

    private fun assertCompositeSeatChangeRequiresFreshApproval(selectedSuffix: String) {
        fun compositeSeatPage(selectedSeat: String): BookingObservation {
            val labels = BookingLabels()
            assertTrue(labels.accept("좌석 선택"))
            for (seat in listOf("6A", "7A")) {
                val selected = seat == selectedSeat
                val suffix = if (selected) selectedSuffix else ""
                assertTrue(labels.accept("창측 순방향 18호차 $seat$suffix", selected = selected))
            }
            assertTrue(labels.accept("내측 순방향 18호차 6B"))
            listOf("예매", "닫기").forEachIndexed { index, label ->
                assertTrue(labels.accept(label, index, target.bounds))
            }
            return requireNotNull(labels.finish(42, PixelBox(0, 0, 1080, 2400), emptyList()))
        }

        toRealCard(seatObservation = compositeSeatPage("6A"))
        val oldPress = requireNotNull(display.choose)
        oldPress(true)
        allow313()
        assertEquals(target.bounds, display.highlighted)

        observed = compositeSeatPage("7A")
        coordinator.refresh()
        assertNull(display.highlighted)
        assertEquals(5, sent.size)
        assertFalse("confirmation" in sent.last().body)
        sent.last().reply("CONFIRM") {
            put("source", "MAP")
            putJsonObject("target") { put("idx", 0) }
            putJsonObject("confirm") { put("kind", "BOOK"); put("confirmId", "new"); put("say", "재확인") }
        }
        assertEquals("18호차 7A, 어른 1명", (display.card as ReserveCard.Journey).journey.seat)
        oldPress(true)
        assertEquals(5, sent.size)
        assertEquals(listOf(target.bounds), display.shown)

        requireNotNull(display.choose)(true)
        assertEquals(6, sent.size)
        assertNull(display.highlighted)
        allow313("new")
        assertEquals(target.bounds, display.highlighted)
        assertEquals(2, display.shown.size)
    }

    private fun allow313(id: String = "c313") = sent.last().reply("GUIDE") {
        put("source", "MAP")
        putJsonObject("target") { put("idx", 0); put("text", "예매") }
        put("tapPolicy", "CONFIRM_THEN_GUIDE")
        put("confirmedId", id)
    }

    @Test fun integrated313UsesLatestVisibleDateInsteadOfHomeOrGoal() {
        toRealCard(updatedDate = "가는날, 2026년 12월 25일(금) 12:00")
        val card = display.card as ReserveCard.Journey
        assertTrue("2026년 12월 25일(금) 15:45" in card.journey.lines())
    }

    @Test fun integrated313ApprovesOnceAndDoesNotSendJourney() {
        toRealCard()
        assertTrue(display.card.toString(), display.card is ReserveCard.Journey)
        val card = display.card as ReserveCard.Journey
        assertEquals("서울 → 대전\n2026년 12월 24일(목) 15:45\n18호차 6C, 어른 1명", card.journey.lines())
        val press = requireNotNull(display.choose)
        press(true)
        press(true)
        assertEquals(4, sent.size)
        assertEquals("YES", sent.last().body["confirmation"]!!.jsonObject["answer"]!!.jsonPrimitive.content)
        for (request in sent.drop(2)) for (secret in listOf("서울", "대전", "15:45", "6C", "어른", "12월"))
            assertFalse(secret in request.body.toString())
        assertTrue(display.shown.isEmpty())
        allow313()
        allow313()
        assertEquals(listOf(target.bounds), display.shown)
    }

    @Test fun integrated313MissingSeatUsesDirectCheckAndWaitNeverReplaysYes() {
        toRealCard(null)
        assertTrue(display.card is ReserveCard.Unreadable)
        display.choose!!(true)
        sent.last().waiting()
        assertTrue(display.shown.isEmpty())
        requireNotNull(tick).invoke()
        assertFalse("confirmation" in sent.last().body)
        allow313()
        assertEquals(1, display.shown.size)
    }

    @Test fun integrated313VoiceApprovalBeforeButtonSendsOneYes() {
        toRealCard()
        val heard = requireNotNull(display.beginListening!!())
        val press = display.choose!!
        heard("네, 맞아요")
        press(false)
        heard("네")

        assertEquals(4, sent.size)
        assertEquals("YES", sent.last().body["confirmation"]?.jsonObject?.get("answer")?.jsonPrimitive?.content)
        assertFalse(sent.last().body.toString().contains("맞아요"))
        assertTrue(display.shown.isEmpty())
        allow313()
        assertEquals(1, display.shown.size)
    }

    @Test fun integrated313ButtonApprovalBeforeVoiceSendsOneYes() {
        toRealCard()
        val heard = requireNotNull(display.beginListening!!())
        display.choose!!(true)
        heard("아니요")

        assertEquals(4, sent.size)
        assertEquals("YES", sent.last().body["confirmation"]?.jsonObject?.get("answer")?.jsonPrimitive?.content)
        assertEquals(0, display.edits)
    }

    @Test fun integrated313VoiceDeclineBeforeButtonSendsOneNo() {
        toRealCard()
        val heard = requireNotNull(display.beginListening!!())
        val press = display.choose!!
        heard("아니요")
        press(true)

        assertEquals(4, sent.size)
        assertEquals("NO", sent.last().body["confirmation"]?.jsonObject?.get("answer")?.jsonPrimitive?.content)
        assertEquals(1, display.edits)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313DirectCheckIgnoresVoiceYesAndAcceptsButton() {
        toRealCard(null)
        requireNotNull(display.beginListening!!())("네")
        assertEquals(3, sent.size)
        display.choose!!(true)
        assertEquals(4, sent.size)
        assertEquals("YES", sent.last().body["confirmation"]?.jsonObject?.get("answer")?.jsonPrimitive?.content)
    }

    @Test fun integrated313DiscardsVoiceAfterScreenChanges() {
        toRealCard()
        val heard = requireNotNull(display.beginListening!!())
        observed = seatPage("18호차 7D")
        coordinator.refresh()
        val requestCount = sent.size
        heard("네")
        assertEquals(requestCount, sent.size)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313EditSendsNoOnce() {
        toRealCard()
        val press = display.choose!!
        press(false)
        press(true)
        assertEquals(1, display.edits)
        assertEquals(4, sent.size)
        assertEquals("NO", sent.last().body["confirmation"]!!.jsonObject["answer"]!!.jsonPrimitive.content)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313EditedSeatRequiresFreshCardAndRejectsOldPress() {
        toRealCard()
        val old = display.choose!!
        old(false)
        sent.last().reply("STOP") { put("reason", "USER_DECLINED") }
        observed = seatPage("18호차 7D")
        coordinator.refresh()
        assertEquals(5, sent.size)
        assertFalse("confirmation" in sent.last().body)
        sent.last().reply("CONFIRM") {
            put("source", "MAP")
            putJsonObject("target") { put("idx", 0) }
            putJsonObject("confirm") { put("kind", "BOOK"); put("confirmId", "new"); put("say", "재확인") }
        }
        assertEquals("18호차 7D, 어른 1명", (display.card as ReserveCard.Journey).journey.seat)
        old(true)
        assertEquals(5, sent.size)
        display.choose!!(true)
        assertEquals("new", sent.last().body["confirmation"]!!.jsonObject["confirmId"]!!.jsonPrimitive.content)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313ScreenOffCancelsPendingApproval() {
        toRealCard()
        display.choose!!(true)
        coordinator.invalidate()
        assertTrue(sent.last().cancelled)
        allow313()
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313ChangedSeatBeforeTapDiscardsChoice() {
        toRealCard()
        observed = seatPage("18호차 7D")
        display.choose!!(true)
        assertEquals(3, sent.size)
        assertNull(display.card)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313DismissedCardCannotApprove() {
        toRealCard()
        val press = display.choose!!
        coordinator.invalidate()
        press(true)
        assertEquals(3, sent.size)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313WrongApprovalNeverHighlights() {
        toRealCard()
        display.choose!!(true)
        allow313("old")
        assertTrue(display.shown.isEmpty())
    }

    @Test fun integrated313LateResponseOnChangedWindowNeverHighlights() {
        toRealCard()
        display.choose!!(true)
        observed = observed!!.copy(window = 43)
        allow313()
        assertTrue(display.shown.isEmpty())
    }

    @Test fun protected313RecoverySpeaksOncePerFreshApprovalEvenWhenTheConfirmIdIsReused() {
        val spoken = mutableListOf<String>()
        val presenter = HighlightPresenter(object : HighlightDisplay {
            override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>) = true
            override fun hide() = Unit
        }) { step, _ -> spoken += step }
        var bookingStep = ""
        var area = Box(0f, 0f, 0f, 0f)
        val speakingDisplay = object : BookingDisplay by display {
            override fun clear() {
                display.clear()
                presenter.hide()
            }
            override fun highlight(box: PixelBox, step: String) {
                display.highlight(box, step)
                bookingStep = step
                area = Box(box.left.toFloat(), box.top.toFloat(), box.right.toFloat(), box.bottom.toFloat())
                presenter.show(step, area, "예매 버튼을 눌러 주세요.")
            }
        }
        coordinator = BookingCoordinator(KorailV6.map, { observed }, { env }, speakingDisplay)
        toRealCard()
        requireNotNull(display.choose)(true)
        allow313()
        assertEquals(1, spoken.size)

        val slots = requireNotNull(session.bookingSlots)
        for ((index, protectionLabel) in listOf("비밀번호", "결제할 티켓").withIndex()) {
            val before = sent.size
            val approval = sent.last()
            session.protectScreen(blockedWindow = observed!!.window, deviceDetected = true)
            coordinator.close()
            assertTrue(session.isProtected)
            assertNull(display.highlighted)
            observed = BookingObservation(observed!!.window, listOf(UiText("TEXT", protectionLabel)), null)
            assertFalse(coordinator.recoverProtection(session, slots))
            assertEquals(before, sent.size)
            assertEquals(index + 1, spoken.size)

            val bounds = PixelBox(350, 600 + 100 * index, 700, 680 + 100 * index)
            observed = seatPage("18호차 ${7 + index}D").copy(window = 43 + index, target = bounds)
            assertTrue(coordinator.recoverProtection(session, slots))
            coordinator.refresh()
            val request = sent.last()
            assertEquals(before + 1, sent.size)
            assertEquals(approval.body["sessionId"], request.body["sessionId"])
            assertNotEquals(approval.body["snapshotId"], request.body["snapshotId"])
            request.reply("CONFIRM") {
                put("source", "MAP")
                putJsonObject("target") { put("idx", 0) }
                putJsonObject("confirm") { put("kind", "BOOK"); put("confirmId", "c313"); put("say", "다시 확인") }
            }
            assertNotNull(display.card)
            assertNull(display.highlighted)
            assertEquals(index + 1, spoken.size)
            requireNotNull(display.choose)(true)
            allow313()
            assertEquals(bounds, display.highlighted)
            assertEquals(index + 2, spoken.size)

            repeat(2) { coordinator.refresh() }
            assertTrue(presenter.show(bookingStep, area, "예매 버튼을 눌러 주세요."))
            presenter.scrollStarted()
            presenter.scrollSettled()
            assertTrue(presenter.show(bookingStep, area, "예매 버튼을 눌러 주세요."))
            assertEquals(index + 2, spoken.size)
            assertEquals(before + 2, sent.size)
        }
        assertEquals(3, spoken.distinct().size)
    }

    @Test fun protected313RecoveryRequiresFreshApprovalAtNewBounds() {
        toRealCard()
        val oldChoice = requireNotNull(display.choose)
        oldChoice(true)
        val approval = sent.last()
        allow313()
        assertEquals(listOf(target.bounds), display.shown)

        session.protectScreen(blockedWindow = 42, deviceDetected = true)
        coordinator.close()
        assertNull(display.card)
        val count = sent.size
        oldChoice(true)
        observed = BookingObservation(42, listOf(UiText("TEXT", "결제할 티켓")), null)
        assertFalse(coordinator.recoverProtection(session, requireNotNull(session.bookingSlots)))
        approval.reply("GUIDE") { putJsonObject("target") { put("idx", 0) } }
        assertEquals(count, sent.size)
        assertEquals(listOf(target.bounds), display.shown)

        val newBounds = PixelBox(350, 600, 700, 680)
        observed = seatPage("18호차 7D").copy(window = 43, target = newBounds)
        assertTrue(coordinator.recoverProtection(session, requireNotNull(session.bookingSlots)))
        coordinator.refresh()
        val request = sent.last()
        assertEquals(count + 1, sent.size)
        assertEquals(approval.body["sessionId"], request.body["sessionId"])
        assertNotEquals(approval.body["requestId"], request.body["requestId"])
        assertNotEquals(approval.body["snapshotId"], request.body["snapshotId"])
        assertFalse("confirmation" in request.body)
        assertEquals(listOf(target.bounds), display.shown)

        request.reply("CONFIRM") {
            put("source", "MAP")
            putJsonObject("target") { put("idx", 0) }
            putJsonObject("confirm") { put("kind", "BOOK"); put("confirmId", "fresh"); put("say", "다시 확인") }
        }
        requireNotNull(display.choose)(true)
        allow313("fresh")
        assertEquals(listOf(target.bounds, newBounds), display.shown)
    }

    @Test fun protectionCancelsApprovalRereadWhileCardWindowIsClosing() {
        coordinator = BookingCoordinator(KorailV6.map, { observed }, { env }, display, settleCardWindow = true)
        toRealCard()
        requireNotNull(display.choose)(true)
        assertNull(display.card)
        assertEquals(3, sent.size)
        val deferred = requireNotNull(tick)

        session.protectScreen(blockedWindow = 42, deviceDetected = true)
        coordinator.close()
        deferred()
        assertEquals(3, sent.size)
        assertTrue(display.shown.isEmpty())
    }

    @Test fun paymentEntryIsOfferedOnceAndOnlyStartedSpeechCounts() {
        toRealCard()
        observed = observe("승차권 예약이 완료되었습니다", buttons = listOf("결제"))
        repeat(2) { coordinator.refresh() }
        assertEquals(1, display.paymentNotices)
        assertFalse(coordinator.paymentEntrySpoken)
        val started = requireNotNull(display.paymentSpeechStarted)
        started()
        assertTrue(coordinator.paymentEntrySpoken)
        assertEquals(3, sent.size)
        assertTrue(display.shown.isEmpty())

        coordinator.close()
        started()
        assertFalse(coordinator.paymentEntrySpoken)
    }

    @Test fun integrated313BlockedOrAmbiguousTargetIsRejected() {
        val labels = BookingLabels()
        assertFalse(labels.accept("카드번호"))
        val bounds = target.bounds
        val viewport = PixelBox(0, 0, 1080, 2400)
        labels.accept("예매", 1, bounds)
        assertNull(labels.finish(1, viewport, listOf(bounds)))
        labels.accept("예매", 2, bounds)
        assertNull(labels.finish(1, viewport, emptyList()))
    }

    private fun paymentNotice(signal: String? = null, full: Boolean = false, reverse: Boolean = false,
        covered: Boolean = false, window: Int = 43): PaymentNotice? {
        val source = KorailV6.map
        val map = if (full) source else source.copy(screens = source.screens.filter {
            it.key in setOf("K6P_PAYMENT", "K0N_NOTICE")
        })
        val box = PixelBox(10, 300, 300, 380)
        val labels = PaymentNotice.Collector()
        val markers = listOf("결제할 티켓", "닫기")
        for (value in (if (reverse) markers.reversed() else markers) + listOfNotNull("가상정보987654", signal)) {
            val button = value == "닫기"
            if (!labels.accept(value, if (button) 2 else null, if (button) box else null)) break
        }
        return labels.finish(map, window, PixelBox(0, 0, 1080, 2400), if (covered) listOf(box) else emptyList())
    }

    @Test fun paymentTieAllowsOnlyVisibleCloseAndNoPrivateText() {
        open()
        val guide = ContinuousGuide { KorailV6.map }
        assertTrue(guide.start("book_ticket", emptyMap()))
        val owner = requireNotNull(session.bindBooking(guide, { null }, { commands.add(it) }))
        val notice = requireNotNull(paymentNotice())
        assertFalse(session.askAboutClose(owner, env, notice, { paymentNotice(window = 44) }) { fail() })
        assertTrue(session.askAboutClose(owner, env, notice, { paymentNotice(reverse = true) }) { fail() })
        assertEquals(2, sent.size)
        val body = sent.last().body
        val screen = body.getValue("screen").jsonObject
        assertEquals(1, screen.size)
        val element = screen.getValue("elements").jsonArray.single().jsonObject
        assertEquals("닫기", element.getValue("text").jsonPrimitive.content)
        assertEquals(6, element.size)
        assertFalse(listOf("987654", "결제할", "image", "confirmation", "input").any { it in body.toString() })
        owner.onScreen(listOf(UiText("TEXT", "카드번호")))
        assertTrue(sent.last().cancelled)
        sent.last().reply("STOP") { put("reason", "SENSITIVE_SCREEN") }
        assertFalse(session.askAboutClose(owner, env, notice, { notice }) { fail() })
        assertEquals(2, sent.size)
    }

    @Test fun confirmedPaymentOrObscuredCloseNeverCreatesNotice() {
        assertNull(paymentNotice(full = true))
        assertNull(paymentNotice(covered = true))
        for (signal in listOf("보안 키패드", "결제수단", "비밀번호", "본인 인증", "예매"))
            assertNull(paymentNotice(signal))
        assertFalse(StationGuard(false).acceptLabel("결제할 티켓", true))
    }

    @Test fun bookingPaymentTieClearsOldCardAndSendsOnlyOneMaskedInquiry() {
        toRealCard()
        val oldChoice = requireNotNull(display.choose)
        val notice = requireNotNull(paymentNotice())
        var beforeRequest = 0
        fun inspect() = coordinator.inspectPaymentNotice(session, notice, { paymentNotice() }, { beforeRequest++ }) { fail() }

        assertTrue(inspect())
        assertNull(display.card)
        assertTrue(inspect())
        oldChoice(true)
        assertEquals(1, beforeRequest)
        assertEquals(4, sent.size)
        val inquiry = sent.last()
        val element = inquiry.body.getValue("screen").jsonObject.getValue("elements").jsonArray.single().jsonObject
        assertEquals("닫기", element.getValue("text").jsonPrimitive.content)
        assertFalse(listOf("987654", "결제할", "image", "confirmation", "input").any { it in inquiry.body.toString() })
        inquiry.reply("GUIDE") {
            put("source", "MAP")
            put("tapPolicy", "GUIDE")
            putJsonObject("target") { put("idx", 0) }
        }
        assertTrue(display.shown.isEmpty())
    }

    @Test fun protectedInputNeverEvaluatesText() {
        var reads = 0
        for (blocked in listOf(PrivacyGuard.sensitive(true, false, false),
            PrivacyGuard.sensitive(false, true, false), PrivacyGuard.sensitive(false, false, true))) {
            assertNull(PrivacyGuard.readLabels(blocked) { reads++; "가상 입력" })
        }
        assertEquals(0, reads)
        assertEquals("닫기", PrivacyGuard.readLabels(false) { reads++; "닫기" })
        assertEquals(1, reads)
    }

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

    private fun confirmAndOpen() {
        askForConfirmation()
        assertTrue(session.guideIntent("YES", GuideInput.BUTTON, supportedPackages))
        sent.last().reply("OPEN_APP") {
            railGoal("대전")
            putJsonObject("app") { put("package", PrivacyGuard.RAIL) }
        }
        assertTrue(results.last().first is GuideAction.OpenApp)
        assertNull(session.pendingQuestion)
    }

    @Test fun noticeCannotOverwriteConfirmedDestination() {
        confirmAndOpen()
        val before = requireNotNull(session.currentGoal)
        assertTrue(session.guideIntent("글자 크기", GuideInput.TEXT, supportedPackages))
        sent.last().reply("GUIDE") {
            railGoal("부산")
            putJsonArray("notices") { addJsonObject { put("reason", "DEVICE_SETTING"); put("text", "설정 안내") } }
        }
        val notice = results.last().first as GuideAction.Notify
        assertNull(notice.goal)
        assertEquals(listOf("설정 안내"), notice.messages)
        assertSame(before, session.currentGoal)
    }

    @Test fun noticeKeepsQuestionAndAnswerUsesSameSession() {
        askForConfirmation()
        val question = requireNotNull(session.pendingQuestion)
        assertTrue(session.guideIntent("소리", GuideInput.TEXT, supportedPackages))
        sent.last().reply("GUIDE") {
            railGoal("부산")
            putJsonArray("notices") { addJsonObject { put("reason", "DEVICE_SETTING"); put("text", "설정 안내") } }
        }
        assertSame(question, session.pendingQuestion)
        assertNull(session.currentGoal)
        assertFalse(session.guideNext(frame, env))
        assertTrue(session.guideIntent("YES", GuideInput.BUTTON, supportedPackages))
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
        assertFalse(session.guideIntent("네", GuideInput.VOICE, supportedPackages))
        sent.last().changed("대전")
        assertNull(session.pendingQuestion)
        assertTrue(session.guideNext(frame, env))
    }

    private fun reachClarifyLimit() {
        assertTrue(session.guideIntent("그거 해 줘", GuideInput.VOICE, supportedPackages))
        sent.last().clarifyLimit()
    }

    private fun Sent.clarifyLimit() = reply("ASK") {
        put("reason", "CLARIFY_LIMIT")
        putJsonObject("ask") {
            put("type", "QUESTION")
            put("text", "눌러서 골라 주세요")
            putJsonArray("options") { add("코레일톡"); add("배달의민족"); add("카카오톡") }
        }
    }

    private fun pick(text: String, type: GuideInput = GuideInput.BUTTON) =
        session.guideIntent(text, type, supportedPackages)

    @Test fun clarifyLimitSendsOnlyAShownButton() {
        reachClarifyLimit()
        assertEquals(listOf("코레일톡", "배달의민족"), session.pickOptions)
        assertFalse("말하기", pick("코레일톡", GuideInput.VOICE))
        assertFalse("글자 쓰기", pick("코레일톡", GuideInput.TEXT))
        assertFalse("없는 후보", pick("유튜브"))
        assertFalse("보이지 않은 세 번째 후보", pick("카카오톡"))
        assertEquals("막힌 답은 서버로 가지 않는다", 1, sent.size)

        assertTrue(pick("배달의민족"))
        val input = sent.last().body.getValue("input").jsonObject
        assertEquals(JsonPrimitive("BUTTON"), input["type"])
        assertEquals(JsonPrimitive("배달의민족"), input["value"])
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
    }

    @Test fun clarifyLimitChoiceIsSentOnceEvenAfterAnInterruption() {
        reachClarifyLimit()
        assertTrue(pick("코레일톡"))
        assertFalse(pick("코레일톡"))
        assertFalse(pick("배달의민족"))
        session.interrupt()
        assertTrue(session.resume())
        assertEquals(emptyList<String>(), session.pickOptions)
        assertFalse("서버가 이미 받았을 수 있다", pick("코레일톡"))
        assertEquals(2, sent.size)
    }

    @Test fun clarifyLimitButtonsSurviveAMenuVisitBeforeChoosing() {
        reachClarifyLimit()
        session.interrupt()
        assertFalse(pick("코레일톡"))
        assertTrue(session.resume())
        assertFalse(pick("코레일톡", GuideInput.TEXT))
        assertTrue(pick("코레일톡"))
    }

    @Test fun nextClarifyLimitQuestionCanBeAnsweredAgain() {
        reachClarifyLimit()
        assertTrue(pick("코레일톡"))
        sent.last().clarifyLimit()
        assertTrue(pick("배달의민족"))
        assertEquals(3, sent.size)
    }

    private fun Sent.notice() = reply("GUIDE") {
        putJsonArray("notices") { addJsonObject { put("reason", "DEVICE_SETTING"); put("text", "설정 안내") } }
    }

    @Test fun noticeAfterAChoiceNeverReopensTheSameButtons() {
        reachClarifyLimit()
        assertTrue(pick("코레일톡"))
        sent.last().notice()
        assertEquals("알림은 보여 준다", listOf("설정 안내"), (results.last().first as GuideAction.Notify).messages)
        assertEquals(emptyList<String>(), session.pickOptions)
        for (type in GuideInput.entries) assertFalse("같은 후보", pick("코레일톡", type))
        assertFalse("다른 후보", pick("배달의민족"))
        session.interrupt()
        assertTrue(session.resume())
        assertFalse("메뉴에서 돌아온 뒤", pick("코레일톡"))
        assertEquals("알림 뒤 추가 요청 0건", 2, sent.size)

        session.guideEnd()
        assertEquals("안내는 끝낼 수 있다", 3, sent.size)
        assertTrue(errors.isEmpty())
    }

    @Test fun newQuestionWithANoticeTakesOneChoice() {
        reachClarifyLimit()
        assertTrue(pick("코레일톡"))
        sent.last().reply("ASK") {
            put("reason", "CLARIFY_LIMIT")
            putJsonArray("notices") { addJsonObject { put("reason", "DEVICE_SETTING"); put("text", "설정 안내") } }
            putJsonObject("ask") {
                put("type", "QUESTION"); put("text", "어디로 가세요?")
                putJsonArray("options") { add("부산"); add("대전") }
            }
        }
        assertEquals(listOf("부산", "대전"), session.pickOptions)
        val before = sent.size
        assertTrue(pick("부산"))
        assertFalse(pick("부산"))
        assertFalse(pick("대전"))
        assertEquals("새 질문의 답 1건", before + 1, sent.size)
        assertEquals(JsonPrimitive("부산"), sent.last().body.getValue("input").jsonObject["value"])
    }

    @Test fun clarifyLimitWithoutCandidatesEndsWithoutAnotherRequest() {
        reachClarifyLimit()
        assertTrue(pick("코레일톡"))
        val last = sent.last()
        last.reply("STOP") { put("reason", "CLARIFY_LIMIT"); put("say", "잘 알아듣지 못했어요") }

        val stop = results.last().first as GuideAction.Stop
        assertTrue(stop.limitReached)
        assertEquals("잘 알아듣지 못했어요", stop.say)
        assertNull(session.pendingQuestion)
        assertNull(session.pickOptions)
        for (type in GuideInput.entries) assertFalse(pick("코레일톡", type))
        assertFalse(session.guideNext(frame, env))

        val count = results.size
        last.clarifyLimit()
        assertEquals("늦게 다시 온 답은 쓰지 않는다", count, results.size)
        session.guideEnd()
        assertEquals("서버가 이미 끝낸 안내에 종료를 또 보내지 않는다", 2, sent.size)
        assertTrue(errors.isEmpty())
    }

    private fun JsonObjectBuilder.trip(arrival: String, date: String? = "2026-12-30") = putJsonObject("goal") {
        put("package", PrivacyGuard.RAIL)
        put("task", "book_ticket")
        putJsonObject("slots") {
            put("departure", "서울"); put("arrival", arrival); put("passengers", 2)
            if (date != null) put("date", date)
        }
    }

    private fun Sent.askTrip(type: String, arrival: String, date: String? = "2026-12-30", limit: Boolean = false) = reply("ASK") {
        if (limit) put("reason", "CLARIFY_LIMIT")
        trip(arrival, date)
        putJsonObject("ask") {
            put("type", type); put("text", "질문")
            if (limit) putJsonArray("options") { add("부산"); add("부산진") }
        }
    }

    /** 서울에서 대전 가는 여정을 고치다가 되묻기 한도에 닿아 「부산」 버튼을 누른 상태 */
    private fun pickBusanAtTheLimit() {
        assertTrue(pick("대전 가는 표", GuideInput.VOICE))
        sent.last().askTrip("CONFIRM", "대전")
        assertTrue(pick("거기 말고", GuideInput.VOICE))
        sent.last().askTrip("QUESTION", "대전", limit = true)
        assertTrue(pick("부산"))
    }

    @Test fun pickedArrivalKeepsTheRestOfTheTrip() {
        pickBusanAtTheLimit()
        sent.last().askTrip("CONFIRM", "부산")
        assertTrue(pick("YES"))
        sent.last().reply("OPEN_APP") {
            trip("부산")
            putJsonObject("app") { put("package", PrivacyGuard.RAIL) }
        }
        assertEquals(mapOf("departure" to "서울", "arrival" to "부산", "date" to "2026-12-30", "passengers" to "2"),
            session.currentGoal!!.getValue("slots").jsonObject.mapValues { it.value.jsonPrimitive.content })
        assertTrue(errors.isEmpty())
    }

    @Test fun pickedArrivalReplyThatDropsTheDateIsRefused() {
        pickBusanAtTheLimit()
        val shown = results.size
        sent.last().askTrip("CONFIRM", "부산", date = null)
        assertEquals("날짜가 사라진 목표는 보여 주지 않는다", shown, results.size)
        assertEquals(1, errors.size)
        assertNull(session.currentGoal)
    }

    @Test fun lateRepliesNeverReplaceThePickedAnswer() {
        pickBusanAtTheLimit()
        val question = sent[1]
        val choice = sent.last()
        val shown = results.size
        question.askTrip("CONFIRM", "대전")
        assertEquals("고른 뒤 늦게 온 옛 질문의 답", shown, results.size)

        choice.waiting()
        tick!!()
        val poll = sent.last()
        assertEquals(choice.body["utteranceId"], poll.body["utteranceId"])
        choice.askTrip("CONFIRM", "대전")
        assertEquals("다시 물은 뒤 늦게 온 첫 답", shown, results.size)

        poll.askTrip("CONFIRM", "부산")
        assertEquals(shown + 1, results.size)
        question.askTrip("CONFIRM", "대전")
        choice.askTrip("CONFIRM", "대전")
        assertEquals("답이 정해진 뒤 온 옛 답", shown + 1, results.size)
        assertTrue(errors.isEmpty())
    }

    @Test fun lateReplyAfterAnInterruptionIsDropped() {
        pickBusanAtTheLimit()
        val shown = results.size
        session.interrupt()
        sent.last().askTrip("CONFIRM", "대전")
        assertTrue(session.resume())
        sent.last().askTrip("CONFIRM", "대전")
        assertEquals(shown, results.size)
    }

    // 폰의 대화 기억(APP-09-07)은 아직 없다. 기억을 거부한 때와 같이 지난 대화를 싣지 않는지 본다.
    @Test fun newGuideNeverCarriesThePreviousConversation() {
        pickBusanAtTheLimit()
        session.guideEnd()
        val before = sent.size

        val fresh = testSession(enableScroll = true)
        assertTrue(fresh.guideIntent("기차표", GuideInput.VOICE, supportedPackages))
        assertEquals(before + 1, sent.size)
        val body = sent.last().body
        assertEquals(setOf("sessionId", "requestId", "utteranceId", "installedApps", "input"), body.keys)
        assertEquals(JsonNull, body["sessionId"])
        assertEquals(setOf("type", "text"), body.getValue("input").jsonObject.keys)
        for (old in listOf("부산", "대전", "거기 말고")) assertFalse(old, body.toString().contains(old))
        assertNull(fresh.currentGoal)
        assertNull(fresh.pendingQuestion)
    }

    @Test fun ordinaryQuestionStillAcceptsVoiceAndText() {
        assertTrue(pick("그거 해 줘", GuideInput.VOICE))
        sent.last().reply("ASK") {
            putJsonObject("ask") {
                put("type", "QUESTION"); put("text", "어떤 앱인가요?")
                putJsonArray("options") { add("코레일톡") }
            }
        }
        assertNull(session.pickOptions)
        assertTrue(pick("유튜브", GuideInput.TEXT))
    }

    @Test fun noticeEchoingEditDoesNotCommitBeforeConfirmation() {
        confirmAndOpen()
        val previous = requireNotNull(session.currentGoal)
        assertTrue(session.guideIntent("부산으로 변경", GuideInput.TEXT, supportedPackages))
        sent.last().reply("ASK") {
            railGoal("부산")
            putJsonObject("ask") { put("type", "CONFIRM"); put("text", "부산인가요?") }
        }
        assertTrue(session.guideIntent("소리", GuideInput.TEXT, supportedPackages))
        sent.last().reply("GUIDE") {
            railGoal("부산")
            putJsonArray("notices") { addJsonObject { put("reason", "DEVICE_SETTING"); put("text", "설정 안내") } }
        }
        assertSame(previous, session.currentGoal)
        assertNull((results.last().first as GuideAction.Notify).goal)
        assertNotNull(session.pendingQuestion)
        assertTrue(session.guideIntent("NO", GuideInput.BUTTON, supportedPackages))
        sent.last().changed("대전")
        assertEquals(previous, session.currentGoal)
        assertNull(session.pendingQuestion)
        assertTrue(session.guideNext(frame, env))
    }

    @Test fun mismatchedAppAfterWaitCannotOpenOrSendScreen() {
        confirmAndOpen()
        val previous = requireNotNull(session.currentGoal)
        assertTrue(session.guideIntent("다시", GuideInput.TEXT, supportedPackages))
        sent.last().waiting()
        tick!!()
        sent.last().reply("OPEN_APP") {
            railGoal("대전")
            putJsonObject("app") { put("package", "com.sampleapp") }
        }
        assertSame(previous, session.currentGoal)
        assertEquals(1, errors.size)
        assertEquals(1, results.count { it.first is GuideAction.OpenApp })
        assertFalse(session.guideNext(frame, env))
    }

    @Test fun unconfirmedResumeCannotReplaceActiveGoal() {
        confirmAndOpen()
        val previous = requireNotNull(session.currentGoal)
        assertTrue(session.guideIntent("다시", GuideInput.TEXT, supportedPackages))
        sent.last().changed("부산")
        assertSame(previous, session.currentGoal)
        assertEquals(1, errors.size)
        assertTrue(results.none { it.first is GuideAction.Notify })
        assertFalse(session.guideNext(frame, env))
    }

    private fun open(type: GuideInput = GuideInput.TEXT, arrival: String? = null) {
        assertTrue(session.guideIntent("기차표 예매", type, setOf(PrivacyGuard.RAIL, "other.package")))
        sent.last().reply("OPEN_APP") {
            putJsonObject("app") { put("package", PrivacyGuard.RAIL) }
            arrival?.let { railGoal(it) }
        }
        assertTrue(results.last().first is GuideAction.OpenApp)
    }

    private fun Sent.scroll() = reply("GUIDE") {
        put("source", "MAP")
        putJsonObject("scroll") { put("dir", "NEXT"); put("mode", "USER") }
    }

    private fun startScroll(): ScrollTurn {
        open()
        assertTrue(session.guideNext(frame, env))
        sent.last().scroll()
        assertTrue(results.last().first is GuideAction.Scroll)
        return requireNotNull(session.scrollTurn).also {
            assertEquals(sent.last().body["requestId"], JsonPrimitive(it.requestId))
            assertEquals(sent.last().body["snapshotId"], JsonPrimitive(it.snapshotId))
        }
    }

    private fun verifySettledReport(changed: Boolean) {
        val jobs = mutableListOf<() -> Unit>()
        var screen = PositionSamples.screen
        val tracker = RailScreenTracker({ true }, { screen }, RetryTimer { ms, task ->
            assertEquals(200L, ms)
            jobs += task
            Cancelable {}
        }) {}
        val home = requireNotNull(tracker.readHome())
        open()
        assertTrue(session.guideNext(home, env))
        sent.last().scroll()
        val turn = requireNotNull(session.scrollTurn)
        assertTrue(tracker.observeServerScroll(home, turn.snapshotId) { outcome ->
            assertTrue(session.finishScroll(turn, outcome, tracker.latestHome, env))
        })
        assertTrue(tracker.routeScrollEvent(PrivacyGuard.RAIL, home.window, true, false))
        screen = if (changed) screen.copy(hits = screen.hits +
            ButtonHit(RailControl.DATE, 4, PixelBox(10, 400, 150, 450)))
        else PositionSamples.withFrom(PositionSamples.button.copy(bounds = PixelBox(10, 180, 120, 240)))
        jobs.first()()
        assertEquals(2, sent.size)
        jobs.last()()
        jobs.last()()
        assertEquals(3, sent.size)
        val body = sent.last().body
        assertEquals(JsonPrimitive(if (changed) "NONE" else "NO_MOVE"), body["stuck"])
        assertEquals(changed, body["snapshotId"] != JsonPrimitive(turn.snapshotId))
        assertNotEquals(JsonPrimitive(turn.requestId), body["requestId"])
        assertEquals(PayloadValidator.screen(requireNotNull(tracker.latestHome),
            PayloadValidator.Contract.BUTTONS_ONLY), body["screen"])
        assertNull(session.scrollTurn)
    }

    @Test fun settledChangedListSendsOneNewSnapshot() = verifySettledReport(true)

    @Test fun settledSameControlsSendFreshBoundsWithNoMove() = verifySettledReport(false)

    @Test fun foreignWindowDiscardsTurnAndRejectsLateResult() {
        val turn = startScroll()
        assertFalse(session.finishScroll(turn, ScrollOutcome.NoMovement, frame.copy(window = 2), env))
        assertNull(session.scrollTurn)
        assertFalse(session.finishScroll(turn, ScrollOutcome.NoMovement, frame, env))
        assertEquals(2, sent.size)
    }

    @Test fun scrollChangedListUsesSettledFrameAndNewIdsOnce() {
        val turn = startScroll()
        val initial = sent.last().body
        val updated = frame.copy(buttons = frame.buttons + (RailControl.TO to listOf(210, 30, 310, 80)),
            childBounds = emptyMap())
        assertTrue(session.guideAfterScroll(turn, "new-screen", "engine-result", "NONE", updated, env))
        assertFalse(session.guideAfterScroll(turn, "new-screen", "engine-result", "NONE", updated, env))
        assertEquals(3, sent.size)
        val next = sent.last()
        assertEquals("/v1/guide/next", next.request.url.encodedPath)
        assertEquals(JsonPrimitive("new-screen"), next.body["snapshotId"])
        assertNotEquals(initial["snapshotId"], next.body["snapshotId"])
        assertEquals(JsonPrimitive("engine-result"), next.body["requestId"])
        assertEquals(JsonPrimitive("NONE"), next.body["stuck"])
        assertEquals(PayloadValidator.screen(updated, PayloadValidator.Contract.BUTTONS_ONLY), next.body["screen"])
        next.guide()
        assertSame(updated, results.last().second)
        assertFalse(session.guideAfterScroll(turn, "late", "engine-result", "NONE", frame, env))
    }

    @Test fun scrollNoMoveKeepsSnapshotAndHandsOffDirectSelection() {
        val turn = startScroll()
        val old = sent.last()
        assertTrue(session.guideAfterScroll(turn, turn.snapshotId, "engine-result", "NO_MOVE", frame, env))
        val next = sent.last()
        assertEquals(old.body["snapshotId"], next.body["snapshotId"])
        assertEquals(JsonPrimitive("engine-result"), next.body["requestId"])
        assertEquals(JsonPrimitive("NO_MOVE"), next.body["stuck"])
        next.reply("PICK_BY_USER") { put("reason", "AI_UNSURE") }
        assertTrue(results.last().first is GuideAction.PickByUser)
        assertNull(session.scrollTurn)
        assertEquals(3, sent.size)
    }

    @Test fun scrollTransportRetryPreservesWholeRequestAndDropsLateCallbacks() {
        val turn = startScroll()
        assertTrue(session.guideAfterScroll(turn, turn.snapshotId, "engine-result", "NO_MOVE", frame, env))
        val lost = sent.last()
        assertEquals(JsonPrimitive("engine-result"), lost.body["requestId"])
        lost.callback(Result.failure(java.net.SocketTimeoutException()))
        assertTrue(canRetry)
        assertEquals(3, sent.size)
        assertTrue(session.retryBusy())
        assertFalse(session.retryBusy())
        assertEquals(lost.body, sent.last().body)
        lost.scroll()
        assertNull(session.scrollTurn)
        sent.last().reply("ASK") {
            putJsonObject("ask") { put("type", "CLARIFY"); put("text", "이름을 다시 알려주세요") }
        }
        assertTrue(results.last().first is GuideAction.Ask)
        assertEquals(4, sent.size)
    }

    @Test fun scrollBusyReusesIdsButWaitPollGetsANewRequest() {
        val turn = startScroll()
        assertTrue(session.guideAfterScroll(turn, "screen2", "engine-result", "NONE", frame, env))
        val first = sent.last()
        assertEquals(JsonPrimitive("engine-result"), first.body["requestId"])
        first.http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
        assertFalse(session.retryBusy())
        assertEquals(2000L, delayMs)
        tick!!()
        assertTrue(session.retryBusy())
        assertEquals(first.body, sent.last().body)
        sent.last().waiting()
        tick!!()
        val poll = sent.last()
        assertEquals(JsonPrimitive("WAITING"), poll.body["stuck"])
        assertEquals(first.body["snapshotId"], poll.body["snapshotId"])
        assertNotEquals(first.body["requestId"], poll.body["requestId"])
        poll.guide()
        assertTrue(results.last().first is GuideAction.Highlight)
        assertEquals(5, sent.size)
    }

    @Test fun scrollResultRequiresNewEngineIdWithoutFallback() {
        open()
        for (invalid in listOf("", "   ", "x".repeat(65), null)) {
            assertTrue(session.guideNext(frame, env))
            sent.last().scroll()
            val turn = requireNotNull(session.scrollTurn)
            val count = sent.size
            assertFalse(session.guideAfterScroll(turn, "changed", invalid ?: turn.requestId, "NONE", frame, env))
            assertNull(session.scrollTurn)
            assertEquals(count, sent.size)
        }
    }

    @Test fun scrollOrderAfterWaitUsesPollIdAndRejectsWrongReplyId() {
        open()
        session.guideNext(frame, env)
        val initial = sent.last()
        initial.waiting()
        tick!!()
        val poll = sent.last()
        poll.scroll()
        val turn = requireNotNull(session.scrollTurn)
        assertNotEquals(initial.body["requestId"], JsonPrimitive(turn.requestId))
        assertEquals(poll.body["requestId"], JsonPrimitive(turn.requestId))
        assertTrue(session.guideAfterScroll(turn, "new", "engine-id", "NONE", frame, env))
        val count = results.size
        sent.last().reply("GUIDE") {
            put("requestId", turn.requestId)
            putJsonObject("scroll") { put("dir", "NEXT") }
        }
        assertEquals(count, results.size)
        assertNull(session.scrollTurn)
        assertEquals(1, errors.size)
    }

    @Test fun scrollInvalidOrReplayedDecisionsNeverSend() {
        val first = startScroll()
        assertFalse(session.guideAfterScroll(first, "wrong", "engine-result", "NO_MOVE", frame, env))
        assertFalse(session.guideAfterScroll(first, first.snapshotId, "engine-result", "NO_MOVE", frame, env))
        for (kind in listOf("NONE", "WAITING", "OTHER")) {
            assertTrue(session.guideNext(frame, env))
            sent.last().scroll()
            val turn = requireNotNull(session.scrollTurn)
            assertFalse(session.guideAfterScroll(turn, turn.snapshotId, "engine-result", kind, frame, env))
        }
        assertEquals(5, sent.size)
    }

    @Test fun scrollCancelWindowChangeAndStopDiscardReports() {
        var turn = startScroll()
        session.cancelScroll(turn)
        assertFalse(session.guideAfterScroll(turn, "next", "engine-result", "NONE", frame, env))
        session.guideNext(frame, env)
        sent.last().scroll()
        turn = requireNotNull(session.scrollTurn)
        assertFalse(session.guideAfterScroll(turn, "next", "engine-result", "NONE", frame.copy(window = 2), env))
        session.guideNext(frame, env)
        sent.last().scroll()
        turn = requireNotNull(session.scrollTurn)
        session.screenChanged()
        assertFalse(session.guideAfterScroll(turn, "next", "engine-result", "NONE", frame, env))
        session.guideNext(frame, env)
        sent.last().scroll()
        turn = requireNotNull(session.scrollTurn)
        session.guideEnd()
        assertFalse(session.guideAfterScroll(turn, "next", "engine-result", "NONE", frame, env))
        assertEquals(4, sent.count { it.request.url.encodedPath.endsWith("/next") })
    }

    @Test fun scrollRetryExpiresOnScreenChange() {
        val turn = startScroll()
        session.guideAfterScroll(turn, "next", "engine-result", "NONE", frame, env)
        sent.last().callback(Result.failure(java.io.IOException()))
        session.screenChanged()
        assertFalse(canRetry)
        assertFalse(session.retryBusy())
        assertEquals(3, sent.size)
    }

    @Test fun scrollDisabledCannotReportEvenWhenServerRequestsIt() {
        val disabled = testSession(enableScroll = false)
        assertTrue(disabled.guideIntent("테스트", GuideInput.TEXT, supportedPackages))
        sent.last().reply("OPEN_APP") { putJsonObject("app") { put("package", PrivacyGuard.RAIL) } }
        assertTrue(disabled.guideNext(frame, env))
        sent.last().scroll()
        assertNull(disabled.scrollTurn)
        val fake = ScrollTurn(sent.last().body.getValue("snapshotId").jsonPrimitive.content, "fake-order", frame.window)
        assertFalse(disabled.guideAfterScroll(fake, fake.snapshotId, "engine-result", "NO_MOVE", frame, env))
        assertEquals(2, sent.size)
    }

    @Test fun scrollOldTurnCannotConsumeLaterInstruction() {
        val old = startScroll()
        assertTrue(session.guideAfterScroll(old, "screen2", "engine-result", "NONE", frame, env))
        sent.last().scroll()
        val current = requireNotNull(session.scrollTurn)
        session.cancelScroll(old)
        assertFalse(session.guideAfterScroll(old, old.snapshotId, "engine-result", "NO_MOVE", frame, env))
        assertTrue(session.guideAfterScroll(current, current.snapshotId, "second-result", "NO_MOVE", frame, env))
        assertEquals(4, sent.size)
    }

    @Test fun scrollNoMoveDoesNotStartAnotherScroll() {
        val turn = startScroll()
        session.guideAfterScroll(turn, turn.snapshotId, "engine-result", "NO_MOVE", frame, env)
        sent.last().scroll()
        assertNull(session.scrollTurn)
        assertEquals(1, errors.size)
        assertEquals(3, sent.size)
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
            assertFalse(session.guideNext(frame, env))
            assertFalse(session.takeFreshHomeRetry())
            val expire = checkNotNull(tick)
            tick = null
            expire()
            assertTrue(session.takeFreshHomeRetry())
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

    @Test fun screenChangeBeforeRetryDelayRequiresStableFreshHome() = verifyFreshHome(false)

    @Test fun screenChangeAfterRetryDelayRequiresStableFreshHome() = verifyFreshHome(true)

    private fun verifyFreshHome(afterDelay: Boolean) {
        open()
        val panel = ShadeReturn()
        panel.home.start()
        settleHome()
        val old = sent.last()
        old.http(503, """{"error":{"code":"SERVER_BUSY"}}""", "30")
        panel.home.reset()
        val timer = checkNotNull(tick)
        assertEquals(30000L, delayMs)
        if (afterDelay) timer()
        panel.visible = false
        panel.systemChange()
        panel.systemChange()
        assertEquals(afterDelay, canRetry)
        if (!afterDelay) assertFalse(session.takeFreshHomeRetry())
        assertFalse(session.guideNext(frame, env))
        assertFalse(session.retryBusy())
        timer()
        assertTrue(canRetry)
        assertEquals(2, sent.size)
        assertTrue(session.takeFreshHomeRetry())
        assertFalse(session.takeFreshHomeRetry())
        panel.home.start()
        assertNull(scheduled)
        panel.visible = true
        panel.tracker.changed(PrivacyGuard.RAIL, PositionSamples.screen.window, panel.home::ready)!!.invoke()
        assertEquals(2, sent.size)
        settleHome()
        val fresh = sent.last()
        assertEquals(3, sent.size)
        assertEquals(old.body["sessionId"], fresh.body["sessionId"])
        for (key in listOf("snapshotId", "requestId")) assertNotEquals(old.body[key], fresh.body[key])
        timer()
        old.guide()
        assertFalse(canRetry)
        assertEquals(1, results.size)
        fresh.guide()
        assertEquals(2, results.size)
        assertNull(scheduled)
    }

    @Test fun busyPollAfterNavigationRestartsWithoutOldPoll() {
        open()
        assertTrue(session.guideNext(frame, env))
        sent.last().waiting()
        tick!!()
        val poll = sent.last()
        poll.http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
        session.screenChanged()
        tick!!()
        assertFalse(session.retryBusy())
        assertTrue(session.takeFreshHomeRetry())
        assertTrue(session.guideNext(frame, env))
        assertEquals(4, sent.size)
        assertNotEquals(poll.body["requestId"], sent.last().body["requestId"])
        assertNotNull(sent.last().body["snapshotId"])
        poll.guide()
        assertEquals(1, results.size)
        sent.last().guide()
        assertEquals(2, results.size)
    }

    @Test fun closedHomeRetryCannotReappearWhenDelayExpires() {
        open()
        session.guideNext(frame, env)
        sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
        val timer = tick!!
        session.screenChanged()
        session.guideEnd()
        timer()
        assertFalse(canRetry)
        assertFalse(session.takeFreshHomeRetry())
        assertEquals(3, sent.size)
    }

    @Test fun busyScrollCannotBecomeAHomeRetry() {
        val turn = startScroll()
        assertTrue(session.guideAfterScroll(turn, "next", "engine-result", "NONE", frame, env))
        sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
        val timer = tick!!
        session.screenChanged()
        timer()
        assertFalse(canRetry)
        assertFalse(session.takeFreshHomeRetry())
    }

    @Test fun navigationInvalidatesOldBodyAndCloseCancelsIntentRetry() {
        open()
        for (ready in listOf(false, true)) {
            assertTrue(session.guideNext(frame, env))
            sent.last().http(503, """{"error":{"code":"SERVER_BUSY"}}""", "2")
            val timer = tick!!
            if (ready) timer()
            session.screenChanged()
            timer()
            assertTrue(canRetry)
            assertFalse(session.retryBusy())
            assertTrue(session.takeFreshHomeRetry())
            assertFalse(canRetry)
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

    @Test fun boundsEventJustAfterFirstCheckSendsOnlySettledButtons() {
        open()
        var screen = sixButtons(24)
        val home = FirstHomeRequest({ screen }, { env }, homeTimer, session::guideNext)
        home.start()
        advanceHome(350L)
        assertEquals(1, sent.size)
        val stale = checkNotNull(scheduled)
        // Same window, all six coordinates move at 366 ms, before the final check.
        screen = sixButtons(0)
        assertFalse(home.unchanged(7))
        home.invalidate()
        session.screenChanged()
        home.ready(screen)
        stale()
        advanceHome(350L)
        home.checkCurrent()
        assertEquals(1, sent.size)
        advanceHome(150L)
        assertEquals(listOf("intent", "next"), sent.map { it.request.url.pathSegments.last() })
        assertEquals(PayloadValidator.screen(screen, PayloadValidator.Contract.BUTTONS_ONLY), sent.last().body["screen"])
    }

    @Test fun silentMovementDuringFinalCheckRestartsBothChecks() {
        open()
        var screen = sixButtons(24)
        val home = FirstHomeRequest({ screen }, { env }, homeTimer, session::guideNext)
        home.start()
        advanceHome(350L)
        screen = sixButtons(0)
        advanceHome(150L)
        assertEquals(1, sent.size)
        settleHome()
        assertEquals(2, sent.size)
        sent.last().guide()
        assertSame(screen, results.last().second)
    }

    @Test fun movingLaunchBoundsSendOnlyFinalSixButtons() {
        open()
        var screen = sixButtons(24)
        val home = FirstHomeRequest({ screen }, { env }, homeTimer, session::guideNext)
        home.start()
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
        advanceHome(350L)
        device = env.copy(fontScale = 1.5f)
        advanceHome(350L)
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
        advanceHome(350L)
        assertNull(scheduled)
        screen = frame
        home.checkCurrent()
        val stale = checkNotNull(scheduled)
        home.reset()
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

    @Test fun interruptDuringWaitKeepsTheSessionUntilClose() {
        open()
        assertTrue(session.guideNext(frame, env))
        val old = sent.last()
        old.waiting()
        val latePoll = checkNotNull(tick)

        session.interrupt()
        session.interrupt()
        assertNull(tick)
        latePoll()
        old.guide()
        assertEquals(listOf("intent", "next"), sent.map { it.request.url.pathSegments.last() })
        assertEquals(1, results.size)
        assertFalse(session.guideNext(frame, env))
        assertFalse(session.retryBusy())

        session.guideEnd()
        session.guideEnd()
        val close = sent.last()
        assertEquals(listOf("intent", "next", "end"), sent.map { it.request.url.pathSegments.last() })
        assertEquals(old.body["sessionId"], close.body["sessionId"])
        assertEquals(JsonPrimitive("USER_STOP"), close.body["endType"])
        assertFalse(session.resume())
    }

    @Test fun resumeAfterInterruptSendsOneFreshScreenWithTheSameSessionAndGoal() {
        open()
        val goal = session.currentGoal
        assertTrue(session.guideNext(frame, env))
        val old = sent.last()
        session.interrupt()
        assertTrue(old.cancelled)
        old.guide()
        assertEquals(1, results.size)
        assertEquals(goal, session.currentGoal)
        assertTrue(session.resume())
        assertFalse(session.resume())

        val fresh = frame.copy(buttons = frame.buttons + (RailControl.DATE to listOf(10, 110, 300, 160)))
        val collect = FirstHomeRequest({ fresh }, { env }, homeTimer, session::guideNext)
        collect.start()
        settleHome()
        val resumed = sent.last()
        assertEquals(listOf("intent", "next", "next"), sent.map { it.request.url.pathSegments.last() })
        assertEquals(old.body["sessionId"], resumed.body["sessionId"])
        assertNotEquals(old.body["requestId"], resumed.body["requestId"])
        assertNotEquals(old.body["snapshotId"], resumed.body["snapshotId"])
        assertNotEquals(old.body["screen"], resumed.body["screen"])
        assertEquals(goal, session.currentGoal)
        assertNull(resumed.body["goal"])
        old.guide()
        assertEquals(1, results.size)
        resumed.guide()
        assertSame(fresh, results.last().second)
    }

    @Test fun deviceProtectionCancelsWaitAndDiscardsLateResultsUntilFreshHome() {
        open(arrival = "대전")
        assertTrue(session.guideNext(frame, env))
        val old = sent.last()
        old.waiting()
        val latePoll = checkNotNull(tick)

        session.protectScreen(deviceDetected = true)
        assertTrue(session.isProtected)
        assertNull(tick)
        latePoll()
        old.guide()
        assertProtectedRequestDidNotAdvance()

        val fresh = frame.copy(buttons = frame.buttons + (RailControl.DATE to listOf(10, 110, 300, 160)))
        assertProtectedRecovery(old, fresh)
    }

    @Test fun sensitiveStopRejectsItsOriginalWindowAndLateResponsesUntilFreshHome() {
        open(arrival = "대전")
        assertTrue(session.guideNext(frame, env))
        val old = sent.last()
        old.reply("STOP") { put("reason", "SENSITIVE_SCREEN") }
        assertTrue(session.isProtected)
        assertEquals("SENSITIVE_SCREEN", (results.removeAt(results.lastIndex).first as GuideAction.Stop).reason)
        assertFalse(session.recoverProtection(frame))
        old.guide()
        assertProtectedRequestDidNotAdvance()

        assertProtectedRecovery(old, frame.copy(window = frame.window + 1))
    }

    private fun assertProtectedRequestDidNotAdvance() {
        assertFalse(session.guideNext(frame, env))
        assertFalse(session.retryBusy())
        assertEquals(listOf("intent", "next"), sent.map { it.request.url.pathSegments.last() })
        assertEquals(1, results.size)
    }

    private fun assertProtectedRecovery(old: Sent, fresh: RailFrame) {
        val goal = session.currentGoal
        assertNotNull(goal)
        assertTrue(session.recoverProtection(fresh))
        assertFalse(session.isProtected)
        assertTrue(session.guideNext(fresh, env))
        val resumed = sent.last()
        assertEquals(old.body["sessionId"], resumed.body["sessionId"])
        assertNotEquals(old.body["requestId"], resumed.body["requestId"])
        assertNotEquals(old.body["snapshotId"], resumed.body["snapshotId"])
        assertEquals(goal, session.currentGoal)
        old.guide()
        assertEquals(1, results.size)
        resumed.guide()
        assertSame(fresh, results.last().second)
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

    // 3.4.2.3 406: 인터넷 단절만 연결 복구로 넘긴다(12/30 석주님 #105 리뷰).
    private val losses = mutableListOf<Boolean>()
    private fun lossSession(defaultNetworkUnavailable: Boolean = true) = GuideSession(
        GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
        GuideSender { request, callback ->
            val item = Sent(request, callback)
            sent.add(item)
            Cancelable { item.cancelled = true }
        },
        RetryTimer { ms, task -> delayMs = ms; tick = task; Cancelable { tick = null } },
        { a, f -> results.add(a to f) }, { errors.add(it) }, { ended.add(it) },
        retryAvailable = { canRetry = it },
        defaultNetworkUnavailable = { defaultNetworkUnavailable },
        connectionLost = { requesting -> losses.add(requesting); true },
    )

    @Test fun offlineIntentGoesTo406AsRequestingWithoutTheErrorPath() {
        val guide = lossSession()
        assertTrue(guide.guideIntent("기차표 예매", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
        sent.last().callback(Result.failure(java.net.UnknownHostException("example.test")))
        assertEquals(listOf(true), losses)
        assertEquals(emptyList<GuideHttpError?>(), errors)
    }

    @Test fun offlineNextGoesTo406AsGuiding() {
        val guide = lossSession()
        assertTrue(guide.guideIntent("기차표 예매", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
        sent.last().reply("OPEN_APP") { putJsonObject("app") { put("package", PrivacyGuard.RAIL) } }
        assertTrue(guide.guideNext(frame, env))
        sent.last().callback(Result.failure(java.net.ConnectException("Failed to connect")))
        assertEquals(listOf(false), losses)
        assertEquals(emptyList<GuideHttpError?>(), errors)
    }

    @Test fun connectedFailuresKeepTheExistingErrorPath() {
        for (failure in listOf(
            HttpFailure(GuideHttpError(500, null, null)),
            java.net.SocketTimeoutException(),
            java.net.ConnectException("refused"),
            java.net.UnknownHostException("example.test"),
            java.net.NoRouteToHostException(),
        )) {
            val guide = lossSession(defaultNetworkUnavailable = false)
            assertTrue(guide.guideIntent("기차표 예매", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
            val errorCount = errors.size
            sent.last().callback(Result.failure(failure))
            assertEquals(emptyList<Boolean>(), losses)
            assertEquals(errorCount + 1, errors.size)
            assertEquals((failure as? HttpFailure)?.error?.status, errors.last()?.status)
        }
    }

    @Test fun serverResponseErrorRemainsAnHttpErrorIfTheNetworkHasSinceDisconnected() {
        val guide = lossSession()
        assertTrue(guide.guideIntent("기차표 예매", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
        sent.last().callback(Result.failure(HttpFailure(GuideHttpError(500, null, null))))
        assertEquals(emptyList<Boolean>(), losses)
        assertEquals(500, errors.single()?.status)
    }

    @Test fun lateCallbackOfAFinishedRequestIsIgnored() {
        val guide = lossSession()
        assertTrue(guide.guideIntent("기차표 예매", GuideInput.TEXT, setOf(PrivacyGuard.RAIL)))
        val old = sent.last()
        guide.guideEnd()
        old.callback(Result.failure(java.net.UnknownHostException("example.test")))
        assertEquals(emptyList<Boolean>(), losses)
    }
}
