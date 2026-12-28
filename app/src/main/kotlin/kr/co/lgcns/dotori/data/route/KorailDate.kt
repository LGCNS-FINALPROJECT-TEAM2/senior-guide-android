package kr.co.lgcns.dotori.data.route

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeParseException

/**
 * 코레일톡 날짜 규칙(커넥톰 명세서 v1.13 「날짜 슬롯 처리」).
 *
 * 서버는 date를 2026-12-24 형식으로만 준다. 화면과 비교하고 읽어 줄 글자는 앱이 만든다.
 * 읽을 수 없으면 짐작하지 않는다.
 */
internal object KorailDate {

    private val DAY = Regex("(?:([0-9]{4})\\s*년\\s*)?(?<![0-9])([0-9]{1,2})\\s*월\\s*([0-9]{1,2})\\s*일")
    private val WEEKDAY = Regex("\\([월화수목금토일]\\)")
    private val HEADER = Regex("([0-9]{4})\\s*년\\s*([0-9]{1,2})\\s*월")
    private val SELECTED_DAY = Regex("[0-9]{4}\\s*년\\s*[0-9]{1,2}\\s*월\\s*[0-9]{1,2}\\s*일\\s*\\([월화수목금토일]\\)")

    /** 목표 날짜. 형식이 다르거나 없는 날짜면 null이다. */
    fun goal(slots: Map<String, String>): LocalDate? =
        slots["date"]?.let { try { LocalDate.parse(it) } catch (_: DateTimeParseException) { null } }

    /** date에서 표시값을 만들어 더한다. date_say는 올해가 아니면 연도를 붙인다. */
    fun fill(slots: Map<String, String>, today: LocalDate): Map<String, String> {
        val date = goal(slots) ?: return slots
        val monthDay = "${date.monthValue}월 ${date.dayOfMonth}일"
        val full = "${date.year}년 $monthDay"
        return slots + mapOf(
            "date_home" to full,
            "date_ym" to "${date.year}년 ${date.monthValue}월",
            "date_d" to "${date.dayOfMonth}",
            "date_md" to monthDay,
            "date_say" to if (date.year == today.year) monthDay else full,
        )
    }

    /** 홈 가는날 칸이 목표와 같은지. 연 · 월 · 일을 다 읽지 못하면 null이다. 시각과 요일은 보지 않는다. */
    fun sameOnHome(value: String, goal: LocalDate): Boolean? {
        val (year, month, day) = DAY.find(value)?.destructured ?: return null
        if (year.isEmpty()) return null
        return year.toInt() == goal.year && month.toInt() == goal.monthValue && day.toInt() == goal.dayOfMonth
    }

    /** 홈 가는날 칸을 카드에 쓸 글자로 바꾼다. 「2026년 12월 24일 (목) 15:20」 → 「12월 24일(목)」. 시각은 조회 기준이라 뺀다. 못 읽으면 null이다. */
    fun cardDay(value: String): String? {
        val day = DAY.find(value) ?: return null
        val weekday = WEEKDAY.find(value, day.range.last)?.value.orEmpty()
        return "${day.groupValues[2].toInt()}월 ${day.groupValues[3].toInt()}일$weekday"
    }

    /** 달력 칸 글자가 목표의 월 · 일인지. 날짜 칸이 아니면 null이다(시간대 버튼 등). */
    fun sameCell(text: String, goal: LocalDate): Boolean? {
        val (year, month, day) = DAY.find(text)?.destructured ?: return null
        return (year.isEmpty() || year.toInt() == goal.year) &&
            month.toInt() == goal.monthValue && day.toInt() == goal.dayOfMonth
    }

    /** 날짜를 고르는 길(짚을 글자에 날짜 값이 들어가는 길)이 있는 화면인지. */
    fun isCalendar(candidates: List<Connectome.Edge>): Boolean = candidates.any(::picksDay)

    /** 시간대 선택 영역의 선택 날짜는 연도를 포함한 별도 글자다. 달력 칸(버튼)은 제외한다. */
    fun selectedDayMatches(elements: List<UiText>, goal: LocalDate): Boolean? {
        if (elements.none { it.role == "TEXT" && it.text == "시간대 선택" }) return null
        val summary = elements.asSequence()
            .filter { it.role == "TEXT" && !it.editable }
            .map { it.text.trim() }
            .filter(SELECTED_DAY::matches)
            .distinct()
            .singleOrNull() ?: return null
        return sameOnHome(summary, goal)
    }

    /**
     * 달력 머리의 연 · 월을 먼저 맞추고, 그 달에 속한 칸 하나를 짚는다.
     * 달을 못 읽거나, 이미 지난 달이거나, 칸을 하나로 정하지 못하면 짚지 않는다.
     */
    fun choose(candidates: List<Connectome.Edge>, session: GuideSession, goal: LocalDate, elements: List<UiText>): ConnectomeDecider.Pick {
        val miss = ConnectomeDecider.Pick.No(ConnectomeStep.Reason.DATE_NOT_FOUND)
        val shown = shownMonth(elements) ?: return miss
        val target = YearMonth.from(goal)
        if (shown < target) {
            return candidates.singleOrNull { it.repeatUntil == "{date_ym}" }?.let { ConnectomeDecider.Pick.Edge(it) } ?: miss
        }
        if (shown > target) return miss
        val edge = candidates.singleOrNull(::picksDay) ?: return miss
        val cell = elements.filter { it.role == "BUTTON" && sameCell(it.text, goal) == true }.singleOrNull() ?: return miss
        // 커넥톰의 글자로도 그 칸을 찾을 수 있어야 한다. v6은 date_say로 찾아 내년 날짜는 여기서 걸린다(v7의 date_md부터 된다).
        val words = edge.selector?.let { it.string("text_has") ?: it.string("text") }?.let { ConnectomeDecider.fill(it, session.slots) }
        return if (words != null && words in cell.text) ConnectomeDecider.Pick.Edge(edge) else miss
    }

    /** 달력 머리(「2026년 12월」)의 연 · 월. 없거나 서로 다른 것이 둘이면 null이다. */
    fun shownMonth(elements: List<UiText>): YearMonth? =
        elements.mapNotNull { HEADER.matchEntire(it.text.trim()) }
            .mapNotNull { m -> m.groupValues[2].toInt().takeIf { it in 1..12 }?.let { YearMonth.of(m.groupValues[1].toInt(), it) } }
            .distinct().singleOrNull()

    private fun picksDay(edge: Connectome.Edge): Boolean =
        edge.selector?.let { "{date_" in (it.string("text_has") ?: it.string("text")).orEmpty() } == true
}
