package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 3.5.1.4 안내 중단과 재개. 커넥톰은 실제 v6 파일, 화면 글자와 서버 응답은 손으로 만든 모의 값이다. 기기 결과가 아니다. */
class StoppableGuideTest {

    private var snapshot = 0
    private var request = 0
    private var now = 0L
    private val goal = GuideGoalValues("book_ticket", mapOf("arrival" to "대전", "date" to "2026-12-24"))

    private fun b(text: String) = UiText("BUTTON", text)
    private fun t(text: String) = UiText("TEXT", text)
    private fun home(arrival: String = "대전") = listOf(
        t("어디로 떠나볼까요?"), b("열차 조회"), b("장바구니"), b("출발역 서울"), b("출발역 도착역 바꾸기"),
        b("도착역 $arrival"), b("가는날 2026년 12월 24일 (목) 15:20"), b("인원, 어른 1명"), b("좌석 일반석"),
    )
    private val trains = listOf(b("이전날"), b("다음날"), b("조회옵션"), b("새로고침"))
    private val sheet = trains + listOf(b("좌석 선택"), b("바로 예매"), b("운행 정보"), b("일반실"))
    private val seats = listOf(t("좌석 선택"), t("순방향"), t("창측"), t("내측"), b("예매"), b("닫기"))
    private val reserved = listOf(t("승차권 예약이 완료되었습니다"), b("결제"))
    private val payment = listOf(t("결제할 티켓"))
    private val paid = listOf(t("결제 완료"))
    private val unknown = List(12) { b("메뉴 $it") }
    private val password = listOf(t("로그인"), UiText("INPUT", "비밀번호", editable = true))

