package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightSession
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.resolver.RailChoiceCollector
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
        assertEquals(listOf(first), choices.trains)
        assertEquals(listOf(third), choices.unreadTrains)
        assertTrue(collector.finish(viewport, listOf(first)).trains.isEmpty())
    }

    @Test fun waitingListIsNotBookableByLabelOrVisualFallback() {
        for (label in listOf("대기신청", "대기 신청", "예약 대기")) {
            val collector = RailChoiceCollector()
            collector.trainRow(first, list)
            collector.trainLabel(first, label)
            val choices = collector.finish(viewport, emptyList())
            assertTrue(choices.trains.isEmpty())
            assertTrue(choices.unreadTrains.isEmpty())
            assertFalse(availableTrain("12:03 14:15 23,000원 $label", listOf("12:03", "14:15")))
        }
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
        assertEquals(listOf(top, bottom), collector.finish(viewport, emptyList()).trains)
    }

    @Test fun visualFallbackRequiresTwoTimesAndFareAndExcludesSoldOut() {
        val times = listOf("12:03", "14:15")
        assertTrue(availableTrain("12:03 14:15 일반실 23,000원", times))
        assertFalse(availableTrain("12:03 14:15 일반실 23,000원 매진", times))
        assertFalse(availableTrain("12:03 14:15", times))
        assertFalse(availableTrain("12:03 23,000원", times.take(1)))
    }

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
