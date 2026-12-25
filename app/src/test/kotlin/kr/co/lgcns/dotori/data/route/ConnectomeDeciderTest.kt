package kr.co.lgcns.dotori.data.route

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.5.1.2 길 고르기. 「v6」는 실제 커넥톰 파일을 그대로 쓴다. 화면 글자는 손으로 만든 모의 글자다.
 * 「모의」는 커넥톰을 한 군데 바꾼 사본이다. 어느 쪽도 기기 결과가 아니다.
 */
class ConnectomeDeciderTest {

    private val v6 = KorailV6.map
    private val slots = mapOf("arrival" to "대전", "date" to "12월 24일", "date_say" to "24일", "date_ym" to "2026-12")
    private val book = GuideSession("book_ticket", slots)

    @Test fun fillReplacesOnlyCompletePlaceholders() {
        assertEquals("대전 24일 대전", ConnectomeDecider.fill("{arrival} {date_say} {arrival}", slots))
        assertEquals("{arrival / date_say}", ConnectomeDecider.fill("{arrival / date_say}", slots))
        assertEquals(null, ConnectomeDecider.fill("{arrival} {missing}", slots))
    }

    private fun b(text: String) = UiText("BUTTON", text)
    private fun t(text: String) = UiText("TEXT", text)

    private fun home(arrival: String? = "대전", date: String? = "12월 24일", seat: String? = "일반석") = listOfNotNull(
        t("어디로 떠나볼까요?"), b("열차 조회"), b("장바구니"),
        b("출발역 서울"), b("출발역 도착역 바꾸기"),
        b("도착역" + (arrival?.let { " $it" } ?: "")),
        b("가는날" + (date?.let { " $it" } ?: "")),
        b("인원, 어른 1명"),
        b("좌석" + (seat?.let { " $it" } ?: "")),
    )

    private fun station(vararg names: String) = listOf(t("출발역 선택"), t("도착역 선택"), b("닫기")) + names.map { b(it) }

    private fun guide(step: ConnectomeStep): ConnectomeStep.Guide {
        assertTrue("$step", step is ConnectomeStep.Guide)
        return step as ConnectomeStep.Guide
    }

    private fun reason(step: ConnectomeStep) = (step as ConnectomeStep.Unresolved).reason

    // 홈 칸 연결

    @Test
    fun v6HomeArrivalMismatchComesFirst() {
        val step = guide(ConnectomeDecider.decide(v6, book, home(arrival = "부산", date = "12월 30일")))
        assertEquals("K1_MAIN", step.screen)
        assertEquals("도착역", step.edge.selector?.string("text_has"))
        assertTrue(step.highlight)
        assertFalse(step.bubble) // important:false
        assertFalse(step.confirm)
    }

    @Test
    fun v6HomeSkipsMatchedArrivalAndGoesToDate() {
        val step = guide(ConnectomeDecider.decide(v6, book, home(date = "12월 30일")))
        assertEquals("가는날", step.edge.selector?.string("text_has"))
    }

    @Test
    fun v6HomeAllMatchedReadsOutAndSearches() {
        val step = guide(ConnectomeDecider.decide(v6, book, home()))
        assertEquals("K5_TRAIN_LIST", step.edge.to)
        assertEquals("출발역 서울 · 인원 어른 1명 · 좌석 일반석. 바꾸시려면 그 칸을 누르고, 맞으면 '열차 조회'를 누르세요", step.say)
        assertTrue(step.highlight)
        assertTrue(step.bubble)
    }

    @Test
    fun v6HomeReadOutSkipsUnreadableAndIsOnce() {
        val skip = guide(ConnectomeDecider.decide(v6, book, home(seat = null)))
        assertEquals("출발역 서울 · 인원 어른 1명. 바꾸시려면 그 칸을 누르고, 맞으면 '열차 조회'를 누르세요", skip.say)
        val again = guide(ConnectomeDecider.decide(v6, book.copy(homeReadOutDone = true), home()))
        assertEquals("바꾸시려면 그 칸을 누르고, 맞으면 '열차 조회'를 누르세요", again.say)
    }

