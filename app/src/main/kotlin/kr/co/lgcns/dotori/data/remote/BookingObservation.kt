package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.data.route.*
import kr.co.lgcns.dotori.guide.engine.Journey
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.protectedLabel

/** Local only. Do not retain a tree, user input, arbitrary labels or a list of available seats. */
internal class BookingLabels {
    private val elements = mutableListOf<UiText>()
    private val buttons = mutableMapOf<Int, Pair<String, PixelBox>>()
    private val paymentButtons = mutableMapOf<Int, PixelBox>()
    private val markers = setOf(
        "어디로 떠나볼까요?", "열차 조회", "장바구니", "출발역 도착역 바꾸기",
        "이전날", "다음날", "조회옵션", "새로고침", "좌석 선택", "운행 정보", "일반실", "특실",
        "순방향", "역방향", "창측", "내측", "닫기", "예매", "바로 예매", RESERVED, "결제",
    )
    private val field = Regex("""(?:출발역|도착역|가는날|인원|좌석|선택한 좌석|선택 좌석|출발 시각|출발시간|출발시각|선택한 열차)[ ,:]+.{1,65}""")
    private val blocked = Regex("결제|인증번호|비밀번호|카드번호|회원번호|로그인하기|계좌번호")
    private val seatMarkers = Regex("""^(창측|내측) (순방향|역방향)(?=$|[ ,])""")

    fun accept(raw: String, owner: Int? = null, bounds: PixelBox? = null, selected: Boolean = false): Boolean {
        val value = raw.trim().replace(Regex("""\s+"""), " ").removeSuffix(", 버튼")
        if (protectedLabel(raw) || value != "결제" && blocked.containsMatchIn(value.filterNot(Char::isWhitespace))) return false
        // KorailTalk combines the side and direction with the seat details in one label.
        // Keep fixed markers and, for a selected node, its validated seat number locally.
        seatMarkers.find(value)?.let { marker ->
            elements += UiText("TEXT", marker.groupValues[1])
            elements += UiText("TEXT", marker.groupValues[2])
            if (selected) {
                val seatNumber = value.substring(marker.range.last + 1).trimStart(' ', ',')
                    .replace(selectedSuffix, "")
                if (seat.matches(seatNumber)) elements += UiText("TEXT", "선택 좌석 $seatNumber")
            }
            return true
        }
        val label = when {
            selected && seat.matches(value) -> "선택 좌석 $value"
            value in markers || field.matches(value) -> value
            else -> return true
        }
        if (label == "예매" || label == "바로 예매") {
            if (owner == null || bounds == null) return true
            val button = label to bounds
            if (buttons.put(owner, button)?.let { it != button } == true) return false
        }
        if (label == "결제" && owner != null && bounds != null &&
            paymentButtons.put(owner, bounds)?.let { it != bounds } == true) return false
        elements += UiText(if (owner == null) "TEXT" else "BUTTON", label)
        return true
    }

    fun finish(window: Int, viewport: PixelBox, covers: List<PixelBox>): BookingObservation? {
        if (window < 0 || !viewport.valid || buttons.size > 1) return null
        val button = buttons.values.singleOrNull()
        if (button != null && (!button.second.valid || !viewport.contains(button.second) ||
                covers.any { it.overlaps(button.second) })) return null
        val payment = paymentButtons.values.singleOrNull()?.takeIf { bounds ->
            button == null && elements.any { it.text == RESERVED } &&
                bounds.valid && viewport.contains(bounds) && covers.none { it.overlaps(bounds) }
        }
        return BookingObservation(window, elements.distinct(), button?.second, payment)
    }

    companion object {
        private const val RESERVED = "승차권 예약이 완료되었습니다"
        private val selectedSuffix = Regex("""(?: |, ?)선택됨$""")
        val seat = Regex("""\d{1,2}호차[ ,]*\d{1,3}[A-Za-z]""")
    }
}

internal data class BookingObservation(
    val window: Int, val elements: List<UiText>, val target: PixelBox?, val paymentEntry: PixelBox? = null,
)

