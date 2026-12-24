package kr.co.lgcns.dotori.guide.start

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 기준일을 2026년 12월 16일(수)로 고정한다. */
class StartDateTest {
    private val today = LocalDate.of(2026, 12, 16)

    @Test fun tomorrowOmitsTheMonth() {
        assertEquals("내일 17일(목)", StartDate.text(LocalDate.of(2026, 12, 17), today))
    }

    @Test fun todayIsSaidAsToday() {
        assertEquals("오늘 16일(수)", StartDate.text(today, today))
    }

    @Test fun anotherDayThisMonthOmitsTheMonth() {
        assertEquals("24일(목)", StartDate.text(LocalDate.of(2026, 12, 24), today))
    }

    @Test fun anotherMonthShowsTheMonth() {
        assertEquals("1월 5일(화)", StartDate.text(LocalDate.of(2027, 1, 5), today))
    }

    @Test fun sameDayNumberInAnotherMonthStillShowsTheMonth() {
        assertEquals("1월 16일(토)", StartDate.text(LocalDate.of(2027, 1, 16), today))
    }

    @Test fun anUnspokenDateIsNotAdded() {
        assertEquals("대전", StartDate.values(listOf("대전"), date = null, today = today))
        assertNull(StartDate.values(emptyList(), date = null, today = today))
    }

    @Test fun spokenValuesAndDateAreJoined() {
        assertEquals("대전 · 내일 17일(목)", StartDate.values(listOf("대전"), LocalDate.of(2026, 12, 17), today))
    }

    @Test fun tomorrowInTheNextMonthShowsTheMonth() {
        // 석주님 재현: 12월 31일에 1월 1일을 요청하면 「내일 1일(금)」이 아니라 「내일 1월 1일(금)」.
        assertEquals("내일 1월 1일(금)", StartDate.text(LocalDate.of(2027, 1, 1), LocalDate.of(2026, 12, 31)))
    }

    @Test fun tomorrowAcrossAMonthInsideTheYearShowsTheMonth() {
        assertEquals("내일 2월 1일(월)", StartDate.text(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 1, 31)))
    }

    @Test fun tomorrowInTheSameMonthStillOmitsTheMonth() {
        assertEquals("내일 31일(목)", StartDate.text(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 12, 30)))
    }
}
