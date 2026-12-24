package kr.co.lgcns.dotori.guide.start

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 204 · 206 카드에 보일 날짜(3.4.1.2, 12/23 석주님 리뷰 ②).
 *
 * - 오늘 · 내일은 「오늘 16일(수)」 · 「내일 17일(목)」
 * - 같은 달의 다른 날은 월을 빼고 「20일(일)」
 * - 다른 달이면 월을 붙여 「1월 5일(화)」. 내일이라도 달이 바뀌면 「내일 1월 1일(금)」
 *
 * 기준일 [today]를 받아 계산하므로 실제 서버 값 없이 회귀 시험으로 확인한다.
 */
object StartDate {
    private val weekdays = listOf("월", "화", "수", "목", "금", "토", "일")

    fun text(date: LocalDate, today: LocalDate): String {
        val day = "${date.dayOfMonth}일(${weekdays[date.dayOfWeek.value - 1]})"
        // 달이 바뀌면 오늘 · 내일이어도 월을 붙인다(12/31에 「내일 1월 1일(금)」, 12/24 석주님 리뷰).
        val withMonth = if (date.year == today.year && date.month == today.month) day else "${date.monthValue}월 $day"
        return when (ChronoUnit.DAYS.between(today, date)) {
            0L -> "오늘 $withMonth"
            1L -> "내일 $withMonth"
            else -> withMonth
        }
    }

    /**
     * 카드 본문 한 줄. 사용자가 말한 값만 「 · 」로 잇는다. 날짜를 말하지 않았으면([date] null) 날짜를 넣지 않는다.
     * 아무것도 없으면 null(본문을 두지 않는다).
     */
    fun values(spoken: List<String?>, date: LocalDate?, today: LocalDate): String? =
        (spoken.filterNot { it.isNullOrBlank() } + listOfNotNull(date?.let { text(it, today) }))
            .filterNotNull()
            .joinToString(" · ")
            .takeIf { it.isNotEmpty() }
}
