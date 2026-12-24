package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class BookingProtectionTest {
    private fun buttons(vararg labels: String) = labels.map { UiText("BUTTON", it) }
    private val seats = listOf("좌석 선택", "순방향", "창측", "내측").map { UiText("TEXT", it) } + buttons("예매", "닫기")
    private val env = RailEnvironment("6.0", 600, 1.3f, 1080, 2400)
    private val journey = Journey("서울", "대전", "12월 24일", "15:45", "가상 좌석", "어른 1명")
    private val button = BookingButton(7, "예매", PixelBox(10, 300, 300, 380))
    private var page = BookingScreen(button, env, seats, journey)
    private val guide = ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }) { KorailV6.map }
    private val commands = mutableListOf<ConfirmCommand>()
    private val sent = mutableListOf<ConfirmRequest>()
    private val callbacks = mutableListOf<() -> Unit>()
    private var id = 0
    private var reads = 0
    private val flow = BookingFlow(
        guide, RetryTimer { _, action -> callbacks.add(action); Cancelable {} },
        { reads++; page }, { commands.add(it) },
        { _, request, _ -> sent.add(request) }, {}, { (++id).toString() },
    )

    private fun reserve() {
        assertTrue(guide.start("book_ticket", mapOf("arrival" to "대전", "date" to "2026-12-24")))
        flow.onScreen(listOf(UiText("TEXT", "어디로 떠나볼까요?")) +
            buttons("열차 조회", "장바구니", "출발역 서울", "출발역 도착역 바꾸기", "도착역 대전",
                "가는날 2026년 12월 24일 (목) 15:20", "인원, 어른 1명", "좌석 일반석"))
        val trains = buttons("이전날", "다음날", "조회옵션", "새로고침")
        flow.onScreen(trains)
        flow.onScreen(trains + buttons("좌석 선택", "바로 예매", "운행 정보", "일반실"))
        flow.onScreen(seats)
        guide.onPicked()
        flow.onScreen(seats)
        assertEquals(1, sent.size)
    }

    private fun reply(action: GuideAction): Boolean {
        val request = sent.last()
        return flow.receive(InterpretedResponse(request.requestId, request.snapshotId, action))
    }

    private fun approve() {
        reserve()
        assertTrue(reply(GuideAction.ConfirmBeforeTap(C1Target(7), C1Confirm("card", "가상 정보", "BOOK"))))
        flow.onChoice("card", ConfirmChoice.APPROVE)
        assertEquals(2, sent.size)
    }

    private val highlight = GuideAction.Highlight(C1Target(7), TapPolicy.CONFIRM_THEN_GUIDE, null, null, "card")

    @Test fun paymentCancelsPendingPollEvenWhenCallbackRuns() {
        reserve()
        assertTrue(reply(GuideAction.Wait(500, "WAITING", null)))
        val before = reads
        flow.onScreen(listOf(UiText("TEXT", "카드 번호"), UiText("INPUT", "가상값", true)))
        callbacks.single().invoke()
        assertEquals(before, reads)
        assertEquals(1, sent.size)
        assertFalse(reply(highlight))
        assertTrue(guide.waiting)
        assertTrue(commands.none { it is ConfirmCommand.Highlight })
    }

    @Test fun changedWindowBeforeReplyPermanentlyRevokesApproval() {
        approve()
        val old = page
        page = BookingScreen(button, env, seats + UiText("TEXT", "결제 수단"), journey)
        assertFalse(reply(highlight))
        page = old
        assertFalse(reply(highlight))
        assertEquals(ConfirmCommand.Clear, commands.last())
        assertTrue(commands.none { it is ConfirmCommand.Highlight })
    }

    @Test fun changedPositionRejectsEvenAnIdenticalLabelAndIndex() {
        approve()
        page = BookingScreen(BookingButton(7, "예매", PixelBox(10, 400, 300, 480)), env, seats, journey)
        assertFalse(reply(highlight))
        assertTrue(commands.none { it is ConfirmCommand.Highlight })
    }

    @Test fun expiredCardCannotHighlight() {
        approve()
        callbacks.single().invoke()
        assertFalse(reply(highlight))
        assertTrue(commands.none { it is ConfirmCommand.Highlight })
    }

    @Test fun loginDuringAnEditRequiresFreshConfirmationOnReturn() {
        reserve()
        assertTrue(reply(GuideAction.ConfirmBeforeTap(C1Target(7), C1Confirm("card", "가상 정보", "BOOK"))))
        flow.onChoice("card", ConfirmChoice.EDIT)
        assertEquals("NO", sent.last().answer)
        val beforeLogin = sent.size
        flow.onScreen(listOf(UiText("TEXT", "로그인"), UiText("INPUT", "", true)))
        flow.onEdited(mapOf("arrival" to "부산"))
        assertEquals(beforeLogin, sent.size)
        page = BookingScreen(BookingButton(7, "예매", PixelBox(10, 400, 300, 480)), env, seats, journey)
        flow.onScreen(seats)
        guide.onPicked()
        flow.onScreen(seats)
        assertEquals(beforeLogin + 1, sent.size)
        assertNull(sent.last().confirmId)
        assertNull(sent.last().answer)
        assertNotEquals(sent.first().snapshotId, sent.last().snapshotId)
        assertTrue(commands.none { it is ConfirmCommand.Highlight })
    }

    @Test fun lateActionsDuringPaymentCannotReviveThePreviousApproval() {
        approve()
        flow.onScreen(listOf(UiText("TEXT", "결제할 티켓")), soundEnabled = false)
        val wait = (commands.last() as ConfirmCommand.Guide).turn as GuideTurn.Wait
        assertNull(wait.step.say)
        val count = commands.size
        flow.onChoice("card", ConfirmChoice.APPROVE)
        flow.onEdited(mapOf("arrival" to "부산"))
        flow.onTap(UiText("BUTTON", "예매"))
        callbacks.single().invoke()
        assertFalse(reply(highlight))
        assertEquals(count, commands.size)
        assertEquals(2, sent.size)
        assertTrue(guide.waiting)
        assertTrue(commands.none { it is ConfirmCommand.Highlight })
    }

    @Test fun payloadContainsOnlyTheVerifiedButton() {
        val privateText = UiText("TEXT", "가상 정보 987654")
        val payload = requireNotNull(BookingScreen(button, env, seats + privateText, journey).payload())
        assertFalse(payload.toString().contains("987654"))
        assertEquals(setOf("elements"), payload.keys)
        for (signal in listOf("카드번호", "결제할 티켓", "보안 키패드")) {
            assertNull(BookingScreen(button, env, seats + UiText("TEXT", signal), journey).payload())
        }
    }
}
