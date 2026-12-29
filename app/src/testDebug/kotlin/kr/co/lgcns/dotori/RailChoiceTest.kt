package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightSession
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.resolver.RailChoiceCollector
import kr.co.lgcns.dotori.perception.resolver.RailTrainCard
import kr.co.lgcns.dotori.perception.resolver.RailTrainLabel
import kr.co.lgcns.dotori.perception.resolver.RailTrainRoute
import kr.co.lgcns.dotori.perception.resolver.RailTrainStops
import org.junit.Assert.*
import org.junit.Test

class RailChoiceTest {
    private val viewport = PixelBox(0, 0, 400, 700)
    private val list = PixelBox(0, 100, 400, 650)
    private val first = PixelBox(5, 120, 395, 205)
    private val second = PixelBox(5, 206, 395, 291)
    private val third = PixelBox(5, 292, 395, 377)

    @Test fun routesOnlyStructuralRowsAndKeepsSoldOutRowsOutOfVisualFallback() {
        val collector = RailChoiceCollector()
        for (row in listOf(first, second, third)) assertEquals(row, collector.trainRow(row, list))
        assertNull(collector.trainRow(list, list))
        collector.trainLabel(first, "잔여석 4석")
        collector.trainLabel(second, "매진")
        collector.trainLabel(second, "예약 가능")
        val choices = collector.finish(viewport, emptyList())
        assertEquals(listOf(first, third), choices.trains.map { it.box })
        assertEquals(listOf(true, false), choices.trains.map { it.available })
        assertEquals(listOf(third), collector.finish(viewport, listOf(first)).trains.map { it.box })
    }

    @Test fun waitingListIsNotBookableByLabelOrVisualFallback() {
        for (label in listOf("대기신청", "대기 신청", "예약 대기")) {
            val collector = RailChoiceCollector()
            collector.trainRow(first, list)
            collector.trainLabel(first, label)
            val choices = collector.finish(viewport, emptyList())
            assertTrue(choices.trains.isEmpty())
            assertFalse(availableTrain("12:03 14:15 23,000원 $label", listOf("12:03", "14:15")))
        }
    }

    @Test fun availabilityInTheOtherRoomCanOverrideAScopedSoldOutStatus() {
        fun card(vararg labels: String): RailTrainCard? {
            val collector = RailChoiceCollector()
            collector.trainRow(first, list)
            labels.forEach { collector.trainLabel(first, it) }
            return collector.finish(viewport, emptyList()).trains.singleOrNull()
        }
        assertTrue(requireNotNull(card("일반실 잔여석 4석", "특실 매진")).available)
        assertTrue(requireNotNull(card("일반실 매진", "특실 예매 가능")).available)
        assertFalse(requireNotNull(card("특실 매진")).available)
        assertNull(card("일반실 예약 대기", "특실 매진"))
        assertNull(card("일반실 매진", "특실 매진"))
        assertNull(card("일반실 예매 가능", "특실 매진", "매진"))
        assertNull(card("일반실 예매 가능", "특실 매진", "운행 불가"))
        assertTrue(requireNotNull(card("예매 가능", "특실 객실 없음")).available)
    }

    @Test fun visualFareCanConfirmGeneralRoomWhenAccessibilityOnlyReportsPremiumSoldOut() {
        val collector = RailChoiceCollector()
        collector.trainRow(first, list)
        collector.trainLabel(first, "특실 매진")
        val card = collector.finish(viewport, emptyList()).trains.single()
        val route = requireNotNull(RailTrainRoute.from("서울", "대전"))
        val stops = RailTrainStops(setOf("서울"), setOf("대전"))
        val times = listOf("12:03", "14:15")
        val general = RailTrainLabel("일반실", PixelBox(265, 140, 301, 157))
        val price = RailTrainLabel("21,500원", PixelBox(310, 140, 380, 157))
        val premium = RailTrainLabel("특실 매진", PixelBox(265, 166, 380, 184))
        val lines = listOf(general, price, premium)
        val text = lines.joinToString(" ") { it.text }
        assertTrue(confirmsTrain(card, route, stops, text, times, lines))
        assertFalse(confirmsTrain(card, route, stops, text, times.take(1), lines))
        assertFalse(confirmsTrain(card, route, stops, "일반실 예약대기 21,500원, 특실 매진", times))
        assertFalse(confirmsTrain(card, route, RailTrainStops(setOf("용산"), setOf("서대전")), text, times, lines))
    }