    @Test
    fun v6HomeUnreadableRereadsThenAsksAndNeverSearches() {
        listOf(home(arrival = null), home(date = null)).forEach { screen ->
            assertEquals(ConnectomeStep.Reason.REREAD_HOME, reason(ConnectomeDecider.decide(v6, book, screen)))
            assertEquals(ConnectomeStep.Reason.ASK_HOME, reason(ConnectomeDecider.decide(v6, book.copy(homeReread = true), screen)))
        }
    }

    @Test
    fun v6HomeWithoutGoalDoesNotGuess() {
        assertEquals(ConnectomeStep.Reason.NEED_SLOT, reason(ConnectomeDecider.decide(v6, GuideSession("book_ticket"), home())))
    }

    @Test
    fun mockHomeFindsFieldsByTextNotEdgeId() {
        val renamed = requireNotNull(ConnectomeLoader.parse(KorailV6.copy { m -> m.copy(edges = m.edges.map { it.copy(id = "x-" + it.id.reversed()) }) }))
        val step = guide(ConnectomeDecider.decide(renamed, book, home(arrival = "부산")))
        assertEquals("도착역", step.edge.selector?.string("text_has"))
    }

    @Test
    fun mockHomeWithInactiveFieldEdgeNeverSkipsToSearch() {
        fun without(label: String) = requireNotNull(ConnectomeLoader.parse(KorailV6.copy { m ->
            m.copy(edges = m.edges.map { if (it.selector?.string("text_has") == label) it.copy(status = "DRAFT") else it })
        }))
        // 도착역 칸 길이 꺼져 있으면 도착역이 달라도 열차 조회로 건너뛰지 않는다.
        assertEquals(ConnectomeStep.Reason.NO_EDGE, reason(ConnectomeDecider.decide(without("도착역"), book, home(arrival = "부산"))))
        // 출발역 칸 길이 꺼져 있어도 홈으로 보고 도착역을 먼저 비교한다.
        assertEquals("도착역", guide(ConnectomeDecider.decide(without("출발역"), book, home(arrival = "부산"))).edge.selector?.string("text_has"))
    }

    // 역 고르기 화면 (출발역 · 도착역 같이 씀)

    @Test
    fun v6StationDependsOnHomeItem() {
        val dep = guide(ConnectomeDecider.decideOn(v6, book.copy(homeItem = HomeField.DEPARTURE), "K2_STATION", station("서울", "대전")))
        assertEquals("PICK_BY_USER", dep.edge.action)
        assertFalse(dep.highlight)
        assertTrue(dep.bubble)

        val seen = guide(ConnectomeDecider.decideOn(v6, book.copy(homeItem = HomeField.ARRIVAL), "K2_STATION", station("서울", "대전")))
        assertEquals("TAP", seen.edge.action)
        assertEquals("'대전'을 누르세요", seen.say)

        val hidden = guide(ConnectomeDecider.decideOn(v6, book.copy(homeItem = HomeField.ARRIVAL), "K2_STATION", station("서울", "수원")))
        assertEquals("SCROLL", hidden.edge.action)

        assertEquals(ConnectomeStep.Reason.NEED_HOME_ITEM, reason(ConnectomeDecider.decideOn(v6, book, "K2_STATION", station("대전"))))
    }

    @Test
    fun v6StationIsNotTakenForNoticeByCloseAlone() {
        // 「닫기」는 공지 · 역 고르기 · 좌석 선택 화면이 같이 쓰는 공통 글자다. 그것만으로 공지 화면을 확정하지 않는다.
        assertTrue("BUTTON:닫기" in ScreenMatcher.sharedTokens(v6))
        val onPath = ConnectomeDecider.decide(v6, book.copy(seen = listOf("K1_MAIN"), homeItem = HomeField.ARRIVAL), station("대전"))
        assertEquals("K2_STATION", guide(onPath).screen)
        // 지난 화면을 몰라도 역 화면이다. 출발역인지 도착역인지는 짐작하지 않는다.
        assertEquals(ScreenMatch.Found("K2_STATION"), ScreenMatcher.identify(v6, station("대전")))
        assertEquals(ConnectomeStep.Reason.NEED_HOME_ITEM, reason(ConnectomeDecider.decide(v6, book, station("대전"))))
    }

