package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.Connectome
import kr.co.lgcns.dotori.data.route.ConnectomeLoader
import kr.co.lgcns.dotori.data.route.ConnectomeStep
import kr.co.lgcns.dotori.data.route.HomeField
import kr.co.lgcns.dotori.data.route.KorailV6
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.data.route.string
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 3.5.1.3 연속 안내 경로 재생. 커넥톰은 실제 v6 파일이고 화면 글자는 손으로 만든 모의 글자다. 기기 결과가 아니다.
 */
class ContinuousGuideTest {

    private val slots = mapOf("arrival" to "대전", "date" to "2026-12-24") // 서버가 주는 형식
    private val other = "2026년 12월 30일 (수) 15:20"
    private var snapshot = 0

    private fun b(text: String) = UiText("BUTTON", text)
    private fun t(text: String) = UiText("TEXT", text)

    private fun home(arrival: String? = "대전", date: String? = "2026년 12월 24일 (목) 15:20", departure: String = "서울") = listOf(
        t("어디로 떠나볼까요?"), b("열차 조회"), b("장바구니"), b("출발역 $departure"), b("출발역 도착역 바꾸기"),
        b("도착역 ${arrival.orEmpty()}"), b("가는날 ${date.orEmpty()}"), b("인원, 어른 1명"), b("좌석 일반석"),
    )
    private fun station(title: String, vararg names: String) = listOf(t("$title 선택"), b("닫기")) + names.map { b(it) }
    private fun calendar(month: String, vararg days: String) =
        listOf(t("가는날 선택"), t(month), b("선택 완료"), t("시간대 선택"), b("이전달"), b("다음달"), b("오후 2시")) + days.map { b(it) }
    private val date = calendar("2026년 12월", "12월 4일 (금)", "12월 24일 (목)", "12월 25일 (금)")
    private val passenger = listOf(t("인원 선택"), t("어른"), t("경로"), t("어린이"), b("선택 완료"))
    private val trains = listOf(b("이전날"), b("다음날"), b("조회옵션"), b("새로고침"))
    private val sheet = trains + listOf(b("좌석 선택"), b("바로 예매"), b("운행 정보"), b("일반실"))
    private val seats = listOf(t("좌석 선택"), t("순방향"), t("창측"), t("내측"), b("예매"), b("닫기"))
    private val reserved = listOf(t("승차권 예약이 완료되었습니다"), b("결제"))
    private val payment = listOf(t("결제할 티켓"))
    private val paid = listOf(t("결제 완료"))
    private val loading = listOf(t("·"))
    private val unknown = List(12) { b("메뉴 $it") }

