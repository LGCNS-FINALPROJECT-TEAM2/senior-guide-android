package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.ConnectomeStep
import kr.co.lgcns.dotori.data.route.HomeField
import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 3.5.3.2 예매 확인과 수정 분기. 커넥톰은 실제 v6 파일, 화면 글자와 서버 응답은 손으로 만든 모의 값이다. 기기 결과가 아니다.
 */
class ConfirmingGuideTest {

    private var snapshot = 0
    private var request = 0
    private val full = Journey("서울", "대전", "12월 24일(목)", "15:45", "18호차 6C", "어른 1명")
    private var journey: Journey? = full

    private fun b(text: String) = UiText("BUTTON", text)
    private fun t(text: String) = UiText("TEXT", text)
    private fun home(arrival: String = "대전", date: String = "2026년 12월 24일 (목) 15:20") = listOf(
        t("어디로 떠나볼까요?"), b("열차 조회"), b("장바구니"), b("출발역 서울"), b("출발역 도착역 바꾸기"),
        b("도착역 $arrival"), b("가는날 $date"), b("인원, 어른 1명"), b("좌석 일반석"),
    )
    private val passenger = listOf(t("인원 선택"), t("어른"), t("경로"), t("어린이"), b("선택 완료"))
    private val trains = listOf(b("이전날"), b("다음날"), b("조회옵션"), b("새로고침"))
    private val sheet = trains + listOf(b("좌석 선택"), b("바로 예매"), b("운행 정보"), b("일반실"))
    private val seats = listOf(t("좌석 선택"), t("순방향"), t("창측"), t("내측"), b("예매"), b("닫기"))
    private val reserved = listOf(t("승차권 예약이 완료되었습니다"), b("결제"))
    private val loginForm = listOf(t("로그인"), UiText("INPUT", "비밀번호", editable = true))