    @Test fun fullyVisibleRowsMayTouchEitherEndButNotExtendBeyondIt() {
        val collector = RailChoiceCollector()
        val top = PixelBox(5, 100, 395, 185)
        val bottom = PixelBox(5, 565, 395, 650)
        for (box in listOf(top, bottom)) {
            assertEquals(box, collector.trainRow(box, list))
            collector.trainLabel(box, "예매 가능")
        }
        assertNull(collector.trainRow(PixelBox(5, 99, 395, 184), list))
        assertNull(collector.trainRow(PixelBox(5, 566, 395, 651), list))
        assertNull(collector.trainRow(list, list))
        assertEquals(listOf(top, bottom), collector.finish(viewport, emptyList()).trains.map { it.box })
    }

    @Test fun visualFallbackRequiresTwoTimesAndFareAndExcludesSoldOut() {
        val times = listOf("12:03", "14:15")
        assertTrue(availableTrain("12:03 14:15 일반실 23,000원", times))
        assertFalse(availableTrain("12:03 14:15 일반실 23,000원 매진", times))
        assertFalse(availableTrain("12:03 14:15", times))
        assertFalse(availableTrain("12:03 23,000원", times.take(1)))
    }

    @Test fun recordedTrainCardsRequireTheRequestedRouteInBothPaths() {
        val route = requireNotNull(RailTrainRoute.from("서울", "대전역"))
        val samples = listOf(
            TrainSample("A 1405", "12:07", "14:03", "용산", "서대전"),
            TrainSample("B 1405", "12:07", "14:03", "용산", "서대전"),
            TrainSample("B 1423", "13:24", "15:19", null, "서대전"),
            TrainSample("B 1463", "14:56", "16:58", null, "서대전"),
            TrainSample("B 1573", "15:10", "17:20", "용산", "서대전"),
            TrainSample("B 1425", "16:16", "18:17", null, "서대전"),
            TrainSample("B 1505", "16:42", "18:30", "용산", "서대전"),
            TrainSample("B 1021", "16:50", "18:33", "서울", "대전", matches = true),
        )
        for (sample in samples) {
            val labels = cardLabels(sample)
            val collector = RailChoiceCollector()
            collector.trainRow(first, list)
            collector.trainLabel(first, "예매 가능")
            labels.forEach { collector.trainLabel(first, it.text, it.bounds) }
            val accessibleCard = collector.finish(viewport, emptyList()).trains.single()
            assertEquals(sample.id, sample.matches, accessibleCard.available && accessibleCard.stops.matches(route))

            val visualCard = RailTrainCard(first, available = false, stops = RailTrainStops())
            val words = labels.map { it.text }
            assertEquals(sample.id, sample.matches, confirmsTrain(visualCard, route, RailTrainStops.read(labels),
                "${words.joinToString(" ")} 일반실 16,000원", words))
        }
    }

    @Test fun visualFallbackUsesAccessibilityAvailabilityButRejectsConflictsAndMissingStops() {
        val route = requireNotNull(RailTrainRoute.from("서울", "대전"))
        val available = RailTrainCard(first, available = true, stops = RailTrainStops(departures = setOf("서울")))
        val both = RailTrainStops(setOf("서울"), setOf("대전"))
        assertTrue(confirmsTrain(available, route, both, "서울 대전", emptyList()))
        assertFalse(confirmsTrain(available, route, both, "서울 대전 매진", emptyList()))
        assertFalse(confirmsTrain(available, route, RailTrainStops(), "16:50 18:33 16,000원", listOf("16:50", "18:33")))
        assertFalse(confirmsTrain(available, route, RailTrainStops(setOf("용산"), setOf("대전")), "", emptyList()))
        assertFalse(confirmsTrain(available, route, RailTrainStops(setOf("서울"), setOf("서대전")), "", emptyList()))
    }