    private val inner = ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }, newRequestId = { "r${++request}" }) { KorailV6.map }
    private val confirming = ConfirmingGuide(inner, { Journey("서울", "대전", "12월 24일(목)", "15:45", "18호차 6C", "어른 1명") }, { "r${++request}" })
    private val g = StoppableGuide(inner, confirming, { "r${++request}" }, { now })
    private val log = mutableListOf<RunCommand>()

    private fun run(commands: List<RunCommand>) = commands.also { log += it }
    private fun see(elements: List<UiText>) = run(g.onScreen("s${++snapshot}", elements))
    private fun reply(r: ConfirmRequest, body: String, session: String? = null) =
        run(g.onResponse(GuideResponseInterpreter.next("""{"requestId":"${r.requestId}","snapshotId":"${r.snapshotId}",$body}"""), session))
    private fun sends(commands: List<RunCommand> = log) = commands.filterIsInstance<RunCommand.Send>()
    private fun sent(commands: List<RunCommand>) = sends(commands).single().request
    private val ends get() = log.filterIsInstance<RunCommand.End>()
    private val doneCount get() = log.count { ((it as? RunCommand.Do)?.command as? ConfirmCommand.Guide)?.turn is GuideTurn.Done }

    private val highlight = """"status":"GUIDE","source":"AI","target":{"idx":3},"tapPolicy":"GUIDE""""
    private val sensitive = """"status":"STOP","reason":"SENSITIVE_SCREEN","sensitiveKind":"LOGIN","say":"직접 마치시면 이어서 도와드릴게요""""
    private val wait = """"status":"WAIT","reason":"AI_BUSY","retryAfterMs":3000"""
    private val card = """"status":"CONFIRM","source":"MAP","target":{"idx":7},"confirm":{"confirmId":"c1","say":"누를까요?","kind":"BOOK"}"""
    private val clear = RunCommand.Do(ConfirmCommand.Clear)
    private val read = RunCommand.Do(ConfirmCommand.ReadScreen)

    private fun start() = assertTrue(g.start("gs_1", goal.feature, goal.slots))
    private fun toReserve(): ConfirmRequest {
        start()
        listOf(home(), trains, sheet, seats).forEach { see(it) }
        g.onPicked()
        return sent(see(seats))
    }

    // ---------- 503 끝내기 · 이어서 하기 · 닫기 ----------

    @Test
    fun interruptDropsLateAnswersAndRetries() {
        start()
        val asked = sent(see(unknown))
        assertTrue(g.maySendAgain(asked.requestId))
        assertEquals(listOf(clear), run(g.interrupt()))
        log.clear()
        // 늦은 응답, 끊김 재시도, WAIT 재시도, 새 화면, 두 번째 「끝내기」
        assertTrue(reply(asked, highlight).isEmpty())
        assertFalse(g.maySendAgain(asked.requestId))
        run(g.askWaiting(asked.requestId))
        see(home())
        run(g.interrupt())
        assertTrue("$log", log.isEmpty())
    }

    @Test
    fun endIsSentOnlyOnceAndOnlyByClose() {
        start()
        see(home())
        run(g.interrupt())
        assertEquals(0, ends.size)
        run(g.resume())
        see(home())
        run(g.interrupt())
        assertEquals(0, ends.size)
        assertEquals(RunCommand.End("gs_1"), run(g.close()).last())
        run(g.close())
        assertEquals(1, ends.size)
        assertTrue(run(g.resume()).isEmpty())
        assertTrue(see(home()).isEmpty())
    }

    @Test
    fun resumeKeepsSessionAndGoalWithNewNumbers() {
        start()
        val before = sent(see(unknown))
        run(g.interrupt())
        assertEquals(listOf(read), run(g.resume()))
        assertTrue("멈추기 전 화면 번호는 쓰지 않는다", run(g.onScreen(before.snapshotId, unknown)).isEmpty())
        val after = sends(see(unknown)).single()
        assertEquals("gs_1", after.sessionId)
        assertNull("유효한 세션이면 목표를 싣지 않는다", after.goal)
        assertEquals(goal, inner.goal)
        assertNotEquals(before.requestId, after.request.requestId)
        assertNotEquals(before.snapshotId, after.request.snapshotId)
        assertTrue(reply(before, highlight).isEmpty())
        assertEquals(1, reply(after.request, highlight).size)
    }

    @Test
    fun resumeShowsTheSameStepAgain() {
        start()
        val first = see(home("부산"))
        run(g.interrupt())
        run(g.resume())
        val again = see(home("부산"))
        fun edge(c: List<RunCommand>) = (((c.last() as RunCommand.Do).command as ConfirmCommand.Guide).turn as GuideTurn.Show).step.edge.id
        assertEquals(edge(first), edge(again))
    }

    @Test
    fun interruptedCardAsksAgainInsteadOfReusingIt() {
        reply(toReserve(), card)
        run(g.interrupt())
        log.clear()
        assertTrue(run(g.onChoice("c1", ConfirmChoice.APPROVE)).isEmpty())
        assertTrue(run(g.onVoice("c1", "네")).isEmpty())
        run(g.resume())
        assertTrue(run(g.onChoice("c1", ConfirmChoice.APPROVE)).isEmpty())
        see(seats)
        g.onPicked()
        val asked = sent(see(seats))
        assertNull("옛 카드의 대답을 싣지 않는다", asked.confirmId)
        assertNull(asked.answer)
    }

    @Test
    fun expiredSessionCarriesTheGoalAndTakesTheNewSession() {
        start()
        see(unknown)
        run(g.interrupt())
        now += 30 * 60 * 1000L
        run(g.resume())
        val asked = sends(see(unknown)).single()
        assertEquals("gs_1" to goal, asked.sessionId to asked.goal)
        reply(asked.request, highlight, session = "gs_2")
        val next = sends(see(unknown)).single()
        assertEquals("gs_2", next.sessionId)
        assertNull(next.goal)
        run(g.close())
        assertEquals(listOf(RunCommand.End("gs_2")), ends)
    }

    @Test
    fun lostSessionRereadsAndCarriesTheGoal() {
        start()
        val asked = sent(see(unknown))
        assertEquals(listOf(clear, read), run(g.onSessionLost(asked.requestId)))
        assertTrue(run(g.onSessionLost(asked.requestId)).isEmpty())
        val again = sends(see(unknown)).single()
        assertEquals(goal, again.goal)
        assertNotEquals(asked.requestId, again.request.requestId)
    }

    // ---------- 민감 화면 ----------

    /** 기다리는 동안 무엇이 와도 보내거나 짚지 않는다. */
    private fun assertSilent(late: ConfirmRequest?, vararg screens: List<UiText>) {
        log.clear()
        screens.forEach { see(it) }
        if (late != null) {
            reply(late, highlight)
            run(g.askWaiting(late.requestId))
            assertFalse(g.maySendAgain(late.requestId))
        }
        run(g.onScrolled("s$snapshot", ScrollResult.NoMove))
        assertTrue("$log", log.isEmpty())
        assertTrue(g.isProtected)
    }

    private fun assertBackWith(session: String, old: ConfirmRequest) {
        // 등록된 일반 화면에 돌아오면 기기에서 이어 가고, 그다음 질문은 새 번호를 쓴다.
        assertNotNull((see(home("부산")).last() as RunCommand.Do).command as? ConfirmCommand.Guide)
        assertFalse(g.isProtected)
        assertEquals(goal, inner.goal)
        val asked = sends(see(unknown)).single()
        assertEquals(session, asked.sessionId)
        assertNotEquals(old.requestId, asked.request.requestId)
        assertNotEquals(old.snapshotId, asked.request.snapshotId)
        assertTrue(reply(old, highlight).isEmpty())
    }

    @Test
    fun deviceSensitiveScreenStopsSendingUntilNormalScreen() {
        start()
        val old = sent(see(unknown))
        reply(old, wait)
        val entered = see(password)
        assertTrue(sends(entered).isEmpty())
        assertTrue(g.isProtected)
        // 비밀번호를 치는 중, 인증 화면처럼 등록되지 않은 화면, 로딩
        assertSilent(old, password + t("*"), unknown, listOf(t("·")), password)
        assertBackWith("gs_1", old)
    }

    @Test
    fun serverSensitiveStopWaitsUntilNormalScreen() {
        start()
        val old = sent(see(unknown))
        val stopped = reply(old, sensitive)
        assertEquals(clear, stopped.first())
        assertTrue(((stopped.last() as RunCommand.Do).command as ConfirmCommand.Other).action is GuideAction.Stop)
        assertSilent(old, unknown, unknown + t("입력"), password)
        assertBackWith("gs_1", old)
    }

    @Test
    fun serverSensitiveStopAtTheConfirmStepWaitsOnThatScreen() {
        val old = toReserve()
        reply(old, sensitive)
        // 기기는 일반 화면으로 봐도 서버가 멈추라고 한 화면에서는 보내지 않는다.
        assertSilent(old, seats, seats)
        // 「다 했어요」면 화면을 다시 읽어 이어 간다.
        assertEquals(listOf(read), run(g.onProtectedDone()))
        g.onPicked()
        assertNotEquals(old.requestId, sent(see(seats)).requestId)
    }

    @Test
    fun saidDoneIsNotEnoughOnASensitiveScreen() {
        start()
        val old = sent(see(unknown))
        see(password)
        assertEquals(listOf(read), run(g.onProtectedDone()))
        assertSilent(old, password, unknown)
        assertEquals(0, doneCount)
    }

    @Test
    fun interruptWhileWaitingKeepsWaitingAfterResume() {
        start()
        val old = sent(see(unknown))
        see(password)
        run(g.interrupt())
        assertEquals(0, ends.size)
        assertEquals(listOf(read), run(g.resume()))
        assertSilent(old, password, unknown)
        assertBackWith("gs_1", old)
    }

    // ---------- 수정 중 민감 화면 ----------

    /** 수정 중 민감 화면에 들어갔다. 바로 기다리고, 늦은 수정 답변이나 재질문이 와도 돌아올 때까지 조용하다. */
    private fun assertEditIsProtected(sensitive: List<UiText>) {
        val entered = see(sensitive)
        assertTrue("$entered", sends(entered).isEmpty())
        assertEquals(clear, entered.first())
        assertTrue(((entered.last() as RunCommand.Do).command as ConfirmCommand.Guide).turn is GuideTurn.Wait)
        assertTrue(g.isProtected)
        log.clear()
        see(sensitive)
        run(g.onEdited(mapOf("arrival" to "부산")))
        run(g.askAgain())
        run(g.onMenuEdit())
        run(g.onChoice("c1", ConfirmChoice.APPROVE))
        run(g.onVoice("c1", "네"))
        assertSilent(null, unknown, sensitive, unknown)
        // 돌아오면 같은 세션과 목표로, 새 화면에서 다시 정한다.
        val back = see(home("광주송정"))
        assertTrue(((back.last() as RunCommand.Do).command as ConfirmCommand.Guide).turn is GuideTurn.Show)
        assertFalse(g.isProtected)
        assertEquals(goal, inner.goal)
        val asked = sends(see(unknown)).single()
        assertEquals("gs_1", asked.sessionId)
        assertNull(asked.request.answer)
        assertEquals("s$snapshot", asked.request.snapshotId)
    }

    @Test
    fun passwordScreenWhileEditingFromTheMenuIsProtected() {
        start()
        see(home())
        run(g.onMenuEdit())
        assertEditIsProtected(password)
    }

    @Test
    fun paymentScreenWhileEditingFromTheMenuIsProtected() {
        start()
        see(home())
        run(g.onMenuEdit())
        assertEditIsProtected(payment)
    }

    @Test
    fun passwordScreenWhileEditingTheCardIsProtected() {
        reply(toReserve(), card)
        run(g.onChoice("c1", ConfirmChoice.EDIT))
        assertEditIsProtected(password)
    }

    @Test
    fun passwordOnTheSameSnapshotWhileEditingTheCardIsProtected() {
        reply(toReserve(), card)
        run(g.onChoice("c1", ConfirmChoice.EDIT))
        snapshot--
        assertEditIsProtected(password)
    }

    @Test
    fun askingAgainRightAfterThePasswordScreenSendsNothing() {
        start()
        see(home())
        run(g.onMenuEdit())
        see(password)
        assertTrue(run(g.askAgain()).isEmpty())
        assertTrue(sends(see(unknown)).isEmpty())
    }

    @Test
    fun editingOnNormalScreensStillWorks() {
        start()
        see(home())
        run(g.onMenuEdit())
        assertTrue(see(home()).isEmpty())
        assertFalse(g.isProtected)
        assertEquals(listOf(clear, read), run(g.onEdited(mapOf("arrival" to "부산"))))
        assertEquals("부산", inner.goal?.slots?.get("arrival"))
    }

    // ---------- 완료 ----------

    private fun toPayment() {
        toReserve()
        listOf(reserved, payment).forEach { see(it) }
        assertTrue(g.isProtected)
    }

    @Test
    fun reservationAndOldTicketsAreNeverDone() {
        toPayment()
        // 결제하지 않고 미등록 화면을 거쳐 이전 승차권을 열었다.
        listOf(unknown, paid).forEach { see(it) }
        assertEquals(0, doneCount)
        assertTrue(inner.isGuiding)
    }

    @Test
    fun oldTicketOpenedWhileInterruptedIsNotDone() {
        toPayment()
        run(g.interrupt())
        run(g.resume())
        see(paid)
        assertEquals(0, doneCount)
        assertTrue(inner.isGuiding)
    }

    @Test
    fun oldTicketAfterCancelingOnCardIssuerScreenIsNotDone() {
        toPayment()
        log.clear()
        run(g.onTap(b("59,800원 결제")))
        see(unknown + b("취소"))
        run(g.onTap(b("취소")))
        listOf(unknown, paid).forEach { see(it) }

        assertEquals(0, doneCount)
        assertTrue(inner.isGuiding)
    }

    @Test
    fun paidThroughCardScreensIsDoneAndSendsNothing() {
        toPayment()
        log.clear()
        run(g.onTap(b("59,800원 결제")))
        listOf(payment, unknown, password, unknown).forEach { see(it) }
        assertTrue("$log", sends().isEmpty())
        see(paid)
        assertEquals(1, doneCount)
        // 끝난 안내에는 USER_STOP을 보내지 않는다.
        assertTrue(run(g.close()).isEmpty())
        assertEquals(0, ends.size)
    }

    /** 결제 화면에서 [button]을 누르고 모르는 화면을 거쳐 승차권을 열었을 때의 완료 수. */
    private fun doneAfter(button: String): Int {
        run(g.close())
        log.clear()
        toPayment()
        run(g.onTap(b(button)))
        listOf(unknown, paid).forEach { see(it) }
        return doneCount
    }

    @Test
    fun onlyTheWholePayButtonCountsAsPaying() {
        listOf("59,800원 결제", "59,800원 결제하기", "59,800원 결제, 버튼", "결제하기", "결제", " 결제 ").forEach { assertEquals(it, 1, doneAfter(it)) }
        listOf("59,800원 결제 취소", "59,800원 결제 취소, 버튼", "결제 내역", "결제 동의", "결제 취소", "59,800원 결제 내역", "결제하기 전 확인", "간편결제")
            .forEach { assertEquals(it, 0, doneAfter(it)) }
    }

    // ---------- 일반 질문 ----------

    @Test
    fun generalRequestCannotPollBeforeWait() {
        start()
        val first = sent(see(unknown))

        assertTrue(g.askWaiting(first.requestId).isEmpty())
        assertTrue(g.maySendAgain(first.requestId))
    }

    @Test
    fun generalWaitBlocksTransportRetryOfTheOriginalRequest() {
        start()
        val first = sent(see(unknown))
        assertTrue(g.maySendAgain(first.requestId))
        assertEquals(1, reply(first, wait).size)

        assertFalse(g.maySendAgain(first.requestId))
    }

    @Test
    fun generalWaitDropsLateHighlightBeforePolling() {
        start()
        val first = sent(see(unknown))
        assertEquals(1, reply(first, wait).size)

        assertTrue(reply(first, highlight, session = "gs_late").isEmpty())
        assertEquals("gs_1", g.sessionId)
    }

    @Test
    fun generalWaitDropsLateScrollBeforePolling() {
        start()
        val first = sent(see(unknown))
        assertEquals(1, reply(first, wait).size)
        val scroll = """"status":"GUIDE","source":"AI","scroll":{"dir":"NEXT","mode":"AUTO"}"""

        assertTrue(reply(first, scroll).isEmpty())
        assertTrue(g.onScrolled(first.snapshotId, ScrollResult.ListChanged("s2")).isEmpty())
    }

    @Test
    fun waitRetriesOnceAndScrollResultIsAnswered() {
        start()
        val first = sent(see(unknown))
        assertEquals(1, reply(first, wait).size)
        assertTrue(reply(first, wait).isEmpty())
        val again = sent(run(g.askWaiting(first.requestId)))
        assertEquals("WAITING" to first.snapshotId, again.stuck to again.snapshotId)
        assertNotEquals(first.requestId, again.requestId)
        assertTrue(g.askWaiting(first.requestId).isEmpty())
        assertTrue(g.askWaiting(again.requestId).isEmpty())
        assertTrue(reply(first, highlight).isEmpty())
        val scroll = """"status":"GUIDE","source":"AI","scroll":{"dir":"NEXT","mode":"AUTO"}"""
        assertEquals(1, reply(again, scroll).size)
        val moved = sent(run(g.onScrolled(again.snapshotId, ScrollResult.ListChanged("s${snapshot + 1}"))))
        assertEquals("NONE", moved.stuck)
        // 넘긴 뒤 같은 새 화면을 읽어도 그 질문의 답을 받는다.
        assertTrue(sends(see(unknown)).isEmpty())
        assertEquals(1, reply(moved, highlight).size)
    }

    @Test
    fun generalAnswerNeverHighlightsWithoutConfirmation() {
        start()
        val asked = sent(see(unknown))
        val refused = listOf(RunCommand.Do(ConfirmCommand.Refused))
        assertEquals(refused, reply(asked, """"status":"GUIDE","source":"MAP","target":{"idx":9},"tapPolicy":"CONFIRM_THEN_GUIDE","confirmedId":"c1""""))
        assertEquals(refused, reply(sent(see(unknown)), card))
    }

    @Test
    fun continueHereGuidesAgain() {
        start()
        see(home("부산"))
        assertEquals(listOf(clear, read), run(g.continueHere()))
        assertEquals(1, see(home("부산")).size)
    }
}
