package kr.co.lgcns.dotori.data.route

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 코레일톡 홈의 칸. 순서가 정해져 있다(석주님 12/22 홈 칸 표).
 * [label]은 커넥톰 길의 selector.text_has와 같다. 길 번호로 찾지 않고 이 글자로 찾는다.
 * [slot]이 있는 칸(도착역 · 가는날)은 늘 목표와 비교한다. 출발역은 사용자가 말했을 때만 비교한다. 나머지는 사용자가 직접 고른다.
 */
internal enum class HomeField(val label: String, val slot: String?, val sayKey: String?) {
    DEPARTURE("출발역", null, "home_departure"),
    ARRIVAL("도착역", "arrival", null),
    DATE("가는날", "date", null),
    PASSENGERS("인원,", null, "home_passengers"),
    SEAT("좌석", null, "home_seat");

    /** 사용자가 이 칸의 값을 말했을 때 목표(goal.slots)에 들어오는 이름. */
    val spokenSlot: String
        get() = when (this) {
            DEPARTURE -> "departure"
            ARRIVAL -> "arrival"
            DATE -> "date"
            PASSENGERS -> "passengers"
            SEAT -> "seat_class"
        }
}

/**
 * 코레일톡에만 쓰는 홈 규칙. 공통 엔진과 나눠 둔다.
 *
 * - 홈에 올 때마다 칸 값을 새로 읽는다(상태를 갖지 않는다).
 * - (말한) 출발역 → 도착역 → 가는날 순서로 목표와 비교하고, 이미 맞는 칸은 건너뛰어 처음 틀린 칸부터 짚는다.
 * - 못 읽으면 한 번 더 읽고, 그래도 모르면 서버나 사용자에게 넘긴다. 그 전에는 열차 조회를 짚지 않는다.
 * - 다 맞으면 열차 조회를 짚고, 말하지 않은 출발역 · 인원 · 좌석을 한 번 읽어 드린다. 못 읽은 값은 건너뛴다.
 * - 역 고르기 화면은 출발역과 도착역이 같이 쓰므로 세션의 [GuideSession.homeItem]으로 나눈다.
 * - 가는날과 달력은 [KorailDate]로 연 · 월 · 일을 비교한다.
 */
internal object KorailHome {

    const val PACKAGE = "com.korail.talk"

    /** 코레일톡 홈이나 역 고르기 화면이면 고른 결과, 아니면 null(공통 규칙으로 넘긴다). */
    fun choose(
        map: Connectome,
        session: GuideSession,
        screen: String,
        candidates: List<Connectome.Edge>,
        elements: List<UiText>,
    ): ConnectomeDecider.Pick? {
        if (map.packageName != PACKAGE) return null
        // 홈은 그 일 경로의 첫 화면이다. 칸 길이 몇 개 빠져도 홈으로 보고, 비교할 칸 길이 없으면 열차 조회로 건너뛰지 않는다.
        if (screen == map.feature(session.feature)?.route?.firstOrNull()) {
            return onHome(map, session, screen, candidates, fieldEdges(candidates), elements)
        }
        val station = stationScreen(map, session.feature)
        if (station != null && screen == station) return onStation(session, candidates, elements)
        val goal = KorailDate.goal(session.slots)
        if (goal != null && !session.pickDone && KorailDate.isCalendar(candidates)) {
            return KorailDate.choose(candidates, session, goal, elements)
        }
        return null
    }

    /** 홈 칸 → 그 칸을 누르는 길. selector.text_has로 찾는다. */
    fun fieldEdges(edges: List<Connectome.Edge>): Map<HomeField, Connectome.Edge> =
        HomeField.entries.mapNotNull { field ->
            edges.singleOrNull { it.selector?.string("text_has") == field.label }?.let { field to it }
        }.toMap()

    /** 출발역 칸과 도착역 칸이 같이 가는 화면이 역 고르기 화면이다. */
    fun stationScreen(map: Connectome, feature: String): String? {
        val active = map.edges.filter { it.isActive && (it.feature == null || it.feature == feature) }
        val departure = active.firstOrNull { it.selector?.string("text_has") == HomeField.DEPARTURE.label }?.to
        val arrival = active.firstOrNull { it.selector?.string("text_has") == HomeField.ARRIVAL.label }?.to
        return departure?.takeIf { it == arrival }
    }

    /**
     * 홈 칸 값을 읽는다. 칸 이름이 든 버튼에서 이름을 뺀 나머지가 값이다. 비어 있으면 못 읽은 것(null)이다.
     * text_not_has(「바꾸기」)가 든 버튼은 칸이 아니다.
     */
    fun read(edges: Map<HomeField, Connectome.Edge>, elements: List<UiText>): Map<HomeField, String?> =
        HomeField.entries.associateWith { field ->
            val selector = edges[field]?.selector
            val not = selector?.string("text_not_has")
            val button = elements.filter { el ->
                el.role == (selector?.string("role") ?: "BUTTON") && field.label in el.text && (not == null || not !in el.text)
            }.singleOrNull()
            val value = button?.text?.replace(field.label, "")?.trim(' ', ',', '\n', ':')?.replace(BUTTON_SUFFIX, "")?.trim()
            // 역 칸은 「출발역 서울 선택됨」처럼 끝에 상태 말이 붙는다(12/4 실측). 「도착역 선택」은 빈 칸이다.
            val clean = if (field == HomeField.DEPARTURE || field == HomeField.ARRIVAL) value?.replace(STATION_SUFFIX, "") else value
            clean?.takeIf { it.isNotBlank() }
        }