    @Test fun stationDescriptionsUseExactOrderedNames() {
        val route = requireNotNull(RailTrainRoute.from("서울역", "대전"))
        for (label in listOf("서울역 출발, 대전역 도착", "출발역 서울, 도착역 대전", "서울 → 대전")) {
            assertTrue(label, RailTrainStops.read(listOf(RailTrainLabel(label, first))).matches(route))
        }
        val other = RailTrainStops.read(listOf(RailTrainLabel("서울 → 서대전", first)))
        assertFalse(other.agreesWith(route))
        val reversed = RailTrainStops.read(listOf(RailTrainLabel("대전 → 서울", first)))
        assertFalse(reversed.agreesWith(route))
    }

    private data class TrainSample(
        val id: String, val start: String, val end: String, val departure: String?, val arrival: String,
        val matches: Boolean = false,
    )

    private fun cardLabels(sample: TrainSample): List<RailTrainLabel> = listOfNotNull(
        RailTrainLabel(sample.start, PixelBox(20, 140, 80, 163)),
        RailTrainLabel(sample.end, PixelBox(110, 140, 170, 163)),
        sample.departure?.let { RailTrainLabel(it, PixelBox(20, 168, 70, 185)) },
        RailTrainLabel(sample.arrival, PixelBox(110, 168, 165, 185)),
    )

    @Test fun seatsUseFreshCoordinatesAndExcludeUnavailableAndCoveredBoxes() {
        val left = PixelBox(10, 250, 50, 295)
        val right = PixelBox(50, 250, 90, 295)
        val nextCar = PixelBox(110, 250, 150, 295)
        val current = RailChoiceCollector().apply {
            seat(left, "창측 순방향 1호차 3A", false)
            seat(right, "내측 역방향 1호차 3B", false)
            seat(right, "선택 불가", false)
        }
        val replacement = RailChoiceCollector().apply { seat(nextCar, "창측 순방향 2호차 3A", false) }
        assertEquals(listOf(left), current.finish(viewport, emptyList()).seats)
        assertTrue(current.finish(viewport, listOf(left)).seats.isEmpty())
        assertEquals(listOf(nextCar), replacement.finish(viewport, emptyList()).seats)
        assertEquals(2, replacement.finish(viewport, emptyList()).seatCar)
        current.seat(nextCar, "창측 순방향 2호차 3A", false)
        assertTrue(current.finish(viewport, emptyList()).seats.isEmpty())
        replacement.seat(nextCar, "창측 순방향 2호차 3A, 선택됨", false)
        val selected = replacement.finish(viewport, emptyList())
        assertTrue(selected.seats.isEmpty())
        assertTrue(selected.seatSelected)
    }

    @Test fun scrollClearsAllOutlinesAndRedrawsNewOnesWithoutAnotherAnnouncement() {
        val session = HighlightSession()
        val before = listOf(Box(10f, 10f, 30f, 30f), Box(30f, 10f, 50f, 30f))
        val after = listOf(Box(10f, 40f, 30f, 60f))
        assertEquals(before, (session.bubble("seats", "좌석 선택", 1, before) as HighlightCommand.Show).choices)
        session.displayed("seats")
        assertTrue(session.scrollStarted(1) is HighlightCommand.Hide)
        assertEquals(HighlightCommand.Keep, session.bubble("seats", "좌석 선택", 2, before))
        session.scrollSettled()
        assertEquals(HighlightCommand.Keep, session.bubble("seats", "좌석 선택", 1, before))
        val show = session.bubble("seats", "좌석 선택", 3, after) as HighlightCommand.Show
        assertEquals(after, show.choices)
        assertFalse(show.speak)
    }
}
