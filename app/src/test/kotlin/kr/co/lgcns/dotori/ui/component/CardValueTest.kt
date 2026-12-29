package kr.co.lgcns.dotori.ui.component

import kr.co.lgcns.dotori.guide.confirm.ReserveJourney
import kr.co.lgcns.dotori.guide.start.StartDate
import kr.co.lgcns.dotori.ui.confirm.values
import kr.co.lgcns.dotori.ui.start.spokenRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CardValueTest {
    @Test fun spokenValuesComeOnePerRow() {
        val line = StartDate.values(listOf("서울 출발", "대전 도착"), LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 16))
        assertEquals(listOf("서울 출발", "대전 도착", "내일 17일(목)"), spokenRows(line).map { it.text })
    }

    @Test fun nothingSpokenMeansNoRows() {
        assertTrue(spokenRows(null).isEmpty())
        assertTrue(spokenRows(" ").isEmpty())
    }

    @Test fun onlyTheLinesThatWereReadAreShown() {
        val journey = ReserveJourney("서울 → 대전", date = " ", seat = "18호차 6C, 어른 1명")
        assertEquals(
            listOf(CardValue(ValueIcon.DEPARTURE, "서울 → 대전"), CardValue(ValueIcon.SEAT, "18호차 6C, 어른 1명")),
            journey.values(),
        )
        assertTrue(ReserveJourney().values().isEmpty())
    }

    /** 화면에서 읽은 날짜의 올해 연도는 보이지 않는다. 좁은 폰에서 두 줄이 되기 때문이다. 확인받는 값은 그대로다. */
    @Test fun thisYearIsNotShown() {
        fun shown(date: String) = ReserveJourney(date = date).values(thisYear = 2026).single().text
        assertEquals("12월 24일(목) 15:45", shown("2026년 12월 24일(목) 15:45"))
        assertEquals("다른 해는 남긴다", "2027년 1월 2일(토) 09:10", shown("2027년 1월 2일(토) 09:10"))
        assertEquals("연도가 없으면 그대로", "12월 24일(목) 15:45", shown("12월 24일(목) 15:45"))
        assertEquals("글 가운데의 숫자는 건드리지 않는다", "12월 24일(목) 2026년", shown("12월 24일(목) 2026년"))

        val before = ReserveJourney(date = "2026년 12월 24일(목) 15:45")
        assertEquals("같은 값이면 달라졌다고 하지 않는다", false, before.values(before, thisYear = 2026).single().changed)
    }

    /** 313.7: 지난번에 확인한 여정과 다른 줄만 도드라진다. 못 읽은 줄은 비교하지 않는다. */
    @Test fun onlyTheLinesThatDifferFromLastTimeStandOut() {
        val before = ReserveJourney("서울 → 대전", "12월 17일(목) 15:45", "18호차 6C, 어른 1명")
        val now = before.copy(date = "12월 17일(목) 16:10", seat = null)
        assertEquals(listOf(false, true), now.values(before).map { it.changed })
        assertEquals("같으면 도드라질 것이 없다", listOf(false, false, false), before.values(before).map { it.changed })
        assertEquals("비교할 것이 없으면 보통 카드", listOf(false, false, false), before.values().map { it.changed })
    }

    @Test fun iconsFollowTheSlotNamesOfTheServer() {
        assertEquals(ValueIcon.ARRIVAL, ValueIcon.of("arrival"))
        assertEquals(ValueIcon.SEAT, ValueIcon.of("seat_class"))
        assertNull(ValueIcon.of("unknown"))
    }
}
