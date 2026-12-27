package kr.co.lgcns.dotori.data.route

/**
 * 안내 한 번에 필요한 세션 정보. 상태를 바꾸고 이어 가는 일(연속 안내)은 3.5.1.3에서 한다.
 *
 * @param slots 목표 값. arrival · date와 말에 쓰는 date_say · date_ym.
 * @param seen 이번 세션에서 지나온 화면 키. 순서대로.
 * @param homeItem 홈에서 마지막으로 누른 칸. 출발역과 도착역이 같은 역 고르기 화면을 쓰므로 이것으로 나눈다.
 * @param pickDone 지금 화면에서 사용자가 고르기를 마쳤는지(인원 · 날짜 · 자리).
 * @param homeReread 홈 값을 이미 한 번 다시 읽었는지.
 * @param homeReadOutDone 열차 조회 전에 출발역 · 인원 · 좌석을 이미 읽어 드렸는지.
 * @param toPick 사용자가 바꾸겠다고 한 홈 칸 중 화면 값과 비교하지 않는 칸(인원 · 좌석). 그 칸을 열면 빠진다.
 */
internal data class GuideSession(
    val feature: String,
    val slots: Map<String, String> = emptyMap(),
    val seen: List<String> = emptyList(),
    val homeItem: HomeField? = null,
    val pickDone: Boolean = false,
    val homeReread: Boolean = false,
    val homeReadOutDone: Boolean = false,
    val toPick: Set<HomeField> = emptySet(),
)

/** 커넥톰으로 정한 다음 행동. 앱은 대신 누르지 않는다. */
internal sealed interface ConnectomeStep {

    /**
     * 사용자가 할 곳을 알려 준다.
     * [highlight]는 테두리, [bubble]은 말풍선이다. [confirm]이면 말하고 확인한 뒤 사용자가 직접 누른다.
     */
    data class Guide(
        val screen: String,
        val edge: Connectome.Edge,
        val say: String,
        val highlight: Boolean,
        val bubble: Boolean,
        val confirm: Boolean,
    ) : ConnectomeStep

    /**
     * 테두리를 지우고 기다린다. 서버 WAIT 재시도와는 다른 행동이다.
     * [sendScreen]이 false면 화면 정보를 서버에 보내지 않는다(결제 · 민감 화면).
     */
    data class Wait(
        val screen: String?,
        val edge: Connectome.Edge?,
        val say: String?,
        val sendScreen: Boolean,
        val reason: WaitReason,
    ) : ConnectomeStep

    /** 그 일을 마쳤다. */
    data class Done(val screen: String) : ConnectomeStep

    /** 기기에서 정하지 못했다. 짐작하지 않는다. 테두리도 그리지 않는다. */
    data class Unresolved(val reason: Reason, val screen: String? = null, val sendScreen: Boolean = true) : ConnectomeStep

    enum class WaitReason {
        /** 커넥톰의 WAIT 길(로딩 · 결제). */
        MAP,

        /** 로그인 · 인증처럼 민감한 화면. */
        SENSITIVE,
    }

    enum class Reason {
        /** 등록되지 않은 화면. 서버에 넘긴다. */
        UNREGISTERED,

        /** 비슷한 화면이 여럿이다. 서버에 넘긴다. */
        AMBIGUOUS,

        /** 등록 화면이지만 이 일에 쓸 길이 없다. */
        NO_NEXT,

        /** 길이 여럿인데 정상 경로로도 고를 수 없다. */
        NO_EDGE,

        /** 목표 값이 없어 짚을 곳을 정할 수 없다. */
        NEED_SLOT,

        /** 확인 단계인데 안내 문구가 비어 있다. 짚지 않는다. */
        NO_SAY,

        /** 역 고르기 화면인데 출발역인지 도착역인지 모른다. */
        NEED_HOME_ITEM,

        /** 홈의 도착역이나 가는날(말했으면 출발역도)을 읽지 못했다. 한 번 더 읽는다. */
        REREAD_HOME,

        /** 다시 읽어도 모른다. 서버에 넘기거나 사용자에게 묻는다. 열차 조회는 짚지 않는다. */
        ASK_HOME,

        /** 달력에서 목표 날짜 칸을 하나로 정하지 못했다. 짚지 않고 서버에 넘긴다. */
        DATE_NOT_FOUND,

        /** 목표 값을 바꿨는데 고를 칸이 있는 화면(홈)이 아니다. 돌아가는 길은 커넥톰에 없어 서버에 넘긴다. */
        GOAL_CHANGED,
    }
}

/**
 * 커넥톰 v6으로 다음 행동을 고른다(3.5.1.2). 통신하지 않고 상태를 갖지 않는다.
 *
 * 순서: 민감 화면 → 화면 판별 → 화면 구분(미등록 · 다음 행동 없음 · 완료) → 길 고르기.
 */
