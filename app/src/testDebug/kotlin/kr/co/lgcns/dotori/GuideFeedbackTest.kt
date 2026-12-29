package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.ui.component.CardValue
import kr.co.lgcns.dotori.ui.component.ValueIcon
import java.time.LocalDate
import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.interaction.overlay.Box
import org.junit.Assert.*
import org.junit.Test

class GuideFeedbackTest {
    @Test fun confirmedDestinationReplacesOldStationAndKeepsOtherValues() {
        val today = LocalDate.of(2026, 12, 24)
        fun card(arrival: String) = railCardValues(buildJsonObject {
            putJsonObject("slots") {
                put("departure", "서울")
                put("arrival", arrival)
                put("passengers", 2)
                put("date", "2026-12-25")
            }
        }, today)
        fun expected(arrival: String) = listOf(
            CardValue(ValueIcon.DEPARTURE, "서울 출발"), CardValue(ValueIcon.ARRIVAL, arrival),
            CardValue(ValueIcon.DATE, "내일 25일(금)"), CardValue(ValueIcon.PASSENGERS, "2명"),
        )
        assertEquals(expected("대전 도착"), card("대전"))
        assertEquals(expected("부산역 도착"), card("부산역"))
    }

    @Test fun missingValuesNeverAddAnOldDestinationOrDefaultDate() {
        assertTrue(railCardValues(null).isEmpty())
        assertTrue(railCardValues(buildJsonObject { put("slots", JsonNull) }).isEmpty())
        assertEquals(listOf(CardValue(ValueIcon.ARRIVAL, "부산 도착")), railCardValues(buildJsonObject {
            putJsonObject("slots") {
                put("arrival", "부산")
                put("date", JsonNull)
                put("other", "대전")
            }
        }))
    }

    private var visible = false
    private var stops = 0
    private var finish: (() -> Unit)? = null
    private var started: (() -> Unit)? = null
    private var requests = 0
    private val speech = GuideSpeech({ _, start, done ->
        requests++
        started = start
        finish = done
    }, { stops++; finish = null })
    private val display = RailDisplay(object : HighlightDisplay {
        override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
            visible = true
            return true
        }
        override fun hide() { visible = false }
    }, speech) { null }

    @Test fun cancelledBeforeStartRetriesButStartedSpeechDoesNotRepeat() {
        fun show() = display.presenter.show("e04-date", Box(10f, 20f, 300f, 120f), "날짜를 누르세요")
        assertTrue(show())
        assertTrue(display.presenter.show("e04-date", Box(10f, 24f, 300f, 124f), "날짜를 누르세요"))
        assertEquals(1, requests)
        val delayed = checkNotNull(started)
        display.hide()
        delayed()
        assertTrue(show())
        assertEquals(2, requests)
        checkNotNull(started).invoke()
        display.hide()
        assertTrue(show())
        assertEquals(2, requests)
    }

    @Test fun leavingScreenStopsBubbleEvenWithoutNextScreen() {
        assertTrue(display.presenter.showBubble("direct", "직접 골라 주세요"))
        assertTrue(visible)
        assertNotNull(finish)
        display.hide()
        display.hide()
        assertFalse(visible)
        assertNull(finish)
        assertEquals(1, stops)
    }

    @Test fun lateCompletionCannotPreventNewHighlightFromStopping() {
        assertTrue(display.presenter.showBubble("before", "직접 골라 주세요"))
        val old = checkNotNull(finish)
        display.hide()
        assertTrue(display.presenter.show("station", Box(10f, 20f, 300f, 120f), "부산을 누르세요"))
        old()
        display.hide()
        assertEquals(2, stops)
        assertNull(finish)
    }

    @Test fun screenChangeDoesNotInterruptNoticeOrBlockResume() {
        assertTrue(display.presenter.showBubble("direct", "직접 골라 주세요"))
        var resumed = false
        speech.read("이어서 안내할게요") { resumed = true }
        display.hide()
        assertEquals(0, stops)
        checkNotNull(finish).invoke()
        assertTrue(resumed)
    }
}
