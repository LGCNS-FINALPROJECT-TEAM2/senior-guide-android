package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 313 카드(3.5.3.3)와 상태 처리기(3.5.3.2)를 이어 본 시나리오 8개(12/23 박선아님과 정함).
 * [Card]는 카드 쪽이 알려 준 규칙만 흉내 낸 것이다. 실제 카드, 기기, 서버 결과가 아니다.
 */
class BookingCardScenarioTest {

    /** 띄울 때 받은 confirmId를 돌려주고, 카드마다 한 번만 보낸다. 세 줄 중 하나라도 null이면 「확인했어요」를 보인다. */
    private inner class Card {
        var id: String? = null
        private var direct = false
        fun show(section: String?, date: String?, seat: String?, confirmId: String) {
            id = confirmId
            direct = section == null || date == null || seat == null
        }
        fun close() { id = null }
        fun press(choice: ConfirmChoice) {
            val now = id ?: return
            val visible = setOf(ConfirmChoice.EDIT, if (direct) ConfirmChoice.CHECKED else ConfirmChoice.APPROVE)
            assertTrue("없는 버튼 $choice", choice in visible)
            id = null
            delivered += now to choice
            run(guide.onChoice(now, choice))
        }
    }

    private fun b(text: String) = UiText("BUTTON", text)
    private fun t(text: String) = UiText("TEXT", text)
    private fun home(date: String = "2026년 12월 24일 (목) 15:20") = listOf(
        t("어디로 떠나볼까요?"), b("열차 조회"), b("장바구니"), b("출발역 서울"), b("출발역 도착역 바꾸기"),
        b("도착역 대전"), b("가는날 $date"), b("인원, 어른 1명"), b("좌석 일반석"),
    )
    private val trains = listOf(b("이전날"), b("다음날"), b("조회옵션"), b("새로고침"))
    private val sheet = trains + listOf(b("좌석 선택"), b("바로 예매"), b("운행 정보"), b("일반실"))
    private val seats = listOf(t("좌석 선택"), t("순방향"), t("창측"), t("내측"), b("예매"), b("닫기"))