/** Carry confirmed home fields forward, never substitute a search time or a goal for an actual train. */
internal class BookingJourney(private val map: Connectome) {
    private var home: Journey? = null
    private var trainTime: String? = null
    private val edges = KorailHome.fieldEdges(map.usableEdges("K1_MAIN", "book_ticket"))
    private val station = Regex("""[가-힣A-Za-z0-9()·]{1,20}""")
    private val date = Regex("""(?:\d{4}년\s*)?\d{1,2}월\s*\d{1,2}일(?:\s*\([월화수목금토일]\))?|\d{4}-\d{2}-\d{2}""")
    private val people = Regex("""(?:(?:어른|어린이|유아|경로|성인|청소년)\s*\d{1,2}명(?:,\s*|$))+""")
    private val departureTime = Regex("""(?:출발 시각|출발시간|출발시각|선택한 열차)[ ,:]+((?:[01]\d|2[0-3]):[0-5]\d)""")
    private val selectedSeat = Regex("""(?:선택한 좌석|선택 좌석|좌석)[ ,:]+(.+)""")
    private var last: BookingObservation? = null
    private var button: BookingButton? = null

    fun clear() {
        home = null
        trainTime = null
        last = null
        button = null
    }

    fun update(frame: BookingObservation, env: RailEnvironment): BookingScreen? {
        val items = frame.elements
        // The train sheet overlays the list. Both sets of tokens can have a perfect score.
        val expected = if (items.any { it == UiText("BUTTON", "바로 예매") } &&
            items.any { it == UiText("BUTTON", "좌석 선택") }) setOf("K5S_TRAIN_SHEET") else emptySet()
        val key = (ScreenMatcher.identify(map, items, expected) as? ScreenMatch.Found)?.key
        if (last != frame) button = null
        last = frame
        val fields = KorailHome.read(edges, items)
        fun observed(field: HomeField, old: String?, parse: (String) -> String?): String? {
            if (items.none { it.text.startsWith(field.label) && !it.text.contains("바꾸기") }) return old
            return fields[field]?.let(parse)
        }
        val prior = if (key == "K1_MAIN") null else home
        val route = Journey(
            observed(HomeField.DEPARTURE, prior?.departure) { it.takeIf(station::matches) },
            observed(HomeField.ARRIVAL, prior?.arrival) { it.takeIf(station::matches) },
            observed(HomeField.DATE, prior?.date) { date.find(it, 0)?.takeIf { m -> m.range.first == 0 }?.value },
            null, null,
            observed(HomeField.PASSENGERS, prior?.passengers) { it.takeIf(people::matches) },
        )
        val times = items.mapNotNull { departureTime.matchEntire(it.text)?.groupValues?.get(1) }.distinct()
        when (key) {
            "K1_MAIN" -> { home = route; trainTime = null; return null }
            "K5_TRAIN_LIST" -> { home = route; trainTime = null; return null }
            "K5S_TRAIN_SHEET" -> { home = route; trainTime = times.singleOrNull() }
            "K6_RESERVE" -> {
                home = route
                if (times.isNotEmpty()) trainTime = times.singleOrNull()
            }
            else -> { clear(); return null }
        }
        val box = frame.target ?: return null
        val name = if (key == "K6_RESERVE") "예매" else "바로 예매"
        if (items.count { it.role == "BUTTON" && it.text == name } != 1) return null
        val seats = items.mapNotNull { selectedSeat.matchEntire(it.text)?.groupValues?.get(1) }
            .filter(BookingLabels.seat::matches).distinct()
        val journey = route.copy(
            time = if (times.isEmpty()) trainTime else times.singleOrNull(),
            seat = if (key == "K6_RESERVE") seats.singleOrNull() else null,
        )
        // Index refers to the only element in the outgoing, filtered screen.
        val target = button ?: BookingButton(0, name, box).also { button = it }
        return BookingScreen(target, env, items, journey).takeIf { it.payload() != null }
    }
}