internal object ConnectomeDecider {

    fun decide(map: Connectome, session: GuideSession, elements: List<UiText>): ConnectomeStep {
        if (SensitiveScreen.isSensitive(elements)) return sensitive(null)
        val expected = session.seen.lastOrNull()
            ?.let { last -> map.edges.filter { it.from == last && it.isActive }.map { it.to } }
            .orEmpty()
        val labels = elements.filterNot { it.editable }
        return when (val match = ScreenMatcher.identify(map, labels, expected)) {
            ScreenMatch.Protected -> sensitive(null)
            is ScreenMatch.Found -> decideOn(map, session, match.key, labels)
            is ScreenMatch.Ambiguous -> ConnectomeStep.Unresolved(ConnectomeStep.Reason.AMBIGUOUS)
            ScreenMatch.None -> ConnectomeStep.Unresolved(ConnectomeStep.Reason.UNREGISTERED)
        }
    }

    /** 화면 키를 이미 안다고 보고 고른다. */
    fun decideOn(map: Connectome, session: GuideSession, screen: String, elements: List<UiText>): ConnectomeStep {
        if (elements.isNotEmpty() && SensitiveScreen.isSensitive(elements)) return sensitive(screen)
        val info = map.screen(screen)
        if (info?.protection()?.blocked == true) {
            if (info.protection() == Protection.SECURE) return sensitive(screen)
            val wait = map.usableEdges(screen, session.feature).singleOrNull { it.action == "WAIT" }
                ?: return sensitive(screen)
            return stepOf(map, session, screen, wait, false, emptyMap())
        }
        when (ScreenStatus.classify(map, session.feature, screen, session.seen)) {
            ScreenKind.UNREGISTERED -> return ConnectomeStep.Unresolved(ConnectomeStep.Reason.UNREGISTERED)
            ScreenKind.DONE -> return ConnectomeStep.Done(screen)
            ScreenKind.NO_NEXT -> return ConnectomeStep.Unresolved(ConnectomeStep.Reason.NO_NEXT, screen)
            ScreenKind.HAS_NEXT -> Unit
        }
        val candidates = map.usableEdges(screen, session.feature)
        val pick = KorailHome.choose(map, session, screen, candidates, elements)
            ?: choose(map, session, screen, candidates, elements)
        return when (pick) {
            is Pick.Edge -> stepOf(map, session, screen, pick.edge, true, pick.values)
            is Pick.No -> ConnectomeStep.Unresolved(pick.reason, screen)
        }
    }

    /** 길 고르기 결과. [values]는 말에 넣을 홈 값이다. */
    sealed interface Pick {
        data class Edge(val edge: Connectome.Edge, val values: Map<String, String> = emptyMap()) : Pick
        data class No(val reason: ConnectomeStep.Reason) : Pick
    }

    /**
     * 공통 규칙.
     * - 길이 하나면 그 길.
     * - 아직 고르지 않았으면 화면에 머무는 길(고르기 · 넘기기). 여럿이면 목표가 보이면 짚는 길, 안 보이면 repeat_until 길.
     * - 골랐으면 화면을 떠나는 길. 여럿이면 정상 경로의 다음 화면으로 가는 길.
     */
    internal fun choose(
        map: Connectome,
        session: GuideSession,
        screen: String,
        candidates: List<Connectome.Edge>,
        elements: List<UiText>,
    ): Pick {
        candidates.singleOrNull()?.let { return Pick.Edge(it) }
        val staying = candidates.filter { it.to == screen }
        val leaving = candidates - staying.toSet()
        if (!session.pickDone && staying.isNotEmpty()) {
            staying.singleOrNull()?.let { return Pick.Edge(it) }
            return byVisibility(staying, session, elements)
        }
        leaving.singleOrNull()?.let { return Pick.Edge(it) }
        val next = map.nextOnRoute(session.feature, screen)
        return leaving.singleOrNull { it.to == next }?.let { Pick.Edge(it) } ?: Pick.No(ConnectomeStep.Reason.NO_EDGE)
    }

    /** 짚는 길(selector)과 되풀이 길(repeat_until) 중, 목표가 화면에 보이면 짚는 길을 고른다. */
    internal fun byVisibility(edges: List<Connectome.Edge>, session: GuideSession, elements: List<UiText>): Pick {
        val repeat = edges.filter { it.repeatUntil != null }
        val direct = (edges - repeat.toSet()).singleOrNull() ?: return Pick.No(ConnectomeStep.Reason.NO_EDGE)
        val loop = repeat.singleOrNull() ?: return Pick.No(ConnectomeStep.Reason.NO_EDGE)
        val visible = isVisible(direct, session.slots, elements) ?: return Pick.No(ConnectomeStep.Reason.NEED_SLOT)
        return Pick.Edge(if (visible) direct else loop)
    }