    private fun guide(map: Connectome? = KorailV6.map, slots: Map<String, String> = this.slots) =
        ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }) { map }.also { assertTrue(it.start("book_ticket", slots)) }

    private fun ContinuousGuide.see(elements: List<UiText>) = onScreen("s${++snapshot}", elements)
    private fun edge(turn: GuideTurn?): String {
        assertTrue("$turn", turn is GuideTurn.Show)
        return (turn as GuideTurn.Show).step.edge.id
    }

    @Test
    fun fullJourneyGoesFromStationToSeatThenPaid() {
        val g = guide()
        val first = g.see(home("부산", other)) as GuideTurn.Show
        assertEquals("e03b-arrival", first.step.edge.id)
        assertTrue(first.firstStep && first.bubble)
        assertEquals("e03d-scroll-station", edge(g.see(station("도착역", "서울", "수원"))))
        val pick = g.see(station("도착역", "대전", "서대전")) as GuideTurn.Show
        assertEquals("e03c-pick-arrival", pick.step.edge.id)
        assertFalse(pick.bubble)
        assertEquals("e04-date", edge(g.see(home(date = other))))
        assertEquals("e05-pick-date", edge(g.see(date)))
        g.onTap(b("12월 24일 (목)"))
        assertEquals("e05b-date-done", edge(g.see(date)))
        assertEquals("e08-search", edge(g.see(home())))
        assertEquals("e09-pick-train", edge(g.see(trains)))
        assertEquals("e09b-seat-select", edge(g.see(sheet)))
        assertNull(g.see(sheet)) // 뒤의 열차 목록 글자가 같이 읽혀도 시트로 본다.
        assertEquals("e10a-pick-seat", edge(g.see(seats)))
        g.onPicked()
        assertEquals("e10-reserve", (g.see(seats) as GuideTurn.Confirm).step.edge.id)
        assertEquals("e10c-to-payment", (g.see(reserved) as GuideTurn.Confirm).step.edge.id)
        val pay = g.see(payment) as GuideTurn.Wait
        assertFalse(pay.step.sendScreen)
        // 결제 화면에서는 마지막 단계를 남겨 둔다.
        assertEquals(GuideProgress(7, 6), g.progress)
        assertEquals(2, g.progress?.remaining) // 지금 하는 결제와 결제 완료 화면
        val done = g.see(paid) as GuideTurn.Done
        assertEquals(GuideProgress(7, 7, done = true), done.progress)
        assertEquals(0, done.progress?.remaining)
        assertFalse(g.isGuiding)
        assertNull(g.progress)
        assertNull(g.see(paid))
    }

    @Test
    fun sameScreenGivesOneCommandAndReturningGivesItAgain() {
        val g = guide()
        assertEquals("e03b-arrival", edge(g.see(home("부산"))))
        repeat(3) { assertNull(g.see(home("부산"))) }
        g.see(station("도착역", "대전"))
        // 고르지 않고 돌아오면 같은 칸을 다시 안내한다.
        assertEquals("e03b-arrival", edge(g.see(home("부산"))))
    }

    @Test
    fun matchedStationIsSkipped() {
        assertEquals("e04-date", edge(guide().see(home("대전", other))))
        assertEquals("e08-search", edge(guide().see(home())))
    }

    @Test
    fun stationTitleWinsThenTapThenNoGuess() {
        // 도착역을 짚었지만 사용자가 출발역을 열었다. 대전을 출발역으로 고르게 하지 않는다.
        val g = guide()
        g.see(home("부산"))
        assertEquals("e03-pick-departure", edge(g.see(station("출발역", "서울", "대전"))))

        val both = listOf(t("출발역 선택"), t("도착역 선택"), b("닫기"), b("대전"))
        val tapped = guide()
        tapped.see(home("부산"))
        tapped.onTap(b("도착역 부산"))
        assertEquals("e03c-pick-arrival", edge(tapped.see(both)))

        val swapped = guide()
        swapped.see(home("부산"))
        swapped.onTap(b("출발역 도착역 바꾸기"))
        assertEquals(GuideTurn.Hold("K2_STATION", ConnectomeStep.Reason.NEED_HOME_ITEM), swapped.see(both))
    }

    @Test
    fun wrongDateIsNotTakenAsPickedAndTimeIsIgnored() {
        val g = guide()
        g.see(home(date = other))
        g.see(date)
        g.onTap(b("12월 25일 (금)"))
        assertNull(g.see(date))
        g.onTap(b("12월 24일 (목)"))
        assertEquals("e05b-date-done", edge(g.see(date)))
        g.onTap(b("오후 2시"))
        assertNull(g.see(date))
        g.onTap(b("12월 25일 (금)"))
        assertEquals("e05-pick-date", edge(g.see(date)))
    }

    @Test
    fun homeDateIsComparedByDayAndIgnoresTime() {
        assertEquals("e08-search", edge(guide().see(home(date = "2026년 12월 24일 (목) 09:00"))))
        // 같은 월 · 일이라도 해가 다르면 다른 날짜다.
        assertEquals("e04-date", edge(guide().see(home(date = "2027년 12월 24일 (금) 09:00"))))
        assertEquals("e04-date", edge(guide().see(home(date = "2026년 12월 4일 (금) 09:00"))))
        // 못 읽으면 다르다고 보지 않는다. 한 번 더 읽고 서버에 묻는다.
        val g = guide()
        assertEquals(GuideTurn.ReadAgain, g.see(home(date = "내일")))
        assertEquals(ConnectomeStep.Reason.ASK_HOME, (g.see(home(date = "내일")) as GuideTurn.AskServer).reason)
    }

    @Test
    fun calendarMovesToTheRightMonthBeforePicking() {
        val january = slots + ("date" to "2027-01-24")
        val g = guide(slots = january)
        g.see(home())
        // 12월 달력에 「12월 24일」이 있어도 짚지 않고 다음 달로 넘긴다.
        assertEquals("e04b-next-month", edge(g.see(date)))
        val next = calendar("2027년 1월", "1월 23일 (토)", "1월 24일 (일)")
        // v6은 연도가 붙은 말로 칸을 찾아 내년 날짜를 못 짚는다. 틀린 칸 대신 서버에 묻는다.
        assertEquals(ConnectomeStep.Reason.DATE_NOT_FOUND, (g.see(next) as GuideTurn.AskServer).reason)

        // 모의 v7: 칸 찾는 값만 date_md로 바꾼 사본.
        val v7 = requireNotNull(ConnectomeLoader.parse(KorailV6.text.replace("\"text_has\": \"{date_say}\"", "\"text_has\": \"{date_md}\"")))
        val g7 = guide(v7, january)
        g7.see(home())
        g7.see(date)
        val pick = g7.see(next) as GuideTurn.Show
        assertEquals("e05-pick-date", pick.step.edge.id)
        assertEquals("2027년 1월 24일을 누르세요", pick.step.say)
    }

    @Test
    fun eachMonthMoveIsGuidedAgain() {
        val g = guide(slots = slots + ("date" to "2027-02-04"))
        g.see(home())
        assertEquals("e04b-next-month", edge(g.see(date)))
        assertNull(g.see(date))
        // 한 달 넘겼지만 한 번 더 넘겨야 한다. 앞 안내는 누르면서 사라졌으므로 다시 낸다.
        assertEquals("e04b-next-month", edge(g.see(calendar("2027년 1월", "1월 4일 (월)"))))
    }

    @Test
    fun nothingReadSaysOnlySearch() {
        val only = "맞으면 '열차 조회'를 누르세요"
        val blank = home().map {
            when {
                it.text == "출발역 서울" -> b("출발역")
                it.text.startsWith("인원,") -> b("인원,")
                it.text.startsWith("좌석") -> b("좌석")
                else -> it
            }
        }
        assertEquals(only, (guide().see(blank) as GuideTurn.Show).step.say)
        val g = guide()
        g.see(home())
        g.see(trains)
        assertEquals(only, (g.see(home()) as GuideTurn.Show).step.say)
    }

    @Test
    fun stateWordsAreNotReadOut() {
        val real = home().map { if (it.text.startsWith("좌석")) b("좌석, 일반 좌석, 버튼") else it }
        assertTrue("좌석 일반. " in (guide().see(real) as GuideTurn.Show).step.say)
    }

    @Test
    fun calendarNeverGuesses() {
        fun reason(goal: String, screen: List<UiText>): ConnectomeStep.Reason? {
            val g = guide(slots = slots + ("date" to goal))
            g.see(home(date = other))
            return (g.see(screen) as? GuideTurn.AskServer)?.reason
        }
        val miss = ConnectomeStep.Reason.DATE_NOT_FOUND
        // 이미 지난 달로 넘어갔을 때, 달력 머리를 못 읽을 때, 칸이 없을 때, 같은 칸이 둘일 때
        assertEquals(miss, reason("2026-12-24", calendar("2027년 1월", "1월 24일 (일)")))
        assertEquals(miss, reason("2026-12-24", date.filterNot { it.text == "2026년 12월" }))
        assertEquals(miss, reason("2026-12-24", calendar("2026년 12월", "12월 25일 (금)")))
        assertEquals(miss, reason("2026-12-24", date + b("12월 24일 (목)")))
        // 「2월 4일」은 「12월 4일」 · 「12월 24일」이 아니다.
        assertEquals(miss, reason("2026-02-04", calendar("2026년 2월", "12월 4일 (금)", "12월 24일 (목)")))
        // 아래 요약 줄(TEXT)과 앞뒤 달 칸은 칸으로 세지 않는다.
        assertNull(reason("2026-12-24", date + t("2026년 12월 24일 (목)") + b("1월 1일 (금)")))
    }

    @Test
    fun readOutIsOnceAndSkipsSpokenValuesThatMatch() {
        val g = guide()
        assertTrue("출발역 서울" in (g.see(home()) as GuideTurn.Show).step.say)
        assertEquals("e07-pick-passenger", edge(g.see(passenger)))
        g.onPicked()
        assertEquals("e07b-passenger-ok", edge(g.see(passenger)))
        assertFalse("출발역 서울" in (g.see(home()) as GuideTurn.Show).step.say)

        val spoken = slots + ("departure" to "서울")
        val same = (guide(slots = spoken).see(home()) as GuideTurn.Show).step.say
        assertFalse("출발역" in same)
        assertTrue("인원 어른 1명" in same && "좌석 일반석" in same)
        // 말한 출발역과 화면이 다르면 조회로 넘어가지 않고 출발역부터 바꾸게 한다.
        assertEquals("e02-departure", edge(guide(slots = spoken).see(home(departure = "용산"))))
    }

    @Test
    fun unreadableHomeIsReadAgainOnceThenAsked() {
        val g = guide()
        assertEquals(GuideTurn.ReadAgain, g.see(home(arrival = null)))
        assertEquals(ConnectomeStep.Reason.ASK_HOME, (g.see(home(arrival = null)) as GuideTurn.AskServer).reason)
        assertEquals("e08-search", edge(g.see(home())))
    }

    @Test
    fun progressNeverGoesBackAndTotalIsFixed() {
        val g = guide()
        assertEquals(GuideProgress(7, 0), g.progress)
        g.see(home())
        assertEquals(GuideProgress(7, 1), g.progress)
        g.see(trains)
        g.see(sheet)
        assertEquals(GuideProgress(7, 3), g.progress)
        listOf(trains, home(), date, unknown).forEach {
            g.see(it)
            assertEquals(GuideProgress(7, 3), g.progress)
        }
        assertEquals(5, g.progress?.remaining)

        val route = listOf("A", "B", "C", "D", "E")
        val seen = listOf("A", "C", "B").runningFold(GuideProgress(5)) { p, s -> p.at(route, s) }.drop(1)
        assertEquals(listOf(1, 3, 3), seen.map { it.reached })
    }

    @Test
    fun progressIsHiddenWhenRouteIsUnknown() {
        assertNull(guide(map = null).progress)
        val noRoute = ConnectomeLoader.parse(KorailV6.copy { m -> m.copy(features = m.features.map { it.copy(route = emptyList()) }) })
        assertNull(guide(map = noRoute).progress)
    }

    @Test
    fun oldTicketBeforeReserveIsNotDone() {
        val g = guide()
        g.see(home())
        assertEquals(GuideTurn.Hold("K7_PAID", ConnectomeStep.Reason.NO_NEXT), g.see(paid))
        assertEquals(GuideProgress(7, 1), g.progress)
        assertTrue(g.isGuiding)
        assertEquals("e08-search", edge(g.see(home())))
    }

    @Test
    fun oldTicketAfterLeavingReservationIsNotDone() {
        val old = GuideTurn.Hold("K7_PAID", ConnectomeStep.Reason.NO_NEXT)
        fun reserving() = guide().also { g -> listOf(home(), trains, sheet, seats).forEach { g.see(it) } }
        // 좌석 화면 뒤 홈으로 돌아와 이전 승차권을 열었다(석주님 #64 리뷰 1).
        val g = reserving()
        g.see(home())
        val before = g.progress
        assertEquals(old, g.see(paid))
        assertEquals(before, g.progress)
        assertTrue(g.isGuiding)
        // 좌석이나 예약 완료 화면에서 등록되지 않은 승차권 목록을 거쳐 열어도 같다.
        val list = reserving()
        list.see(unknown)
        assertEquals(old, list.see(paid))
        val unpaid = reserving()
        listOf(reserved, unknown).forEach { unpaid.see(it) }
        assertEquals(old, unpaid.see(paid))
        // 결제 화면에서 홈으로 나왔다가 열어도 같다.
        val left = reserving()
        listOf(reserved, payment, home()).forEach { left.see(it) }
        assertEquals(old, left.see(paid))
        // 이전 승차권을 봤더라도 이번 결제를 마치면 완료다.
        listOf(trains, sheet, seats, reserved, payment).forEach { left.see(it) }
        assertTrue(left.see(paid) is GuideTurn.Done)
    }

    @Test
    fun oldTicketOpenedFromPaymentIsNotDone() {
        // 결제 화면에서 결제하지 않고 미등록 화면(승차권 목록 등)을 거쳐 이전 승차권을 열었다(3.5.1.4 석주님 댓글).
        fun paying() = guide().also { g -> listOf(home(), trains, sheet, seats, reserved, payment).forEach { g.see(it) } }
        val old = GuideTurn.Hold("K7_PAID", ConnectomeStep.Reason.NO_NEXT)
        val g = paying()
        assertNull(g.see(unknown)) // 결제 보호 중 미등록 화면에는 서버 문의를 만들지 않는다.
        assertEquals(old, g.see(paid))
        assertTrue(g.isGuiding)
        // 결제 동의만 눌렀거나, 결제를 눌렀다가 그만두고 결제 화면으로 돌아온 뒤에도 같다.
        val agreed = paying()
        agreed.onTap(b("결제 동의"))
        agreed.see(unknown)
        assertEquals(old, agreed.see(paid))
        val canceled = paying()
        canceled.onTap(b("59,800원 결제"))
        listOf(unknown, payment, unknown).forEach { canceled.see(it) }
        assertEquals(old, canceled.see(paid))
        // 비밀번호 칸이 있는 모르는 화면이나 로그인 대기를 거쳐 열어도 같다.
        val login = paying()
        login.see(listOf(t("로그인"), UiText("INPUT", "비밀번호", editable = true)))
        assertEquals(old, login.see(paid))
        val waited = paying()
        waited.onScreen("s${++snapshot}", trains, LoginFacts(required = true, state = LoginState.LOGGED_OUT))
        assertEquals(old, waited.see(paid))
        // 다시 눌러 마치면 완료다. 모르는 화면 없이 바로 이어져도 완료다.
        val again = paying()
        again.onTap(b("결제하기"))
        listOf(unknown, unknown).forEach { again.see(it) }
        assertTrue(again.see(paid) is GuideTurn.Done)
        assertTrue(paying().see(paid) is GuideTurn.Done)
    }

    @Test
    fun undecidedScreenStillEndsTheScreenBefore() {
        // 열차 목록과 시트가 비겨 정하지 못한 화면도 앞 화면을 떠난 것이다.
        val g = guide()
        listOf(home(), seats, payment).forEach { g.see(it) }
        assertNull(g.see(sheet))
        assertTrue(g.waiting)
        assertEquals(GuideTurn.Hold("K7_PAID", ConnectomeStep.Reason.NO_NEXT), g.see(paid))
        val d = guide()
        d.see(home(date = other))
        d.see(date)
        d.onTap(b("12월 24일 (목)"))
        d.see(sheet)
        assertEquals("e05-pick-date", edge(d.see(date)))
    }

    @Test
    fun paymentThroughCardScreensIsStillDone() {
        val g = guide()
        listOf(home(), trains, sheet, seats, reserved).forEach { g.see(it) }
        // 결제 화면에 비밀번호 칸이 있어 민감 화면으로 먼저 걸려도 결제 화면을 지난 것으로 본다.
        val card = payment + UiText("INPUT", "카드 비밀번호", editable = true)
        assertFalse((g.see(card) as GuideTurn.Wait).step.sendScreen)
        g.onTap(b("59,800원 결제")) // 이번 결제라는 근거(3.5.1.4)
        g.see(card)
        g.see(loading)
        g.see(unknown) // 카드사 화면
        assertTrue(g.see(paid) is GuideTurn.Done)
    }

    @Test
    fun sameDayInAnotherYearIsNotPicked() {
        // 달력 칸에는 연도가 없다. 머리의 연 · 월까지 맞아야 고른 것이다(석주님 #64 리뷰 2).
        val g = guide()
        g.see(home(date = other))
        assertEquals("e05-pick-date", edge(g.see(date)))
        val nextYear = calendar("2027년 12월", "12월 24일 (금)")
        assertEquals(ConnectomeStep.Reason.DATE_NOT_FOUND, (g.see(nextYear) as GuideTurn.AskServer).reason)
        g.onTap(b("12월 24일 (금)"))
        assertTrue(g.see(nextYear) is GuideTurn.AskServer)
        assertEquals("e05-pick-date", edge(g.see(date)))
        // 달력 머리를 못 읽었을 때 누른 것도 골랐다고 보지 않는다.
        val noHeader = date.filterNot { it.text == "2026년 12월" }
        g.see(noHeader)
        g.onTap(b("12월 24일 (목)"))
        assertTrue(g.see(noHeader) is GuideTurn.AskServer)
        assertEquals("e05-pick-date", edge(g.see(date)))
    }

    @Test
    fun calendarSummaryAdvancesWithoutTapAndReturnsToPickingWhenDateChanges() {
        val g = guide()
        g.see(home(date = other))
        assertEquals("e05-pick-date", edge(g.see(date)))
        assertEquals("e05b-date-done", edge(g.see(date + t("2026년 12월 24일 (목)"))))
        assertEquals("e05-pick-date", edge(g.see(date + t("2026년 12월 25일 (금)"))))
    }

    @Test
    fun ambiguousCalendarSummaryAndDateButtonDoNotCountAsSelection() {
        val g = guide()
        g.see(home(date = other))
        val fullDateButton = date - b("12월 24일 (목)") + b("2026년 12월 24일 (목)")
        assertEquals("e05-pick-date", edge(g.see(fullDateButton)))
        assertNull(g.see(date + listOf(t("2026년 12월 24일 (목)"), t("2026년 12월 25일 (금)"))))
        assertEquals("e05b-date-done", edge(g.see(date + t("2026년 12월 24일 (목)"))))
    }

    @Test
    fun pickedDateIsCheckedAgainAfterMovingMonth() {
        // 목표 날짜를 고른 뒤 다른 달로 넘기면 고른 상태를 믿지 않는다(석주님 #64 리뷰 3).
        val g = guide()
        g.see(home(date = other))
        g.see(date)
        g.onTap(b("12월 24일 (목)"))
        assertEquals("e05b-date-done", edge(g.see(date)))
        val january = calendar("2027년 1월", "1월 4일 (월)", "1월 24일 (일)")
        assertEquals(ConnectomeStep.Reason.DATE_NOT_FOUND, (g.see(january) as GuideTurn.AskServer).reason)
        assertEquals("e05-pick-date", edge(g.see(date)))
        g.onTap(b("12월 24일 (목)"))
        assertEquals("e05b-date-done", edge(g.see(date)))
    }

    @Test
    fun dateTappedOnAnotherScreenIsNotPicked() {
        // 달력에서 등록되지 않은 화면으로 갔다. 그 화면의 날짜 글자를 눌러도 달력에서 고른 것이 아니다(석주님 #64 리뷰 4).
        val g = guide()
        g.see(home(date = other))
        assertEquals("e05-pick-date", edge(g.see(date)))
        val day = b("12월 24일 (목)")
        assertTrue(g.see(unknown + day) is GuideTurn.AskServer)
        g.onTap(day)
        assertEquals("e05-pick-date", edge(g.see(date)))
        // 로그인 화면에서 누른 것도 같다.
        val login = listOf(t("로그인"), UiText("TEXT", "회원번호", editable = true), day)
        assertTrue(g.see(login) is GuideTurn.Wait)
        g.onTap(day)
        assertEquals("e05-pick-date", edge(g.see(date)))
    }

    @Test
    fun pickedDateIsPickedAgainAfterLeavingTheCalendar() {
        // 고른 뒤 다른 화면에 다녀오면 선택이 남아 있는지 알 수 없다. 다시 고르게 한다(석주님 #64 리뷰 5).
        val login = listOf(t("로그인"), UiText("TEXT", "회원번호", editable = true))
        for (away in listOf(unknown, login)) {
            val g = guide()
            g.see(home(date = other))
            g.see(date)
            g.onTap(b("12월 24일 (목)"))
            assertEquals("e05b-date-done", edge(g.see(date)))
            g.see(away)
            assertEquals("e05-pick-date", edge(g.see(date)))
            g.onTap(b("12월 24일 (목)"))
            assertEquals("e05b-date-done", edge(g.see(date)))
        }
    }

    @Test
    fun loadingKeepsThePickedDate() {
        val g = guide()
        g.see(home(date = other))
        g.see(date)
        g.onTap(b("12월 24일 (목)"))
        assertEquals("e05b-date-done", edge(g.see(date)))
        assertTrue(g.see(loading) is GuideTurn.Wait)
        assertEquals("e05b-date-done", edge(g.see(date)))
    }

    @Test
    fun spokenDepartureIsChangedFirstWhenHomeDiffers() {
        val g = guide(slots = slots + ("departure" to "서울"))
        val first = g.see(home("부산", other, departure = "용산")) as GuideTurn.Show
        assertEquals("e02-departure", first.step.edge.id)
        assertTrue(first.step.highlight)
        assertEquals("e03-pick-departure", edge(g.see(station("출발역", "서울", "용산"))))
        // 다른 역을 골랐으면 출발역부터 다시 안내한다.
        assertEquals("e02-departure", edge(g.see(home("부산", other, departure = "수원"))))
        assertEquals("e03-pick-departure", edge(g.see(station("출발역", "서울", "용산"))))
        assertEquals("e03b-arrival", edge(g.see(home("부산", other))))
    }

    @Test
    fun stationNameWithSuffixIsTheSameStation() {
        // 사용자가 「서울역」이라고 답하면 목표도 「서울역」으로 온다(AI-02 시나리오 S22). 화면에는 「서울」로 나온다.
        val spoken = mapOf("departure" to "서울역", "arrival" to "대전역 ", "date" to "2026-12-24")
        assertEquals("e08-search", edge(guide(slots = spoken).see(home())))
        val g = guide(slots = spoken)
        assertEquals("e02-departure", edge(g.see(home("부산", departure = "용산"))))
        assertEquals("e03-pick-departure", edge(g.see(station("출발역", "서울", "용산"))))
        assertEquals("e03b-arrival", edge(g.see(home("부산"))))
        val pick = g.see(station("도착역", "대전", "서대전")) as GuideTurn.Show
        assertEquals("e03c-pick-arrival", pick.step.edge.id)
        assertEquals("'대전'을 누르세요", pick.step.say)
        // 짚을 글자도 화면에 있는 이름이어야 버튼을 찾는다.
        assertEquals("대전", pick.step.edge.selector?.string("text"))
        assertEquals("e08-search", edge(g.see(home())))
        // 반대로 화면에만 「역」이 붙어도 같은 역이다.
        assertEquals("e08-search", edge(guide(slots = slots + ("departure" to "서울")).see(home("대전역", departure = "서울역"))))
        val back = guide()
        back.see(home("부산"))
        assertEquals("'대전역'을 누르세요", (back.see(station("도착역", "대전역", "서대전역")) as GuideTurn.Show).step.say)
        // 다른 역은 여전히 다르다. 목록에 없으면 짚지 않고 넘기게 한다.
        val away = guide(slots = spoken)
        assertEquals("e03b-arrival", edge(away.see(home("서대전"))))
        assertEquals("e03d-scroll-station", edge(away.see(station("도착역", "서대전", "동대구"))))
    }

    @Test
    fun exactStationNameComesFirstAndTheGoalStaysAsGiven() {
        val spoken = slots + ("arrival" to "대전역")
        // 두 이름이 다 보이면 목표와 똑같은 글자를 고른다.
        fun say(vararg names: String): String {
            val g = guide(slots = spoken)
            g.see(home("부산"))
            return (g.see(station("도착역", *names)) as GuideTurn.Show).step.say
        }
        assertEquals("'대전역'을 누르세요", say("대전", "대전역"))
        assertEquals("'대전'을 누르세요", say("대전", "서대전"))
        // 비교할 때만 맞춰 본다. 서버가 준 목표는 바꾸지 않는다.
        val g = guide(slots = spoken)
        listOf(home("부산"), station("도착역", "대전"), home(), trains, sheet, seats).forEach { g.see(it) }
        g.onPicked()
        assertTrue("대전역 가는 열차" in (g.see(seats) as GuideTurn.Confirm).step.say)
    }

    @Test
    fun unreadSpokenDepartureIsReadAgainThenAsked() {
        val g = guide(slots = slots + ("departure" to "서울"))
        assertEquals(GuideTurn.ReadAgain, g.see(home(departure = "선택")))
        assertEquals(ConnectomeStep.Reason.ASK_HOME, (g.see(home(departure = "선택")) as GuideTurn.AskServer).reason)
        assertEquals("e08-search", edge(g.see(home())))
        // 말하지 않은 출발역은 화면 값을 그대로 둔다.
        assertEquals("e08-search", edge(guide().see(home(departure = "용산"))))
        assertEquals("e08-search", edge(guide(slots = slots + ("departure" to " ")).see(home(departure = "용산"))))
    }

    @Test
    fun bothDepartureRoutesReachTheSeatWithTheSameGoal() {
        // 12/24 통합 시험의 두 경로: 서울 출발 유지, 다른 역에서 서울로 변경.
        for (from in listOf("서울", "용산")) {
            val g = guide(slots = slots + ("departure" to "서울"))
            val got = mutableListOf<String>()
            fun step(elements: List<UiText>) {
                got += edge(g.see(elements))
                assertNull(g.see(elements)) // 다음 단계는 한 번만 나온다.
                // 사이에 로딩과 모르는 화면이 끼어도 같은 목표로 이어 간다.
                assertTrue(g.see(loading) is GuideTurn.Wait)
                assertTrue(g.see(unknown) is GuideTurn.AskServer)
            }
            if (from != "서울") {
                step(home("부산", other, from))
                step(station("출발역", "서울", "용산"))
            }
            step(home("부산", other))
            step(station("도착역", "대전", "서대전"))
            step(home(date = other))
            step(date)
            assertEquals("e05-pick-date", edge(g.see(date)))
            g.onTap(b("12월 24일 (목)"))
            step(date)
            step(home())
            step(trains)
            step(sheet)
            step(seats)
            val change = if (from == "서울") emptyList() else listOf("e02-departure", "e03-pick-departure")
            assertEquals(
                change + listOf(
                    "e03b-arrival", "e03c-pick-arrival", "e04-date", "e05-pick-date", "e05b-date-done",
                    "e08-search", "e09-pick-train", "e09b-seat-select", "e10a-pick-seat",
                ),
                got,
            )
            assertEquals(4, g.progress?.reached)
        }
    }

    @Test
    fun unexpectedScreenDropsOldCommandAndAsksOncePerScreen() {
        val g = guide()
        g.see(home("부산"))
        assertEquals(GuideTurn.AskServer("x", ConnectomeStep.Reason.UNREGISTERED), g.onScreen("x", unknown))
        assertNull(g.onScreen("x", unknown))
        assertEquals(GuideTurn.AskServer("y", ConnectomeStep.Reason.UNREGISTERED), g.onScreen("y", unknown))
        // 등록된 다른 화면이면 같은 목표로 바로 이어 간다.
        assertEquals("e09-pick-train", edge(g.see(trains)))
        assertEquals("e03b-arrival", edge(g.see(home("부산"))))
    }

    @Test
    fun loadingDoesNotLosePickedSeat() {
        val g = guide()
        g.see(seats)
        g.onPicked()
        assertTrue(g.see(seats) is GuideTurn.Confirm)
        assertTrue(g.see(loading) is GuideTurn.Wait)
        assertTrue(g.see(seats) is GuideTurn.Confirm)
        g.onPicked(false)
        assertEquals("e10a-pick-seat", edge(g.see(seats)))
    }

    @Test
    fun stationFieldWithSelectSuffixIsRead() {
        // 「출발역 서울 선택됨」 · 「인원, 어른 1명, 버튼」은 12/4 실측 글자다. 출발역도 「서울」로만 읽어 드린다.
        fun form(arrival: String) = home().map {
            when {
                it.text.startsWith("도착역 ") -> b(arrival)
                it.text.startsWith("인원,") -> b("인원, 어른 1명, 버튼")
                it.text == "출발역 서울" -> b("출발역 서울 선택됨")
                else -> it
            }
        }
        val step = guide().see(form("도착역 대전 선택됨")) as GuideTurn.Show
        assertEquals("e08-search", step.step.edge.id)
        assertTrue("출발역 서울 · 인원 어른 1명 · " in step.step.say)
        assertEquals("e03b-arrival", edge(guide().see(form("도착역 부산 선택"))))
        // 빈 칸을 「선택」이라는 역으로 읽지 않는다.
        assertEquals(GuideTurn.ReadAgain, guide().see(form("도착역 선택")))
    }

    @Test
    fun goingBackFromSeatFindsTheSheetAgain() {
        val g = guide()
        listOf(trains, sheet, seats).forEach { g.see(it) }
        assertEquals("e09b-seat-select", edge(g.see(sheet)))
        assertEquals("e09-pick-train", edge(g.see(trains)))
    }

    @Test
    fun loginAndSensitiveScreensWait() {
        val g = guide()
        val login = listOf(t("로그인"), UiText("TEXT", "회원번호", editable = true))
        assertFalse((g.see(login) as GuideTurn.Wait).step.sendScreen)
        assertEquals(GuideTurn.WaitLogin, g.onScreen("l", home(), LoginFacts(true, LoginState.LOGGED_OUT)))
        assertEquals("e08-search", edge(g.see(home())))
        // 쓸 커넥톰이 없어도 민감 화면은 서버에 묻지 않는다.
        assertTrue(guide(map = null).see(login) is GuideTurn.Wait)
        assertNull((guide(map = null).see(home()) as GuideTurn.AskServer).reason)
    }

    @Test
    fun homeValuesAreKeptUntilTheyBecomeInvalid() {
        val g = guide()
        assertTrue(g.homeValues.isEmpty()) // 목표만 있고 화면에서 본 것은 없다.
        g.see(home())
        val seen = mapOf(
            HomeField.DEPARTURE to "서울", HomeField.ARRIVAL to "대전", HomeField.DATE to "2026년 12월 24일 (목) 15:20",
            HomeField.PASSENGERS to "어른 1명", HomeField.SEAT to "일반석",
        )
        // 뒤 화면 · 로딩 · 모르는 화면 · 로그인 칸을 거쳐도 그대로다.
        listOf(trains, loading, unknown, listOf(t("로그인"), UiText("INPUT", "비밀번호", editable = true)), sheet, seats).forEach {
            g.see(it)
            assertEquals(seen, g.homeValues)
        }
        // 목록에서 날짜를 넘기면 날짜만 버린다.
        g.see(trains)
        g.onTap(b("다음날"))
        assertEquals(seen - HomeField.DATE, g.homeValues)
        // 홈을 다시 보면 새로 읽고, 못 읽은 칸은 옛 값을 쓰지 않는다.
        g.see(home(departure = "수원").filterNot { it.text.startsWith("인원") })
        assertEquals(seen - HomeField.PASSENGERS + (HomeField.DEPARTURE to "수원"), g.homeValues)
        g.stop()
        assertTrue(g.homeValues.isEmpty())
    }

    private var requests = 0
    private fun scrolling() = ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }, newRequestId = { "n${++requests}" }) { KorailV6.map }
        .also { it.start("book_ticket", slots) }

    @Test
    fun changedListAsksOnceWithNewNumbers() {
        val g = scrolling()
        g.onScreen("a", unknown)
        assertTrue(g.onScrollOrder("a", "r1"))
        assertFalse(g.onScrollOrder("a", "r1")) // 같은 응답이 또 와도 두 번 넘기지 않는다.
        assertEquals(ScrollRequest("b", "n1", "NONE"), g.onScrolled("a", ScrollResult.ListChanged("b")))
        assertNull(g.onScrolled("a", ScrollResult.ListChanged("c")))
        assertNull(g.onScrolled("a", ScrollResult.NoMove))
        // 바뀐 화면을 읽어도 같은 화면을 또 묻지 않는다. 그다음 화면은 묻는다.
        repeat(2) { assertNull(g.onScreen("b", unknown)) }
        assertEquals("c", (g.onScreen("c", unknown) as GuideTurn.AskServer).snapshotId)
        assertEquals(1, requests)
    }

    @Test
    fun changedListReadFirstIsNotAskedTwice() {
        val g = scrolling()
        g.onScreen("a", unknown)
        g.onScrollOrder("a", "r1")
        assertEquals("b", (g.onScreen("b", unknown) as GuideTurn.AskServer).snapshotId)
        assertNull(g.onScrolled("a", ScrollResult.ListChanged("b")))
    }

    @Test
    fun sameListReportsNoMoveOnceAndStopsScrolling() {
        val g = scrolling()
        g.onScreen("a", unknown)
        g.onScrollOrder("a", "r1")
        assertEquals(ScrollRequest("a", "n1", "NO_MOVE"), g.onScrolled("a", ScrollResult.NoMove))
        assertNull(g.onScrolled("a", ScrollResult.NoMove))
        // 목록 끝을 알린 화면에 스크롤 지시가 또 와도 따르지 않는다.
        assertFalse(g.onScrollOrder("a", "n1"))
        assertNull(g.onScrolled("a", ScrollResult.NoMove))
        assertEquals(1, requests)
    }

    @Test
    fun fiveOrdersAreAllFollowedBecauseTheServerCounts() {
        val g = scrolling()
        g.onScreen("s0", unknown)
        repeat(6) { i ->
            assertTrue(g.onScrollOrder("s$i", "r$i"))
            assertEquals("s${i + 1}", g.onScrolled("s$i", ScrollResult.ListChanged("s${i + 1}"))?.snapshotId)
        }
        assertEquals(6, requests)
    }

    @Test
    fun nothingIsSentForOwnScrollScreenChangeStopOrUnknownResult() {
        val results = listOf(ScrollResult.NoMove, ScrollResult.ListChanged("z"))
        fun check(name: String, act: (ContinuousGuide) -> Unit) = results.forEach { result ->
            val g = scrolling()
            g.onScreen("a", trains)
            act(g)
            assertNull(name, g.onScrolled("a", result))
        }
        check("앱 자체 스크롤") { }
        check("다른 화면") { it.onScrollOrder("a", "r1"); it.onScreen("b", home()) }
        check("모르는 화면을 거쳐 다른 화면") { it.onScrollOrder("a", "r1"); it.onScreen("b", unknown); it.onScreen("c", home()) }
        check("민감 화면") { it.onScrollOrder("a", "r1"); it.onScreen("b", listOf(t("로그인"), UiText("INPUT", "비밀번호", editable = true))) }
        check("사용자 중단") { it.onScrollOrder("a", "r1"); it.cancelScroll() }
        check("안내 끝") { it.onScrollOrder("a", "r1"); it.stop() }
        check("판정 불가") { it.onScrollOrder("a", "r1"); assertNull(it.onScrolled("a", ScrollResult.Unusable)) }
        check("지난 지시의 결과") { it.onScrollOrder("old", "r1") }
        check("번호가 그대로인 변경") { it.onScrollOrder("a", "r1"); assertNull(it.onScrolled("a", ScrollResult.ListChanged("a"))) }
        assertEquals(0, requests)
    }

    @Test
    fun newRequestIsRefusedAndStopSilencesEverything() {
        val g = guide()
        g.see(home("부산"))
        assertFalse(g.start("book_ticket", mapOf("arrival" to "부산")))
        assertNull(g.see(home("부산")))
        g.stop()
        g.onTap(b("도착역 부산"))
        g.onPicked()
        assertNull(g.see(home("부산")))
        assertNull(g.progress)
        // 다시 시작하면 앞 안내의 상태가 남지 않는다.
        assertTrue(g.start("book_ticket", slots))
        assertTrue((g.see(home("부산")) as GuideTurn.Show).firstStep)
        assertEquals(GuideTurn.Hold("K7_PAID", ConnectomeStep.Reason.NO_NEXT), g.see(paid))
    }
}