    private val inner = ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }) { KorailV6.map }
    private val g = ConfirmingGuide(inner, { journey }, { "r${++request}" })
    private val log = mutableListOf<ConfirmCommand>()

    private fun run(commands: List<ConfirmCommand>) = commands.also { log += it }
    private fun see(elements: List<UiText>) = run(g.onScreen("s${++snapshot}", elements))
    private fun choose(id: String, choice: ConfirmChoice) = run(g.onChoice(id, choice))
    private fun reply(r: ConfirmRequest, body: String) =
        run(g.onResponse(GuideResponseInterpreter.next("""{"requestId":"${r.requestId}","snapshotId":"${r.snapshotId}",$body}""")))

    private fun confirm(id: String) = """"status":"CONFIRM","source":"MAP","target":{"idx":7},"confirm":{"confirmId":"$id","say":"누를까요?","kind":"BOOK"}"""
    private fun allow(id: String) = """"status":"GUIDE","source":"MAP","target":{"idx":9},"tapPolicy":"CONFIRM_THEN_GUIDE","confirmedId":"$id""""
    private val declined = """"status":"STOP","reason":"USER_DECLINED""""

    private fun sent(commands: List<ConfirmCommand>) = commands.filterIsInstance<ConfirmCommand.Send>().single().request
    private fun edge(commands: List<ConfirmCommand>) =
        ((commands.filterIsInstance<ConfirmCommand.Guide>().single().turn) as GuideTurn.Show).step.edge.id
    private val highlights get() = log.filterIsInstance<ConfirmCommand.Highlight>()

    /** 좌석을 고르고 예매 버튼 앞까지 간다. 서버에 처음 묻는 요청을 돌려준다. */
    private fun toReserve(): ConfirmRequest {
        if (!inner.isGuiding) assertTrue(inner.start("book_ticket", mapOf("arrival" to "대전", "date" to "2026-12-24")))
        listOf(home(), trains, sheet, seats).forEach { see(it) }
        inner.onPicked()
        return sent(see(seats))
    }
    private fun toCard(id: String = "c1") = reply(toReserve(), confirm(id))

    @Test
    fun approvalHighlightsOnceAfterServerAllows() {
        val first = toReserve()
        assertNull(first.confirmId)
        assertEquals(full, (reply(first, confirm("c1")).single() as ConfirmCommand.ShowCard).journey)
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), choose("c1", ConfirmChoice.APPROVE))
        val yes = sent(see(seats))
        assertEquals("c1" to "YES", yes.confirmId to yes.answer)
        assertEquals("NONE", yes.stuck)
        assertNotEquals(first.snapshotId, yes.snapshotId)
        assertNotEquals(first.requestId, yes.requestId)
        assertTrue(highlights.isEmpty())
        reply(yes, allow("c1"))
        // 같은 응답이 또 오고 버튼 이벤트가 또 와도 한 번이다.
        assertTrue(reply(yes, allow("c1")).isEmpty())
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        assertEquals(9, highlights.single().target.idx)
        assertEquals(yes.snapshotId, highlights.single().snapshotId)
    }

    @Test
    fun secondApproveBeforeRereadSendsOneAnswer() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        assertTrue(choose("c1", ConfirmChoice.EDIT).isEmpty())
        // 카드 때와 같은 화면 번호로는 대답하지 않는다.
        assertTrue(run(g.onScreen("s$snapshot", seats)).isEmpty())
        see(seats)
        assertEquals(1, log.filterIsInstance<ConfirmCommand.Send>().count { it.request.answer == "YES" })
    }

    @Test
    fun nothingButTheMatchingPermissionHighlights() {
        // 묻기도 전에 허락이 온 경우, 그냥 GUIDE, 다른 confirmId
        reply(toReserve(), allow("c1"))
        assertEquals(ConfirmCommand.Refused, log.last())
        val again = sent(see(seats))
        reply(again, confirm("c2"))
        choose("c1", ConfirmChoice.APPROVE) // 옛 카드의 버튼
        choose("c2", ConfirmChoice.APPROVE)
        val yes = sent(see(seats))
        assertEquals("c2", yes.confirmId)
        reply(yes, allow("c1"))
        assertEquals(ConfirmCommand.Refused, log.last())
        val third = sent(see(seats))
        reply(third, """"status":"GUIDE","source":"MAP","target":{"idx":9}""")
        assertEquals(ConfirmCommand.Refused, log.last())
        // 확인 번호가 맞아도 CONFIRM_THEN_GUIDE가 아니면 허락이 아니다.
        reply(sent(see(seats)), confirm("c3"))
        choose("c3", ConfirmChoice.APPROVE)
        reply(sent(see(seats)), """"status":"GUIDE","source":"MAP","target":{"idx":9},"tapPolicy":"GUIDE","confirmedId":"c3"""")
        assertEquals(ConfirmCommand.Refused, log.last())
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun lateOrOldResponsesAreDropped() {
        val first = toReserve()
        val second = sent(see(seats)) // 같은 단계지만 화면을 새로 읽었다.
        assertTrue(reply(first, confirm("old")).isEmpty())
        assertTrue(reply(second.copy(snapshotId = first.snapshotId), confirm("old")).isEmpty())
        assertTrue(reply(second, confirm("c1")).single() is ConfirmCommand.ShowCard)
    }

    @Test
    fun leavingTheScreenDropsCardAndPermission() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        val yes = sent(see(seats))
        val left = see(sheet)
        assertEquals(ConfirmCommand.Clear, left.first())
        assertTrue(reply(yes, allow("c1")).isEmpty())
        assertTrue(highlights.isEmpty())
        // 돌아오면 처음부터 다시 확인한다.
        see(seats)
        inner.onPicked()
        assertNull(sent(see(seats)).confirmId)
    }

    @Test
    fun changedScreenAfterPermissionMustBeConfirmedAgain() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        reply(sent(see(seats)), allow("c1"))
        val changed = see(seats)
        assertEquals(ConfirmCommand.Clear, changed.first())
        assertNull(sent(changed).confirmId)
        assertEquals(1, highlights.size)
    }

    @Test
    fun serverAsksAgainWhenSomethingChanged() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        val card = reply(sent(see(seats)), confirm("c2") + ""","reason":"CONFIRM_CHANGED"""")
        assertEquals("c2", (card.single() as ConfirmCommand.ShowCard).confirm.confirmId)
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun unreadJourneyNeedsDirectCheck() {
        for (missing in listOf(null, full.copy(seat = null), full.copy(time = " "))) {
            journey = missing
            val id = "d${++request}"
            val card = reply(if (snapshot == 0) toReserve() else sent(see(seats)), confirm(id))
            assertTrue((card.single() as ConfirmCommand.ShowCard).direct)
            assertTrue(choose(id, ConfirmChoice.APPROVE).isEmpty())
            choose(id, ConfirmChoice.CHECKED)
            val yes = sent(see(seats))
            assertEquals("YES", yes.answer)
            assertTrue(highlights.isEmpty())
            reply(yes, """"status":"PICK_BY_USER","reason":"AI_UNSURE"""") // 허락하지 않는다. 새 화면에서 다시 묻는다.
        }
        journey = full
        reply(sent(see(seats)), confirm("basic"))
        assertTrue(choose("basic", ConfirmChoice.CHECKED).isEmpty())
    }

    private fun say(id: String, text: String) = run(g.onVoice(id, text))
    private fun answers(answer: String) = log.filterIsInstance<ConfirmCommand.Send>().count { it.request.answer == answer }

    @Test
    fun spokenYesApprovesOnceEvenWithTheButton() {
        toCard()
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), say("c1", "네, 맞아요."))
        // 뒤에 온 버튼과 같은 말, 반대말은 쓰지 않는다.
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        assertTrue(choose("c1", ConfirmChoice.EDIT).isEmpty())
        assertTrue(say("c1", "네").isEmpty())
        assertTrue(say("c1", "아니요").isEmpty())
        assertTrue(highlights.isEmpty()) // 말한 것만으로는 짚지 않는다.
        val yes = sent(see(seats))
        assertEquals("c1" to "YES", yes.confirmId to yes.answer)
        reply(yes, allow("c1"))
        assertEquals(1, highlights.size)
        assertEquals(1 to 0, answers("YES") to answers("NO"))
    }

    @Test
    fun buttonFirstIgnoresTheLaterVoice() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        assertTrue(say("c1", "아니요").isEmpty())
        see(seats)
        assertEquals(1 to 0, answers("YES") to answers("NO"))
    }

    @Test
    fun spokenNoIsTheSameAsEdit() {
        toCard()
        assertEquals(
            listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange, ConfirmCommand.ReadScreen),
            say("c1", "아니요"),
        )
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        assertTrue(choose("c1", ConfirmChoice.EDIT).isEmpty())
        see(seats)
        assertEquals(0 to 1, answers("YES") to answers("NO"))
    }

    @Test
    fun spokenNoIsDroppedAfterLeavingToo() {
        toCard()
        say("c1", "아니요")
        see(home())
        run(g.onEdited(mapOf("arrival" to "부산")))
        listOf(home(arrival = "부산"), trains, sheet, seats).forEach { see(it) }
        assertEquals(0, answers("NO"))
    }

    @Test
    fun directCardTakesYesOnlyFromItsButton() {
        journey = full.copy(seat = null)
        toCard()
        assertTrue(say("c1", "네").isEmpty())
        choose("c1", ConfirmChoice.CHECKED)
        assertEquals("YES", sent(see(seats)).answer)
    }

    /** 313의 버튼은 「확인했어요」다(12/28). 버튼에 적힌 말을 그대로 말해도 된다. */
    @Test
    fun sayingTheButtonNameCountsAsYes() {
        toCard()
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), say("c1", "확인했어요."))
    }

    @Test
    fun unclearWordsLeaveTheCardOpen() {
        toCard()
        for (text in listOf("", "어", "네 아니요", "아니 맞아요", "네 시로 바꿔 줘", "예매해 줘", "네이버", "아니면")) {
            assertTrue(text, say("c1", text).isEmpty())
        }
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), choose("c1", ConfirmChoice.APPROVE))
    }

    @Test
    fun voiceForAnOldOrClosedCardIsDropped() {
        assertTrue(say("c1", "네").isEmpty()) // 카드가 없다.
        toCard()
        // 자리가 바뀌어 새 카드가 떴다. 앞 카드에서 듣던 말은 새 카드의 대답이 아니다.
        journey = full.copy(seat = "3호차 1A")
        reply(sent(see(seats)), confirm("c2"))
        assertTrue(say("c1", "네").isEmpty())
        see(home())
        assertTrue(say("c2", "네").isEmpty())
        assertEquals(0 to 0, answers("YES") to answers("NO"))
    }

    @Test
    fun voiceIsNotUsedWhenTheJourneyChanged() {
        for (text in listOf("네", "아니요")) {
            val id = "c-$text"
            journey = full
            reply(if (snapshot == 0) toReserve() else sent(see(seats)), confirm(id))
            journey = full.copy(seat = "3호차 1A")
            assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), say(id, text))
        }
        assertNull(sent(see(seats)).confirmId) // 새 카드부터 다시 받는다.
        assertEquals(0 to 0, answers("YES") to answers("NO"))
    }

    @Test
    fun homeValuesFillOnlyWhatTheScreenDidNotGive() {
        // 화면에서는 시각과 자리만 읽었다.
        journey = Journey(null, null, null, "15:45", "18호차 6C", null)
        val card = toCard().single() as ConfirmCommand.ShowCard
        assertFalse(card.direct)
        assertEquals("서울 → 대전", card.journey.section)
        assertEquals("12월 24일(목) 15:45", card.journey.dateTime)
        assertEquals("18호차 6C, 어른 1명", card.journey.seatAndPassengers)
        // 실제로 읽은 값이 홈 값보다 먼저다.
        journey = full.copy(date = "12월 25일(금)", passengers = "어른 2명")
        val again = reply(sent(see(seats)), confirm("c2")).single() as ConfirmCommand.ShowCard
        assertEquals("12월 25일(금) 15:45", again.journey.dateTime)
        assertEquals("18호차 6C, 어른 2명", again.journey.seatAndPassengers)
        // 시각은 홈의 조회 시각으로 채우지 않는다. 직접 확인 카드가 된다.
        journey = null
        val direct = reply(sent(see(seats)), confirm("c3")).single() as ConfirmCommand.ShowCard
        assertTrue(direct.direct)
        assertEquals("서울 → 대전", direct.journey.section)
        assertNull(direct.journey.dateTime)
    }

    @Test
    fun changingOnlyTheDateKeepsRouteAndPassengers() {
        toCard()
        val before = inner.homeValues
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("date" to "2026-12-25")))
        assertEquals(before - HomeField.DATE, inner.homeValues)
        see(home(date = "2026년 12월 25일 (금) 15:20"))
        assertEquals(before + (HomeField.DATE to "2026년 12월 25일 (금) 15:20"), inner.homeValues)
        // 새 날짜로 다시 온 카드에 구간과 인원이 그대로 있다.
        listOf(trains, sheet, seats).forEach { see(it) }
        inner.onPicked()
        journey = Journey(null, null, null, "16:10", "5호차 2A", null)
        val card = reply(sent(see(seats)), confirm("c2")).single() as ConfirmCommand.ShowCard
        assertEquals(listOf("서울 → 대전", "12월 25일(금) 16:10", "5호차 2A, 어른 1명"), card.journey.run { listOf(section, dateTime, seatAndPassengers) })
    }

    @Test
    fun editSendsNoAndChangesOnlyThatValue() {
        toCard()
        assertEquals(
            listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange, ConfirmCommand.ReadScreen),
            choose("c1", ConfirmChoice.EDIT),
        )
        val no = sent(see(seats))
        assertEquals("c1" to "NO", no.confirmId to no.answer)
        assertTrue(reply(no, declined).isEmpty())
        assertTrue(reply(no, allow("c1")).isEmpty())
        assertTrue(see(seats).isEmpty()) // 듣는 동안에는 아무것도 하지 않는다.
        run(g.onEdited(mapOf("arrival" to "부산")))
        // 좌석 화면에는 도착역 칸이 없다. 예매를 다시 묻지 않고 서버에 넘긴다.
        val ask = (see(seats).single() as ConfirmCommand.Guide).turn as GuideTurn.AskServer
        assertEquals(ConnectomeStep.Reason.GOAL_CHANGED, ask.reason)
        // 홈에 오면 도착역만 다시 고르고, 맞는 날짜는 건너뛴다.
        assertEquals("e03b-arrival", edge(see(home())))
        assertEquals("e08-search", edge(see(home(arrival = "부산"))))
        // 바꾼 뒤에는 다시 확인한다.
        listOf(trains, sheet, seats).forEach { see(it) }
        inner.onPicked()
        assertNull(sent(see(seats)).confirmId)
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun editedDateAndPassengersGoToTheirOwnField() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("date" to "2026-12-25", "passengers" to "2", "arrival" to "대전")))
        assertEquals("e04-date", edge(see(home())))
        val moved = home(date = "2026년 12월 25일 (금) 15:20")
        assertEquals("e06-passenger", edge(see(moved)))
        see(passenger)
        // 인원은 화면 글자와 비교하지 않는다. 한 번 열었으면 다시 시키지 않는다.
        assertEquals("e08-search", edge(see(moved)))
        listOf(trains, sheet, seats).forEach { see(it) }
        inner.onPicked()
        assertFalse(sent(see(seats)).requestId.isBlank())
    }

    @Test
    fun editedSeatIsPickedAgainOnTheSameScreen() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("seat" to "창가")))
        assertEquals("NO", sent(see(seats)).answer) // 「아니요」를 먼저 보내고 다음 화면에서 안내한다.
        assertEquals("e10a-pick-seat", edge(see(seats)))
    }

    @Test
    fun cancelledOrEmptyEditReturnsToANewCard() {
        val quit = listOf({ g.askAgain() }, { g.onEdited(emptyMap()) }, { g.onEdited(mapOf("arrival" to "대전")) })
        toCard("c0")
        quit.forEachIndexed { i, stop ->
            choose("c$i", ConfirmChoice.EDIT)
            see(seats)
            run(stop())
            val again = sent(see(seats))
            assertEquals("USER", again.stuck)
            assertNull(again.confirmId)
            assertTrue(reply(again, confirm("c${i + 1}")).single() is ConfirmCommand.ShowCard)
        }
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun noAnswerIsNotSentFromAnotherOrSensitiveScreen() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        assertTrue(see(loginForm).isEmpty())
        assertTrue(log.filterIsInstance<ConfirmCommand.Send>().none { it.request.answer != null })
        // 값을 말하면 지나간 화면의 명령을 다시 낸다.
        run(g.onEdited(mapOf("arrival" to "부산")))
        assertTrue((see(loginForm).single() as ConfirmCommand.Guide).turn is GuideTurn.Wait)
    }

    @Test
    fun waitKeepsScreenNumberAndApproval() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        val yes = sent(see(seats))
        val wait = reply(yes, """"status":"WAIT","reason":"AI_TIMEOUT","retryAfterMs":3000""").single() as ConfirmCommand.Wait
        val retry = sent(run(g.askWaiting(wait.requestId)))
        assertEquals(yes.snapshotId, retry.snapshotId)
        assertNotEquals(yes.requestId, retry.requestId)
        assertEquals("WAITING", retry.stuck)
        assertTrue(run(g.askWaiting(wait.requestId)).isEmpty()) // 늦게 울린 앞 타이머
        reply(retry, allow("c1"))
        assertEquals(1, highlights.size)
    }

    @Test
    fun lateApprovalAfterWaitDoesNotHighlightBeforePolling() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        val yes = sent(see(seats))
        val wait = reply(yes, """"status":"WAIT","reason":"AI_TIMEOUT","retryAfterMs":3000""").single() as ConfirmCommand.Wait

        assertTrue(reply(yes, allow("c1")).isEmpty())
        assertTrue(highlights.isEmpty())
        assertEquals(yes, g.pending)

        val retry = sent(run(g.askWaiting(wait.requestId)))
        assertTrue(reply(yes, allow("c1")).isEmpty())
        assertTrue(reply(retry, allow("c1")).single() is ConfirmCommand.Highlight)
        assertTrue(reply(retry, allow("c1")).isEmpty())
        assertEquals(1, highlights.size)
    }

    @Test
    fun pollingBeforeWaitKeepsTheOriginalRequest() {
        val first = toReserve()

        assertTrue(run(g.askWaiting(first.requestId)).isEmpty())
        assertEquals(first, g.pending)
        assertTrue(reply(first, """"status":"WAIT","reason":"AI_TIMEOUT","retryAfterMs":3000""").single() is ConfirmCommand.Wait)
        val retry = sent(run(g.askWaiting(first.requestId)))
        assertNotEquals(first.requestId, retry.requestId)
        assertTrue(run(g.askWaiting(retry.requestId)).isEmpty())
        assertEquals(retry, g.pending)
    }

    @Test
    fun otherAnswersAndNoAnswerNeverHighlight() {
        val first = toReserve()
        assertEquals(first, g.pending) // 끊김 뒤에는 같은 요청을 다시 보낸다.
        assertTrue(reply(first, """"status":"PICK_BY_USER","reason":"AI_UNSURE"""").single() is ConfirmCommand.Other)
        assertNull(g.pending)
        run(g.askAgain())
        val again = sent(see(seats))
        assertEquals("USER", again.stuck)
        assertTrue(reply(again, """"status":"NEW_STATUS"""").single() is ConfirmCommand.Other)
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun unsureAiGivesNeitherCardNorHighlight() {
        // 점수가 0.9 미만이면 확인할 칸이 맞는지도 모른다. 카드를 띄우지 않고 직접 고르게 한다.
        val low = """"source":"AI","confidence":0.5,"""
        fun unsure(body: String) = body.replace(""""source":"MAP",""", low).also { assertTrue(low in it) }
        val first = reply(toReserve(), unsure(confirm("c1"))).single() as ConfirmCommand.Other
        assertTrue(first.action is GuideAction.PickByUser)
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        reply(sent(see(seats)), confirm("c2"))
        choose("c2", ConfirmChoice.APPROVE)
        assertTrue(reply(sent(see(seats)), unsure(allow("c2"))).single() is ConfirmCommand.Other)
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun tappingTheButtonClosesCardAndIsNotGuidedAgain() {
        toCard()
        assertTrue(run(g.onTap(b("닫기"))).isEmpty())
        assertEquals(listOf(ConfirmCommand.Clear), run(g.onTap(b("예매"))))
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        assertTrue(see(seats).isEmpty()) // 다음 화면이 늦게 떠도 다시 묻거나 짚지 않는다.
        assertNull(sent(see(reserved)).confirmId) // 다음 화면의 버튼은 따로 확인한다.
        assertTrue(highlights.isEmpty())
    }

    @Test
    fun stopSilencesEverything() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        val yes = sent(see(seats))
        assertEquals(listOf(ConfirmCommand.Clear), run(g.stop()))
        assertTrue(reply(yes, allow("c1")).isEmpty())
        assertTrue(run(g.askWaiting(yes.requestId)).isEmpty())
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty())
        assertTrue(see(seats).isEmpty())
        assertTrue(run(g.stop()).isEmpty())
    }

    @Test
    fun seatGuideIsClearedBeforeAsking() {
        toReserve()
        // 자리 고르기 테두리가 남은 채로 서버에 묻지 않는다.
        assertEquals(ConfirmCommand.Clear, log[log.size - 2])
    }

    @Test
    fun paymentScreenIsNeverSentAfterEdit() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("arrival" to "부산")))
        see(reserved)
        val turn = (see(listOf(t("결제할 티켓"))).single() as ConfirmCommand.Guide).turn
        assertTrue("$turn", turn is GuideTurn.Wait && !turn.step.sendScreen)
    }

    @Test
    fun stopAnswersAreNotAskedAgainByThemselves() {
        reply(toReserve(), """"status":"STOP","reason":"SENSITIVE_SCREEN"""")
        assertTrue(see(seats).isEmpty())
        assertTrue(inner.isGuiding)
        run(g.askAgain())
        reply(sent(see(seats)), """"status":"STOP","reason":"NO_AI_CONSENT"""")
        assertFalse(inner.isGuiding) // 서버가 세션을 끝냈다.
        assertTrue(run(g.askAgain()).isEmpty())
        assertTrue(see(seats).isEmpty())
    }

    @Test
    fun editedDepartureIsComparedOnHome() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("departure" to "용산")))
        assertEquals("e02-departure", edge(see(home())))
        see(listOf(t("출발역 선택"), b("닫기"), b("서울"), b("용산")))
        // 다른 역을 골랐으면 조회로 넘어가지 않고 출발역을 다시 안내한다.
        assertEquals("e02-departure", edge(see(home())))
        assertEquals("e08-search", edge(see(home().map { if (it.text == "출발역 서울") b("출발역 용산") else it })))
    }

    @Test
    fun editedStationWithSuffixIsTheSameStation() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("arrival" to "부산역", "departure" to "서울역")))
        // 출발역은 화면과 같은 역이라 도착역만 다시 안내한다.
        assertEquals("e03b-arrival", edge(see(home())))
        val pick = (see(listOf(t("도착역 선택"), b("닫기"), b("대전"), b("부산"))).single() as ConfirmCommand.Guide).turn as GuideTurn.Show
        assertEquals("'부산'을 누르세요", pick.step.say)
        assertEquals("e08-search", edge(see(home("부산"))))
    }

    @Test
    fun menuEditDropsThePermittedHighlight() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        reply(sent(see(seats)), allow("c1"))
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange), run(g.onMenuEdit()))
        assertTrue(see(seats).isEmpty())
        run(g.askAgain())
        assertNull(sent(see(seats)).confirmId)
        assertEquals(1, highlights.size)
    }

    @Test
    fun changedBookingClosesTheCardAndIsConfirmedAgain() {
        toCard()
        assertTrue(see(seats).isEmpty()) // 다시 읽기만 한 것으로는 닫지 않는다.
        journey = full.copy(seat = "18호차 7A")
        val changed = see(seats)
        assertEquals(ConfirmCommand.Clear, changed.first())
        val again = sent(changed)
        assertNull(again.confirmId)
        assertTrue(choose("c1", ConfirmChoice.APPROVE).isEmpty()) // 옛 카드의 버튼
        val card = reply(again, confirm("c2")).single() as ConfirmCommand.ShowCard
        assertEquals("18호차 7A, 어른 1명", card.journey.seatAndPassengers)
        choose("c2", ConfirmChoice.APPROVE)
        reply(sent(see(seats)), allow("c2"))
        assertEquals(1, highlights.size)
    }

    @Test
    fun changedBookingRightAfterApprovalIsNotAnsweredYes() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        journey = full.copy(seat = "18호차 7A")
        assertNull(sent(see(seats)).confirmId)
        assertTrue(log.filterIsInstance<ConfirmCommand.Send>().none { it.request.answer == "YES" })
    }

    @Test
    fun changedScreenTextClosesTheDirectCard() {
        journey = null // 여정을 못 읽으면 화면 글자로 본다.
        toCard()
        assertTrue(see(seats).isEmpty())
        val changed = see(seats + t("18호차 7A 선택됨"))
        assertEquals(ConfirmCommand.Clear, changed.first())
        assertNull(sent(changed).confirmId)
    }

    @Test
    fun changedBookingOnTheSameSnapshotIsReadAgainFirst() {
        toCard()
        journey = full.copy(passengers = "어른 2명")
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), run(g.onScreen("s$snapshot", seats)))
        assertNull(sent(see(seats)).confirmId)
    }

    @Test
    fun changedBookingDropsThePermissionOnTheSameSnapshot() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        val yes = sent(see(seats))
        journey = full.copy(seat = "18호차 7A")
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), run(g.onScreen("s$snapshot", seats)))
        assertTrue(reply(yes, allow("c1")).isEmpty()) // 옛 자리로 받은 허락
        assertTrue(highlights.isEmpty())
        assertNull(sent(see(seats)).confirmId)
    }

    @Test
    fun changedBookingClearsTheHighlightOnTheSameSnapshot() {
        toCard()
        choose("c1", ConfirmChoice.APPROVE)
        reply(sent(see(seats)), allow("c1"))
        assertTrue(run(g.onScreen("s$snapshot", seats)).isEmpty())
        journey = full.copy(seat = "18호차 7A")
        assertEquals(listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen), run(g.onScreen("s$snapshot", seats)))
        assertNull(sent(see(seats)).confirmId)
    }

    @Test
    fun noIsSentEvenIfTheNewValueComesBeforeTheReread() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("arrival" to "부산")))
        assertTrue(run(g.onScreen("s$snapshot", seats)).isEmpty()) // 카드 때의 화면 번호로는 보내지 않는다.
        val commands = see(seats)
        val no = sent(commands)
        assertEquals("c1" to "NO", no.confirmId to no.answer)
        // 「아니요」와 다음 물음은 화면 번호가 다르다.
        assertEquals(ConfirmCommand.ReadScreen, commands.last())
        val ask = (see(seats).single() as ConfirmCommand.Guide).turn as GuideTurn.AskServer
        assertEquals(ConnectomeStep.Reason.GOAL_CHANGED, ask.reason)
        assertNotEquals(no.snapshotId, ask.snapshotId)
        assertEquals("e03b-arrival", edge(see(home())))
        assertEquals(1, log.filterIsInstance<ConfirmCommand.Send>().count { it.request.answer == "NO" })
    }

    @Test
    fun noIsSentBeforeSeatIsPickedAgainOrEditIsCancelled() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.askAgain())
        assertEquals("c1" to "NO", sent(see(seats)).let { it.confirmId to it.answer })
        val again = sent(see(seats))
        assertEquals("USER", again.stuck)
        assertNull(again.answer)
        reply(again, confirm("c2"))
        choose("c2", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("seat" to "창가")))
        assertEquals("c2" to "NO", sent(see(seats)).let { it.confirmId to it.answer })
        assertEquals("e10a-pick-seat", edge(see(seats)))
    }

    private fun noSent() = log.filterIsInstance<ConfirmCommand.Send>().count { it.request.answer == "NO" }

    @Test
    fun oldNoIsDroppedAfterLeavingForHomeAndEditing() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        see(home())
        run(g.onEdited(mapOf("arrival" to "부산")))
        see(seats)
        assertEquals(0, noSent())
        // 고친 목표로 안내는 이어진다.
        assertEquals("e03b-arrival", edge(see(home())))
    }

    @Test
    fun oldNoIsDroppedAfterLeavingWithTheSameSnapshotId() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)

        run(g.onScreen("s$snapshot", home()))
        see(seats)

        assertEquals(0, noSent())
    }

    @Test
    fun oldNoIsDroppedAfterLeavingForLogin() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        see(loginForm)
        see(seats)
        assertEquals(0, noSent())
        // 수정하지 않기로 하면 처음부터 다시 확인한다. 로그인 화면을 거쳤으니 자리부터 다시 고른다.
        run(g.askAgain())
        assertEquals("e10a-pick-seat", edge(see(seats)))
        inner.onPicked()
        val again = sent(see(seats))
        assertNull(again.confirmId)
        assertEquals(0, noSent())
    }

    @Test
    fun noIsDroppedWhenTheScreenWasLeft() {
        toCard()
        choose("c1", ConfirmChoice.EDIT)
        run(g.onEdited(mapOf("arrival" to "부산")))
        assertEquals("e03b-arrival", edge(see(home())))
        assertTrue(log.filterIsInstance<ConfirmCommand.Send>().none { it.request.answer == "NO" })
    }

    @Test
    fun sameWaitTwiceStartsOneTimer() {
        val wait = """"status":"WAIT","reason":"AI_TIMEOUT","retryAfterMs":3000"""
        val first = toReserve()
        assertTrue(reply(first, wait).single() is ConfirmCommand.Wait)
        assertTrue(reply(first, wait).isEmpty())
        val retry = sent(run(g.askWaiting(first.requestId)))
        assertTrue(reply(first, wait).isEmpty()) // 늦게 온 앞 WAIT
        assertTrue(reply(retry, wait).single() is ConfirmCommand.Wait) // 다시 물은 것의 WAIT는 새로 기다린다.
        assertTrue(reply(retry, wait).isEmpty())
    }
}