    private val read = Journey("서울", "대전", "12월 24일(목)", "15:45", "18호차 6C", "어른 1명")
    private var journey = read
    private var snapshot = 0
    private var request = 0
    private var highlights = 0
    private val delivered = mutableListOf<Pair<String, ConfirmChoice>>()
    private val sent = mutableListOf<ConfirmRequest>()
    private val card = Card()
    private val inner = ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }) { KorailV6.map }
    private val guide = ConfirmingGuide(inner, { journey }, { "r${++request}" })

    private fun run(commands: List<ConfirmCommand>) = commands.forEach {
        when (it) {
            is ConfirmCommand.ShowCard -> card.show(it.journey.section, it.journey.dateTime, it.journey.seatAndPassengers, it.confirm.confirmId)
            is ConfirmCommand.Clear -> card.close()
            is ConfirmCommand.Send -> sent += it.request
            is ConfirmCommand.Highlight -> highlights++
            else -> Unit
        }
    }
    private fun see(elements: List<UiText>): List<ConfirmCommand> = guide.onScreen("s${++snapshot}", elements).also { run(it) }
    private fun reply(r: ConfirmRequest, body: String) =
        run(guide.onResponse(GuideResponseInterpreter.next("""{"requestId":"${r.requestId}","snapshotId":"${r.snapshotId}","source":"MAP",$body}""")))
    private fun ask(id: String) = reply(sent.last(), """"status":"CONFIRM","target":{"idx":7},"confirm":{"confirmId":"$id","say":"누를까요?","kind":"BOOK"}""")
    private fun allow(id: String) = reply(sent.last(), """"status":"GUIDE","target":{"idx":7},"tapPolicy":"CONFIRM_THEN_GUIDE","confirmedId":"$id"""")

    /** [fromHome]이 false면 홈을 보지 않고 열차 목록에서 시작한다. 홈에서 본 값이 없어 빈칸을 채울 수 없다. */
    private fun toSeats(fromHome: Boolean = true) {
        if (!inner.isGuiding) inner.start("book_ticket", mapOf("arrival" to "대전", "date" to "2026-12-24"))
        (if (fromHome) listOf(home(), trains, sheet, seats) else listOf(trains, sheet, seats)).forEach { see(it) }
        inner.onPicked()
        see(seats)
    }

    @Test
    fun s1ApproveHighlightsOnce() {
        toSeats()
        ask("c-1")
        card.press(ConfirmChoice.APPROVE)
        assertEquals(listOf("c-1" to ConfirmChoice.APPROVE), delivered)
        see(seats)
        assertEquals("YES", sent.last().answer)
        assertEquals(0, highlights)
        allow("c-1")
        assertEquals(1, highlights)
    }

    @Test
    fun s2SecondPressDeliversNothing() {
        s1ApproveHighlightsOnce()
        card.press(ConfirmChoice.APPROVE)
        run(guide.onChoice("c-1", ConfirmChoice.APPROVE)) // 카드가 잘못 두 번 보내도 막는다.
        allow("c-1")
        assertEquals(1, delivered.size)
        assertEquals(1, highlights)
    }

    @Test
    fun s3AnyMissingValueUsesCheckedAndIsAccepted() {
        val missing = listOf(
            read.copy(departure = null), read.copy(arrival = null), read.copy(date = null),
            read.copy(time = null), read.copy(seat = null), read.copy(passengers = null),
        )
        toSeats(fromHome = false)
        missing.forEachIndexed { i, value ->
            journey = value
            ask("d-$i")
            card.press(ConfirmChoice.CHECKED)
            see(seats)
            assertEquals("$value", "d-$i" to "YES", sent.last().confirmId to sent.last().answer)
            reply(sent.last(), """"status":"PICK_BY_USER","reason":"AI_UNSURE"""")
            see(seats)
        }
        assertEquals(0, highlights)
    }

    @Test
    fun s4EditChangesOnlyTheSpokenValue() {
        toSeats()
        ask("c-1")
        card.press(ConfirmChoice.EDIT)
        see(seats)
        assertEquals("NO", sent.last().answer)
        run(guide.onEdited(mapOf("date" to "2026-12-25")))
        val turn = (see(home()).single() as ConfirmCommand.Guide).turn as GuideTurn.Show
        assertEquals("e04-date", turn.step.edge.id)
        allow("c-1")
        assertEquals(0, highlights)
    }

    @Test
    fun s5ChangedDateUsesOnlyTheNewCard() {
        toSeats()
        ask("c-1")
        toSeats() // 날짜를 바꾸러 홈에 다녀왔다. 옛 카드는 닫힌다.
        assertNull(card.id)
        ask("c-2")
        run(guide.onChoice("c-1", ConfirmChoice.APPROVE))
        card.press(ConfirmChoice.APPROVE)
        see(seats)
        assertEquals("c-2", sent.last().confirmId)
        allow("c-1")
        assertEquals(0, highlights)
    }

    @Test
    fun s6LeavingTheScreenClosesTheCardButRereadingDoesNot() {
        toSeats()
        ask("c-1")
        see(seats)
        assertEquals("c-1", card.id)
        see(sheet)
        card.press(ConfirmChoice.APPROVE)
        assertTrue(delivered.isEmpty())
        assertEquals(0, highlights)
    }

    @Test
    fun s7NothingIsDeliveredWhileAsking() {
        toSeats()
        assertNull(card.id)
        card.press(ConfirmChoice.APPROVE)
        run(guide.onChoice("c-1", ConfirmChoice.APPROVE))
        assertTrue(delivered.isEmpty())
        assertEquals(1, sent.size)
    }

    @Test
    fun s8StartCardApprovalDoesNotPass() {
        toSeats()
        run(guide.onChoice("start-card", ConfirmChoice.APPROVE))
        allow("start-card")
        assertEquals(0, highlights)
        assertTrue(sent.none { it.answer != null })
    }

    @Test
    fun endingGuidanceClosesTheCard() {
        toSeats()
        ask("c-1")
        run(guide.stop())
        assertNull(card.id)
        assertEquals(0, highlights)
    }
}