    @Test
    fun v6Sarr3ArrivalStationHighlightsDaejeonNotClose() {
        // 석주님 #41 리뷰 ①: 코레일톡 7.1.5 실측 표본 sArr3의 글자 4개. 도착역 제목만 있고 출발역 제목은 없다.
        val sArr3 = listOf(t("도착역 선택"), b("닫기"), b("대전"), b("서대전"))
        val session = book.copy(seen = listOf("K1_MAIN"), homeItem = HomeField.ARRIVAL)
        val step = guide(ConnectomeDecider.decide(v6, session, sArr3))
        assertEquals("K2_STATION", step.screen)
        assertEquals("e03c-pick-arrival", step.edge.id)
        assertEquals("TAP", step.edge.action)
        assertEquals("'대전'을 누르세요", step.say)
        assertTrue(step.highlight)
    }

    @Test
    fun mockSarrWithoutDaejeonScrollsListNotClose() {
        // sArr처럼 대전 버튼이 없는 역 목록(모의 글자). 「닫기」를 짚지 않고 목록을 넘기게 한다.
        val sArr = listOf(t("도착역 선택"), b("닫기"), b("서울"), b("수원"), b("천안아산"))
        val session = book.copy(seen = listOf("K1_MAIN"), homeItem = HomeField.ARRIVAL)
        val step = guide(ConnectomeDecider.decide(v6, session, sArr))
        assertEquals("K2_STATION", step.screen)
        assertEquals("SCROLL", step.edge.action)
        assertFalse(step.edge.id == "e00-close-notice")
    }

    @Test
    fun v6RealNoticeWithOnlyCloseIsStillNotice() {
        // 공지 화면만 떠 있고 다른 화면 단서가 없으면 지금처럼 공지로 보고 「닫기」를 짚는다.
        val notice = listOf(t("새해 이벤트 안내"), t("기간 내 예매 시 혜택"), b("닫기"))
        val step = guide(ConnectomeDecider.decide(v6, book, notice))
        assertEquals("K0N_NOTICE", step.screen)
        assertEquals("e00-close-notice", step.edge.id)
    }

    // 공통 규칙

    @Test
    fun v6DatePicksByVisibilityThenDone() {
        val date = listOf(t("가는날 선택"), b("선택 완료"), t("시간대 선택"), b("이전달"), b("다음달"))
        assertEquals("24일을 누르세요", guide(ConnectomeDecider.decideOn(v6, book, "K3_DATE", date + b("24일 (목)"))).say)
        assertEquals("{date_ym}", guide(ConnectomeDecider.decideOn(v6, book, "K3_DATE", date)).edge.repeatUntil)
        assertEquals("K1_MAIN", guide(ConnectomeDecider.decideOn(v6, book.copy(pickDone = true), "K3_DATE", date)).edge.to)
    }

    @Test
    fun v6TrainSheetGoesToExpectedNextScreen() {
        val step = guide(ConnectomeDecider.decideOn(v6, book, "K5S_TRAIN_SHEET", emptyList()))
        assertEquals("K6_RESERVE", step.edge.to)
        assertFalse(step.confirm)
    }

    @Test
    fun v6ReserveAndPaymentAreConfirmSteps() {
        val pickSeat = guide(ConnectomeDecider.decideOn(v6, book, "K6_RESERVE", emptyList()))
        assertEquals("PICK_BY_USER", pickSeat.edge.action)

        val reserve = guide(ConnectomeDecider.decideOn(v6, book.copy(pickDone = true), "K6_RESERVE", emptyList()))
        assertTrue(reserve.confirm)
        assertTrue(reserve.bubble)
        assertEquals("24일 대전 가는 열차 예매 버튼이에요. 맞으면 직접 눌러 주세요", reserve.say)

        assertTrue(guide(ConnectomeDecider.decideOn(v6, book, "K6R_RESERVED", emptyList())).confirm)
        // 확인 말에 넣을 값이 없으면 짚지 않는다.
        val noDate = GuideSession("book_ticket", mapOf("arrival" to "대전"), pickDone = true)
        assertEquals(ConnectomeStep.Reason.NEED_SLOT, reason(ConnectomeDecider.decideOn(v6, noDate, "K6_RESERVE", emptyList())))
    }