    /** 「인원, 어른 1명, 버튼」의 끝말(12/4 실측). */
    private val BUTTON_SUFFIX = Regex(",?\\s*버튼$")
    private val STATION_SUFFIX = Regex("(^|\\s+)선택[^,]*$")

    private fun onHome(
        map: Connectome,
        session: GuideSession,
        screen: String,
        candidates: List<Connectome.Edge>,
        fields: Map<HomeField, Connectome.Edge>,
        elements: List<UiText>,
    ): ConnectomeDecider.Pick {
        val values = read(fields, elements)
        val unread = if (session.homeReread) ConnectomeStep.Reason.ASK_HOME else ConnectomeStep.Reason.REREAD_HOME
        for (field in HomeField.entries) {
            if (field in session.toPick) {
                return ConnectomeDecider.Pick.Edge(fields[field] ?: return ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NO_EDGE))
            }
            // 출발역을 말하지 않았으면 비교하지 않고 조회 전에 읽어만 드린다.
            val slot = field.slot
                ?: field.spokenSlot.takeIf { field == HomeField.DEPARTURE && !session.slots[it].isNullOrBlank() }
                ?: continue
            val goal = session.slots[slot] ?: return ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NEED_SLOT)
            // 비교할 칸을 짚을 길이 없으면 값과 상관없이 넘어가지 않는다.
            val edge = fields[field] ?: return ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NO_EDGE)
            val value = values[field] ?: return ConnectomeDecider.Pick.No(unread)
            val matched = KorailDate.goal(session.slots).takeIf { field == HomeField.DATE }
                ?.let { date ->
                    // 연 · 월 · 일을 읽지 못한 것은 다른 날짜가 아니다. 못 읽은 칸과 같이 다룬다.
                    KorailDate.sameOnHome(value, date) ?: return ConnectomeDecider.Pick.No(unread)
                }
                ?: sameStation(value, goal)
            if (!matched) return ConnectomeDecider.Pick.Edge(edge)
        }
        val next = map.nextOnRoute(session.feature, screen)
        val search = candidates.singleOrNull { it.to == next } ?: return ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NO_EDGE)
        val readOut = HomeField.entries.mapNotNull { f ->
            val key = f.sayKey ?: return@mapNotNull null
            val value = values[f] ?: return@mapNotNull null
            // 사용자가 말한 값이 화면과 같으면 읽지 않는다. 다르면 모르고 지나가지 않게 읽어 드린다(3.5.1.3).
            val same = if (f == HomeField.DEPARTURE) ::sameStation else ::same
            if (session.slots[f.spokenSlot]?.let { same(value, it) } == true) null else key to value
        }.toMap()
        return ConnectomeDecider.Pick.Edge(search, readOut)
    }

    private fun onStation(session: GuideSession, candidates: List<Connectome.Edge>, elements: List<UiText>): ConnectomeDecider.Pick =
        when (session.homeItem) {
            HomeField.DEPARTURE -> candidates.singleOrNull { it.action == "PICK_BY_USER" }
                ?.let { ConnectomeDecider.Pick.Edge(it) }
                ?: ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NO_EDGE)
            HomeField.ARRIVAL -> {
                val key = "{${HomeField.ARRIVAL.slot}}"
                val forArrival = candidates.filter { e ->
                    e.repeatUntil == key || e.selector?.let { s -> s.string("text") == key || s.string("text_has") == key } == true
                }
                val goal = session.slots[HomeField.ARRIVAL.slot]
                val name = goal?.let { nameOnScreen(it, elements) }
                if (name == null || name == goal) {
                    ConnectomeDecider.byVisibility(forArrival, session, elements)
                } else {
                    pickNamed(forArrival, name)
                }
            }
            else -> ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NEED_HOME_ITEM)
        }

    /** 목표 역이 목록에 어떤 글자로 나와 있는지. 똑같은 글자를 먼저 찾고, 없을 때만 끝의 「역」을 빼고 찾는다. 없으면 null이다. */
    private fun nameOnScreen(goal: String, elements: List<UiText>): String? {
        val names = elements.filter { it.role == "BUTTON" }.map { it.text.trim() }
        return names.firstOrNull { same(it, goal) } ?: names.firstOrNull { sameStation(it, goal) }
    }

    /** 목표와 글자가 조금 다른 역을 짚는다. 이번 안내의 글자만 화면에 맞추고 세션의 목표는 그대로 둔다. */
    private fun pickNamed(forArrival: List<Connectome.Edge>, name: String): ConnectomeDecider.Pick {
        val edge = forArrival.singleOrNull { it.selector != null } ?: return ConnectomeDecider.Pick.No(ConnectomeStep.Reason.NO_EDGE)
        val selector = JsonObject(edge.selector.orEmpty() + ("text" to JsonPrimitive(name)))
        return ConnectomeDecider.Pick.Edge(edge.copy(selector = selector), mapOf(HomeField.ARRIVAL.spokenSlot to name))
    }

    /** 같은 역인지. 글자가 다르면 끝의 「역」만 빼고 다시 본다(「서울역」과 「서울」). */
    private fun sameStation(value: String, goal: String) = same(value, goal) || stationBase(value) == stationBase(goal)

    private fun stationBase(name: String): String =
        name.filterNot { it.isWhitespace() }.let { if (it.length > 2) it.removeSuffix("역") else it }

    /** 띄어쓰기를 빼고 같은 글자인지 본다. */
    private fun same(value: String, goal: String) = value.filterNot { it.isWhitespace() } == goal.filterNot { it.isWhitespace() }
}