    /** 길이 짚을 버튼이 화면에 있는지. 목표 값이 없어 글자를 모르면 null. */
    internal fun isVisible(edge: Connectome.Edge, slots: Map<String, String>, elements: List<UiText>): Boolean? {
        val selector = edge.selector ?: return null
        val role = selector.string("role")
        val exact = selector.string("text")?.let { fill(it, slots) ?: return null }
        val has = selector.string("text_has")?.let { fill(it, slots) ?: return null }
        return elements.any { el ->
            (role == null || el.role == role) &&
                (exact == null || el.text.trim() == exact) &&
                (has == null || has in el.text)
        }
    }

    private fun stepOf(
        map: Connectome,
        session: GuideSession,
        screen: String,
        edge: Connectome.Edge,
        canSend: Boolean,
        values: Map<String, String>,
    ): ConnectomeStep {
        val words = session.slots + values
        if (edge.action == "WAIT") {
            return ConnectomeStep.Wait(screen, edge, edge.say?.let { say(it, words) }, canSend, ConnectomeStep.WaitReason.MAP)
        }
        // 짚을 글자에 목표 값이 필요한데 없으면 짐작하지 않는다.
        val selector = edge.selector
        if (selector != null && listOf("text", "text_has").any { key -> selector.string(key)?.let { fill(it, session.slots) == null } == true }) {
            return ConnectomeStep.Unresolved(ConnectomeStep.Reason.NEED_SLOT, screen, canSend)
        }
        val confirm = edge.confirm || isRisky(map, edge)
        // 확인 단계의 말은 빠짐없이 해야 하므로 빈 값이 있으면 짚지 않는다.
        if (confirm && edge.say != null && fill(edge.say, words) == null) {
            return ConnectomeStep.Unresolved(ConnectomeStep.Reason.NEED_SLOT, screen, canSend)
        }
        // 확인 단계인데 할 말이 없거나 공백뿐이면 무엇을 누르는지 알릴 수 없으므로 짚지 않는다(석주님 #41 리뷰 ②).
        if (confirm && edge.say.isNullOrBlank()) {
            return ConnectomeStep.Unresolved(ConnectomeStep.Reason.NO_SAY, screen, canSend)
        }
        val readOut = if (session.homeReadOutDone) words.filterKeys { !it.startsWith(HOME_PREFIX) } else words
        return ConnectomeStep.Guide(
            screen = screen,
            edge = edge,
            say = edge.say?.let { say(it, readOut, dropKeys = session.homeReadOutDone) }.orEmpty(),
            highlight = selector != null,
            // 확인 단계는 important와 상관없이 말풍선을 유지한다.
            bubble = confirm || edge.important != false,
            confirm = confirm,
        )
    }

    private fun isRisky(map: Connectome, edge: Connectome.Edge): Boolean {
        val selector = edge.selector ?: return false
        val text = listOfNotNull(selector.string("text"), selector.string("text_has")).joinToString(" ")
        return map.riskRules.any { rule -> rule.textHas.any { it in text } }
    }

    private fun sensitive(screen: String?) =
        ConnectomeStep.Wait(screen, null, null, sendScreen = false, reason = ConnectomeStep.WaitReason.SENSITIVE)

    const val HOME_PREFIX = "home_"

    // Android ICU에서는 리터럴 중괄호를 양쪽 모두 이스케이프해야 한다.
    private val PLACEHOLDER = Regex("""\{([a-z_]+)\}""")

    /** 「{arrival}」 자리를 채운다. 하나라도 값이 없으면 null. */
    internal fun fill(text: String, values: Map<String, String>): String? {
        var missing = false
        val out = PLACEHOLDER.replace(text) { m -> values[m.groupValues[1]] ?: run { missing = true; "" } }
        return if (missing) null else out
    }

    /**
     * 안내 말을 채운다. 「 · 」로 나눈 조각 중 값이 없는 조각은 뺀다(읽지 못한 홈 값은 건너뛴다).
     * 조각이 다 빠진 문장은 문장째 뺀다. [dropKeys]이면 홈 값 문장은 이미 읽어 드렸으므로 뺀다.
     */
    internal fun say(text: String, values: Map<String, String>, dropKeys: Boolean = false): String =
        text.split(". ").mapNotNull { sentence ->
            if (dropKeys && "{$HOME_PREFIX" in sentence) return@mapNotNull null
            if (!PLACEHOLDER.containsMatchIn(sentence)) return@mapNotNull sentence
            sentence.split(" · ").mapNotNull { fill(it, values) }.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        }.joinToString(". ")
}
