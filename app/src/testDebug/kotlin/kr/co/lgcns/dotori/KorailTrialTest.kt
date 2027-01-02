package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.data.route.*
import kr.co.lgcns.dotori.guide.menu.GuideLine
import kr.co.lgcns.dotori.guide.menu.GuideMenuSession
import kr.co.lgcns.dotori.guide.menu.RecordingMenu
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.perception.resolver.LocalLabel
import kr.co.lgcns.dotori.perception.resolver.RailChoices
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.RailTrainCard
import kr.co.lgcns.dotori.perception.resolver.RailTrainStops
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import kr.co.lgcns.dotori.perception.parser.RailScreenTracker
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class KorailTrialTest {
    private val target = buildJsonObject {
        put("package", "com.korail.talk")
        put("task", "book_ticket")
        putJsonObject("slots") { put("arrival","대전"); put("date","2026-12-24") }
    }
    private fun route() = requireNotNull(KorailTrial.create(KorailV6.map, target) { LocalDate.of(2026, 12, 23) })
    private fun frame(ui: List<UiText>) = RailTargets(1, PixelBox(0,0,1080,2400), emptyList(),
        labels = ui.mapIndexed { i, item ->
            LocalLabel(item.text, PixelBox(2,i*42,220,i*42+38).takeIf { item.role == "BUTTON" })
        })
    @Test fun unchangedHomeRetainsArrivalAndDateUntilTheTargetIsLost() {
        for (arrival in listOf("부산", "대전")) {
            var draws = 0
            val overlay = object : HighlightDisplay {
                override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
                    draws++
                    return true
                }
                override fun hide() = Unit
            }
            val display = RailDisplay(overlay, GuideSpeech({ _, _, _ -> }, {})) { KorailV6.map }
            assertTrue(display.start(target))
            val screen = frame(home(arrival, other))
            display.render(screen)
            assertTrue(display.showsHomeIn(screen.window))
            assertFalse(display.showsHomeIn(screen.window + 1))
            display.render(screen)
            assertEquals(1, draws)
            display.render(null)
            assertFalse(display.showsHomeIn(screen.window))
        }
    }

    @Test fun throughSeatWithManualDateTap() {
        val r = route()
        fun see(ui: List<UiText>) = r.next(frame(ui))
        val first = requireNotNull(see(home("부산",other)))
        assertEquals("e03b-arrival", first.id)
        assertNotNull(first.target)
        assertTrue(first.keep.size >= 3)
        assertEquals("e03d-scroll-station", see(station("도착역","수원"))?.id)
        assertEquals("e03c-pick-arrival", see(station("도착역","대전","서대전"))?.id)
        assertEquals("e04-date",see(home(date=other))?.id)
        assertEquals("e05-pick-date",see(date)?.id)
        r.clicked(b("12월 24일 (목)"))
        assertEquals("e05b-date-done",see(date)?.id)
        assertEquals("e08-search",see(home())?.id)
        assertEquals("e09-pick-train",see(trains)?.id)
        assertEquals("e09b-seat-select",see(sheet)?.id)
        assertEquals("e10a-pick-seat",see(seats)?.id)
        assertNull(see(reserved))
        assertNull(see(payment))
    }
    @Test fun preserveOpenAppGoalForMapOnly() {
        val response = kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter.intent(
            """{"sessionId":"s","requestId":"r","utteranceId":"u","status":"OPEN_APP","app":{"package":"com.korail.talk"},"goal":$target}"""
        ).action as kr.co.lgcns.dotori.guide.response.GuideAction.OpenApp
        assertNotNull(KorailTrial.create(KorailV6.map, response.goal))
    }

    private fun rows(vararg names: String, up: Boolean = true, window: Int = 1): RailTargets {
        val base = frame(station("도착역", *names))
        val list = ScrollArea(PixelBox(0, 84, 240, 84 + 42 * names.size), up, true)
        return base.copy(window = window, station = true, labels = base.labels.mapIndexed { i, label ->
            if (i < 2) label else label.copy(list = list)
        })
    }

    @Test fun stationScrollUsesTheMapDirectionAtTop() {
        val r = route()
        r.next(frame(home("부산", other)))
        assertEquals(ScrollDirection.DOWN, r.next(rows("수원", "평택", up = false))?.direction)
        assertNull(r.next(frame(station("도착역", "대전")))?.direction)
    }

    @Test fun stationPassedThenRecovered() {
        val r = route()
        r.next(frame(home("부산", other)))
        val goal = rows("대전", "김천", "구미", "대구")
        assertNotNull(r.next(goal)?.target)
        r.highlightShown()
        val passed = rows("김천", "구미", "대구", "동대구")
        repeat(2) {
            val result = requireNotNull(r.next(passed))
            assertEquals(ScrollDirection.UP, result.direction)
            assertEquals("위에 있어요. 화면을 내려 주세요", result.say)
            assertNull(result.target)
        }
        assertNotNull(r.next(goal)?.target)
    }

    @Test fun stationAboveGoalAfterReverseScroll() {
        val r = route()
        r.next(frame(home("부산", other)))
        r.next(rows("수원", "평택", "대전"))
        assertEquals(ScrollDirection.DOWN, r.next(rows("서울", "수원", "평택"))?.direction)
    }

    @Test fun noGuessWithoutConsistentEvidence() {
        val r = route()
        r.next(frame(home("부산", other)))
        val middle = rows("김천", "구미", "대구")
        val unknown = requireNotNull(r.next(middle))
        assertEquals(ScrollDirection.UNKNOWN, unknown.direction)
        assertEquals("위아래로 천천히 밀어 주세요", unknown.say)
        for (next in listOf(middle.copy(window = 2), rows("구미", "김천", "대구"),
            rows("구미", "대구", "동대구"), frame(station("도착역", "수원")))) {
            r.next(rows("대전", "김천", "구미"))
            assertEquals(ScrollDirection.UNKNOWN, r.next(next)?.direction)
        }
    }

    @Test fun onlyUnexpectedNavigationAfterAnActualHighlightCountsAsDeparture() {
        val r = route()
        assertEquals("e03b-arrival", r.next(frame(home("부산", other)))?.id)
        r.highlightShown()
        r.next(frame(home("부산", other)))
        assertFalse(r.offTrack)
        r.next(frame(date))
        assertTrue(r.offTrack)
        assertNull(r.next(frame(date)))
        assertEquals("e03b-arrival", r.next(frame(home("부산", other)))?.id)
        r.highlightShown()
        r.next(frame(date))
        assertTrue(r.offTrack)
        r.continueFromHere()
        assertEquals("e05-pick-date", r.next(frame(date))?.id)

        val expected = route()
        expected.next(frame(home("부산", other)))
        expected.highlightShown()
        expected.next(frame(station("도착역", "대전")))
        assertFalse(expected.offTrack)

        val unshown = route()
        unshown.next(frame(home("부산", other)))
        unshown.next(frame(date))
        assertFalse(unshown.offTrack)
    }
    @Test fun leavingTheRouteClearsTheBorderAndNotifiesOnce() {
        val overlay = RecordingHighlight()
        val spoken = mutableListOf<String>()
        val display = RailDisplay(overlay, GuideSpeech({ text, started, _ -> spoken += text; started() }, {})) { KorailV6.map }
        val ui = RecordingMenu()
        val menu = GuideMenuSession(ui, ui, { true }) {}
        // 메뉴는 안드로이드 서비스를 받는 생성자로만 연결된다. 앱 코드를 바꾸지 않으려고 시험에서만 넣는다.
        RailDisplay::class.java.getDeclaredField("menu").apply { isAccessible = true }.set(display, { menu })
        assertTrue(display.start(target))

        display.render(frame(home("부산", other)))
        assertEquals("e03b-arrival", overlay.shown?.step)
        assertEquals(1, spoken.size)
        assertTrue(ui.notices.isEmpty())

        // 도착역을 짚었는데 날짜 화면이 열렸다.
        display.render(frame(date))
        assertNull("옛 테두리", overlay.shown)
        assertEquals(listOf(GuideLine.OFF_TRACK_FIRST), ui.notices)
        assertEquals(1, ui.spoken.size)

        // 같은 화면을 다시 읽어도 알림, 음성, 끝내기 카드가 늘지 않는다.
        repeat(3) { display.render(frame(date)) }
        assertNull(overlay.shown)
        assertEquals(1, ui.notices.size)
        assertEquals(1, ui.spoken.size)
        assertNull(ui.card)
        assertEquals(1, spoken.size)

        display.render(frame(home("부산", other)))
        assertEquals("돌아오면 다시 안내한다", "e03b-arrival", overlay.shown?.step)
    }

    @Test fun departureFirstAndNoQuickBooking() {
        val data = buildJsonObject { put("departure","부산"); put("arrival","대전"); put("date","2026-12-24") }
        val r = requireNotNull(KorailTrial.create(KorailV6.map, JsonObject(target + ("slots" to data))))
        assertEquals("e02-departure",r.next(frame(home()))?.id)
        assertNull(r.next(frame(sheet.filterNot { it.text == "좌석 선택" }))?.target)
    }
    @Test fun stationSuffixOnlyAsFallbackAndNeverChangeGoal() {
        val slots = buildJsonObject { put("arrival", "대전역"); put("date","2026-12-24") }
        val goal = JsonObject(target + ("slots" to slots))
        for (names in listOf(listOf("서대전","대전"), listOf("대전","대전역"))) {
            val r = requireNotNull(KorailTrial.create(KorailV6.map, goal))
            r.next(frame(home("부산", other)))
            val station = frame(station("도착역", *names.toTypedArray()))
            val step = requireNotNull(r.next(station))
            assertEquals("e03c-pick-arrival", step.id)
            assertEquals(station.labels.last().button, step.target)
            assertEquals("대전역", goal["slots"]!!.jsonObject["arrival"]!!.jsonPrimitive.content)
        }
    }

    @Test fun coverAndScrollDiscardDateTargetUntilVisibleAgain() {
        val r = route()
        r.next(frame(home(date=other)))
        val calendar = frame(date)
        val day = calendar.labels.first { it.text == "12월 24일 (목)" }.button!!
        assertEquals(day, r.next(calendar)?.target)
        assertNull(r.next(calendar.copy(covers = listOf(day))))
        assertNull(r.next(calendar.copy(scrolling = true)))
        assertEquals(day, r.next(calendar)?.target)
    }

    @Test fun homeSwapIsNeverTheArrivalTarget() {
        val r = route()
        val home = frame(home("부산",other))
        val step = requireNotNull(r.next(home))
        assertEquals(home.labels[5].button, step.target)
        assertTrue(home.labels[4].button!!.area() in step.keep)
        assertTrue(home.labels[6].button!!.area() in step.keep)
        assertNull(r.next(home.copy(covers = listOf(step.target!!))))
    }

    @Test fun blockedPaymentAndNoDepartureNeverCreateBookingHighlight() {
        val r = route()
        assertNull(r.next(frame(payment)))
        assertTrue(r.waiting)
        assertNull(r.next(frame(payment)))
        assertTrue(r.waiting)
    }

    @Test fun restoreTrainPromptWhenScrollingCollapsesItsHeader() {
        val r = route()
        val initial = requireNotNull(r.next(frame(trains)))
        assertNull(r.next(frame(compactTrains).copy(scrolling = true)))
        repeat(2) {
            val restored = requireNotNull(r.next(frame(compactTrains)))
            assertEquals(initial.id, restored.id)
            assertEquals(initial.say, restored.say)
            assertNull(restored.target)
        }
    }

    @Test fun identicalRefreshesKeepOutlinesAndDoNotPostponeRecognition() {
        val draws = mutableListOf<List<Box>>()
        val callbacks = mutableListOf<(List<PixelBox>?) -> Unit>()
        val overlay = object : HighlightDisplay {
            override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
                draws.add(command.choices)
                return true
            }
            override fun hide() { draws.add(emptyList()) }
        }
        val reader = TrainReader { _, _, _, _, result -> callbacks.add(result) }
        val display = RailDisplay(overlay, GuideSpeech({ _, _, _ -> }, {}), reader) { KorailV6.map }
        assertTrue(display.start(target))
        val row = PixelBox(10, 200, 1000, 300)
        display.render(frame(home()))
        val list = frame(trains).copy(choices = RailChoices(trains = listOf(RailTrainCard(row, false, RailTrainStops()))))
        repeat(4) { display.render(list.copy()) }
        callbacks.single()(listOf(row))
        assertEquals(listOf(row.area()), draws.last())
        val count = draws.size
        repeat(4) { display.render(list.copy()) }
        assertEquals(2, callbacks.size)
        callbacks.last()(listOf(row))
        assertEquals(count, draws.size)
        display.render(list)
        callbacks.last()(emptyList())
        assertTrue(draws.last().isEmpty())
        display.render(list)
        val stale = callbacks.last()
        display.discardChoices()
        display.render(list)
        stale(listOf(row))
        assertTrue(draws.last().isEmpty())
        callbacks.last()(listOf(row))
        assertEquals(listOf(row.area()), draws.last())
        display.render(list)
        callbacks.last()(null)
        assertFalse(display.presenter.isShowing)
        display.render(list)
        callbacks.last()(listOf(row))
        assertEquals(listOf(row.area()), draws.last())
        display.render(list)
        val oldWindow = callbacks.last()
        display.render(list.copy(window = 2))
        assertTrue(draws.last().isEmpty())
        oldWindow(listOf(row))
        assertTrue(draws.last().isEmpty())
    }

    @Test fun mapShowsOnlyTheCurrentTrainOrSeatChoices() {
        val r = route()
        val first = PixelBox(10, 120, 300, 190)
        val second = PixelBox(10, 195, 300, 265)
        val passengerSeat = PixelBox(15, 130, 65, 200)
        val nextCarSeat = PixelBox(90, 125, 140, 195)
        val known = RailTrainStops(setOf("서울"), setOf("대전"))
        val unread = RailTrainCard(second, false, RailTrainStops())
        val offered = RailChoices(trains = listOf(RailTrainCard(first, true, known), unread))
        val list = frame(trains).copy(choices = offered)
        r.next(frame(home()))
        assertEquals(listOf(first), r.next(list)?.choices)
        assertEquals(listOf(unread), r.next(list)?.unreadTrains)
        assertNull(r.next(list.copy(scrolling = true)))
        assertEquals(listOf(second), r.next(frame(compactTrains).copy(
            choices = RailChoices(trains = listOf(RailTrainCard(second, true, known))),
        ))?.choices)
        assertTrue(r.next(frame(sheet).copy(choices = offered))?.choices.orEmpty().isEmpty())
        val car = frame(seats).copy(choices = RailChoices(seats = listOf(passengerSeat)))
        assertEquals(listOf(passengerSeat), r.next(car)?.choices)
        assertEquals(listOf(nextCarSeat), r.next(car.copy(choices = RailChoices(seats = listOf(nextCarSeat))))?.choices)
        assertNull(r.next(frame(payment).copy(choices = offered)))
    }

    @Test fun offlineBannerRequiresAUsableLocalStep() {
        val display = RailDisplay(RecordingHighlight(), GuideSpeech({ _, _, _ -> }, {})) { KorailV6.map }
        assertTrue(display.start(target))
        val known = frame(home())
        display.render(known)
        assertEquals(listOf(known.labels.single { it.text == "열차 조회" }.button?.area()), display.offlineGuideAreas)

        display.render(frame(listOf(t("가상 화면"))))
        assertNull(display.offlineGuideAreas)

        display.render(frame(seats.map { if (it.text == "예매") b("예매") else it }))
        assertNull(display.offlineGuideAreas)
    }

    @Test fun trainSearchClickHidesHomeUntilTheListCanBeReadInTheSameWindow() {
        val overlay = RecordingHighlight()
        val spoken = mutableListOf<String>()
        val display = RailDisplay(overlay, GuideSpeech({ text, _, _ -> spoken.add(text) }, {})) { KorailV6.map }
        assertTrue(display.start(target))
        val home = frame(home())
        val search = requireNotNull(home.labels.single { it.text == "열차 조회" }.button)
        display.render(home)
        assertNotNull(overlay.shown)
        assertFalse(display.tap(requireNotNull(home.labels.single { it.text == "장바구니" }.button)))
        assertTrue(display.tap(search))
        assertNull(overlay.shown)
        assertTrue(display.awaitingTrainList)

        display.render(home)
        display.render(null)
        display.render(home)
        assertNull(overlay.shown)

        val box = PixelBox(10, 220, 320, 300)
        val train = RailTrainCard(box, true, RailTrainStops(setOf("서울"), setOf("대전")))
        display.render(frame(trains).copy(choices = RailChoices(trains = listOf(train))))
        assertFalse(display.awaitingTrainList)
        assertEquals("e09-pick-train", overlay.shown?.step)
        assertEquals(listOf(box.area()), overlay.shown?.choices)
        assertEquals("타실 열차를 골라 주세요", spoken.last())
    }

    @Test fun trainSearchKeepsWatchingThroughLoadingWithoutAClickEvent() {
        val overlay = RecordingHighlight()
        val display = RailDisplay(overlay, GuideSpeech({ _, _, _ -> }, {})) { KorailV6.map }
        assertTrue(display.start(target))
        display.render(frame(home()))
        assertTrue(display.watchingTrainSearch)

        display.render(null)
        assertNull(overlay.shown)
        assertTrue(display.watchingTrainSearch)
        display.render(frame(trains))
        assertEquals("e09-pick-train", overlay.shown?.step)
        assertFalse(display.watchingTrainSearch)
    }

    @Test fun seatClickHidesOldChoicesEvenBeforeSelectionIsReported() {
        val overlay = RecordingHighlight()
        val display = RailDisplay(overlay, GuideSpeech({ _, _, _ -> }, {})) { KorailV6.map }
        assertTrue(display.start(target))
        val seat = PixelBox(15, 420, 65, 460)
        val firstCar = frame(seats).copy(choices = RailChoices(seats = listOf(seat), seatCar = 1))
        display.render(firstCar)
        assertEquals(listOf(seat.area()), overlay.shown?.choices)

        val carControl = PixelBox(15, 350, 65, 390)
        assertFalse(display.tap(carControl))
        assertEquals(listOf(seat.area()), overlay.shown?.choices)
        assertTrue(display.tap(seat))
        assertNull(overlay.shown)
        display.render(firstCar.copy())
        assertNull(overlay.shown)
        display.render(firstCar.copy(choices = RailChoices()))
        display.render(firstCar.copy())
        assertNull(overlay.shown)

        // A different car can use exactly the same seat coordinates.
        val secondCar = firstCar.copy(choices = RailChoices(seats = listOf(seat), seatCar = 2))
        display.render(secondCar)
        assertEquals(listOf(seat.area()), overlay.shown?.choices)
        display.render(secondCar.copy(choices = RailChoices(seatSelected = true)))
        assertNull(overlay.shown)

        display.render(secondCar)
        assertEquals(listOf(seat.area()), overlay.shown?.choices)
        display.render(frame(seats.map { if (it.text == "예매") b("예매") else it })
            .copy(choices = secondCar.choices))
        assertNull(overlay.shown)
    }

    @Test fun leavingSeatsClearsOutlinesAndDiscardsDelayedTrainResult() {
        val overlay = RecordingHighlight()
        val delayed = mutableListOf<(List<PixelBox>?) -> Unit>()
        val reader = TrainReader { _, _, _, _, result -> delayed.add(result) }
        val display = RailDisplay(overlay, GuideSpeech({ _, _, _ -> }, {}), reader) { KorailV6.map }
        assertTrue(display.start(target))
        val row = PixelBox(10, 250, 340, 335)
        val seat = PixelBox(15, 420, 65, 460)
        val unread = RailTrainCard(row, available = false, stops = RailTrainStops())
        display.render(frame(home()))
        display.render(frame(trains).copy(choices = RailChoices(trains = listOf(unread))))
        val delayedTrainResult = delayed.single()
        val seatScreen = frame(seats).copy(choices = RailChoices(seats = listOf(seat)))
        var current = seatScreen
        val tracker = RailScreenTracker({ true }, { current }) {}
        tracker.onStable = { display.render(it) }
        fun readLater() = checkNotNull(tracker.changed(PrivacyGuard.RAIL, current.window))
        readLater()()
        assertEquals(listOf(seat.area()), overlay.shown?.choices)
        delayedTrainResult(listOf(row))
        assertEquals(listOf(seat.area()), overlay.shown?.choices)

        val staleSeatRead = readLater()
        current = frame(payment).copy(window = 2, choices = RailChoices(seats = listOf(seat)))
        readLater()()
        assertNull(overlay.shown)
        current = seatScreen
        staleSeatRead()
        delayedTrainResult(listOf(row))
        assertNull(overlay.shown)
    }

    private class RecordingHighlight : HighlightDisplay {
        var shown: HighlightCommand.Show? = null
        override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
            shown = command
            return true
        }
        override fun hide() { shown = null }
    }

    @Test fun trainChoicesUseTheHomeDepartureWhenItWasNotRequested() {
        val r = route()
        val matching = PixelBox(10, 120, 300, 190)
        val wrongDeparture = PixelBox(10, 195, 300, 265)
        val wrongArrival = PixelBox(10, 270, 300, 340)
        val missingArrival = PixelBox(10, 345, 300, 415)
        val list = frame(trains).copy(choices = RailChoices(trains = listOf(
            RailTrainCard(wrongDeparture, true, RailTrainStops(setOf("용산"), setOf("대전"))),
            RailTrainCard(wrongArrival, true, RailTrainStops(setOf("서울"), setOf("서대전"))),
            RailTrainCard(matching, true, RailTrainStops(setOf("서울"), setOf("대전"))),
            RailTrainCard(missingArrival, true, RailTrainStops(setOf("서울"))),
        )))
        val fromUnknown = requireNotNull(r.next(list))
        assertTrue(fromUnknown.choices.isEmpty())
        assertTrue(fromUnknown.unreadTrains.isEmpty())
        r.next(frame(home()))
        val fromSeoul = requireNotNull(r.next(list))
        assertEquals(listOf(matching), fromSeoul.choices)
        assertEquals(listOf(missingArrival), fromSeoul.unreadTrains.map { it.box })
    }

    @Test fun doNotRestoreTrainPromptWithoutSameWindowAndCompactHeader() {
        val incomplete = route()
        assertNotNull(incomplete.next(frame(trains)))
        assertNull(incomplete.next(frame(compactTrains.filterNot { it.text == "새로고침" })))

        val changedWindow = route()
        assertNotNull(changedWindow.next(frame(trains)))
        assertNull(changedWindow.next(frame(compactTrains).copy(window = 2)))

        assertNull(route().next(frame(compactTrains)))
    }

    @Test fun noSyntheticGoalOrMap() {
        assertNull(KorailTrial.create(null,target))
        assertNull(KorailTrial.create(KorailV6.map,null))
        assertNull(KorailTrial.create(KorailV6.map,JsonObject(target - "slots")))
    }
    @Test fun noStaleTargetOrBooking() {
        val r = route()
        r.next(frame(home("부산",other)))
        assertNull(r.next(frame(unknown)))
        assertNull(r.next(frame(payment)))
        assertNull(r.next(frame(reserved)))
    }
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
    private val compactTrains = listOf(b("이전"), t("서울 출발, 대전 도착"), b("수정"), b("새로고침"), b("장바구니"))
    private val sheet = trains + listOf(b("좌석 선택"), b("바로 예매"), b("운행 정보"), b("일반실"))
    private val seats = listOf(t("좌석 선택"), t("순방향"), t("창측"), t("내측"), t("예매"), b("닫기"))
    private val reserved = listOf(t("승차권 예약이 완료되었습니다"), b("결제"))
    private val payment = listOf(t("결제할 티켓"))
    private val paid = listOf(t("결제 완료"))
    private val loading = listOf(t("·"))
    private val unknown = List(12) { b("메뉴 $it") }

}