    @Test
    fun mockBlankSayOnReserveIsNotHighlighted() {
        // 석주님 #41 리뷰 ②: 예매 단계 문구가 공백뿐이면 무엇을 누르는지 알릴 수 없으므로 짚지 않는다.
        val blank = requireNotNull(ConnectomeLoader.parse(KorailV6.copy { m ->
            m.copy(edges = m.edges.map { if (it.id == "e10-reserve") it.copy(say = "   ") else it })
        }))
        val step = ConnectomeDecider.decideOn(blank, book.copy(pickDone = true), "K6_RESERVE", emptyList())
        assertEquals(ConnectomeStep.Reason.NO_SAY, reason(step))
        // 문구가 아예 없는 사본은 읽을 때 손상으로 걸리지만, 판정기에 바로 들어와도 짚지 않는다.
        val missing = requireNotNull(ConnectomeLoader.parse(KorailV6.copy { m ->
            m.copy(edges = m.edges.map { if (it.id == "e10-reserve") it.copy(say = null) else it })
        }))
        assertEquals(ConnectomeStep.Reason.NO_SAY, reason(ConnectomeDecider.decideOn(missing, book.copy(pickDone = true), "K6_RESERVE", emptyList())))
        // 확인 단계가 아닌 길은 그대로 안내한다.
        assertEquals("PICK_BY_USER", guide(ConnectomeDecider.decideOn(blank, book, "K6_RESERVE", emptyList())).edge.action)
    }

    @Test
    fun mockImportantFalseConfirmStepKeepsBubble() {
        val map = requireNotNull(ConnectomeLoader.parse(KorailV6.copy { m ->
            m.copy(edges = m.edges.map { if (it.confirm) it.copy(important = false) else it })
        }))
        assertTrue(guide(ConnectomeDecider.decideOn(map, book, "K6R_RESERVED", emptyList())).bubble)
    }

    @Test
    fun v6WaitStepsClearHighlightAndPaymentIsNotSent() {
        val loading = ConnectomeDecider.decideOn(v6, book, "K0_LOADING", emptyList()) as ConnectomeStep.Wait
        assertEquals(ConnectomeStep.WaitReason.MAP, loading.reason)
        assertTrue(loading.sendScreen)
        val pay = ConnectomeDecider.decideOn(v6, book, "K6P_PAYMENT", emptyList()) as ConnectomeStep.Wait
        assertFalse(pay.sendScreen)
        assertEquals("여기부터는 직접 해 주세요. 다 하시면 이어서 도와드릴게요", pay.say)
    }

    @Test
    fun v6CommonEdgesWorkForAnyFeature() {
        val step = guide(ConnectomeDecider.decideOn(v6, GuideSession("cancel_ticket"), "K0N_NOTICE", listOf(b("닫기"))))
        assertEquals("K1_MAIN", step.edge.to)
        assertTrue(ConnectomeDecider.decideOn(v6, GuideSession("cancel_ticket"), "K0_LOADING", emptyList()) is ConnectomeStep.Wait)
    }

    @Test
    fun v6DoneAndNoNextAndUnregistered() {
        val paid = listOf(t("결제 완료"))
        assertTrue(ConnectomeDecider.decide(v6, book.copy(seen = listOf("K6_RESERVE", "K6P_PAYMENT")), paid) is ConnectomeStep.Done)
        assertEquals(ConnectomeStep.Reason.NO_NEXT, reason(ConnectomeDecider.decide(v6, book, paid)))
        val unknown = List(12) { b("메뉴 $it") }
        assertEquals(ConnectomeStep.Reason.UNREGISTERED, reason(ConnectomeDecider.decide(v6, book, unknown)))
        // 글자가 9개 이하이고 맞는 화면이 없으면 로딩 화면으로 본다.
        assertEquals(ScreenMatch.Found("K0_LOADING"), ScreenMatcher.identify(v6, List(3) { t("·") }))
    }

    // 민감 화면

    @Test
    fun sensitiveScreenWaitsWithoutSending() {
        val login = listOf(t("로그인"), UiText("TEXT", "회원번호", editable = true), UiText("TEXT", "", editable = true), b("로그인"))
        val step = ConnectomeDecider.decide(v6, book, login) as ConnectomeStep.Wait
        assertEquals(ConnectomeStep.WaitReason.SENSITIVE, step.reason)
        assertFalse(step.sendScreen)
        // 낱말만 있고 쓰는 칸이 없으면 민감 화면이 아니다.
        assertFalse(SensitiveScreen.isSensitive(listOf(t("로그인"), b("로그인"))))
    }
}
