package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.Connectome
import kr.co.lgcns.dotori.data.route.ConnectomeDecider
import kr.co.lgcns.dotori.data.route.ConnectomeStep
import kr.co.lgcns.dotori.data.route.GuideSession
import kr.co.lgcns.dotori.data.route.HomeField
import kr.co.lgcns.dotori.data.route.KorailDate
import kr.co.lgcns.dotori.data.route.KorailHome
import kr.co.lgcns.dotori.data.route.ScreenKind
import kr.co.lgcns.dotori.data.route.ScreenMatch
import kr.co.lgcns.dotori.data.route.ScreenMatcher
import kr.co.lgcns.dotori.data.route.ScreenStatus
import kr.co.lgcns.dotori.data.route.SensitiveScreen
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.data.route.protection
import kr.co.lgcns.dotori.data.route.string
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

/**
 * 연속 안내가 다음에 할 일. 새 명령이 나오면 앞 명령의 테두리 · 말풍선 · 음성은 버린다.
 * [Show]가 아닌 명령에서는 테두리를 그리지 않는다.
 */
internal sealed interface GuideTurn {

    /** 커넥톰의 길을 안내한다. 고르기(PICK_BY_USER)는 표시 쪽이 고를 수 있는 것마다 테두리를 그린다(화면 303). */
    data class Show(val step: ConnectomeStep.Guide, val bubble: Boolean, val firstStep: Boolean) : GuideTurn

    /** 되돌릴 수 없는 버튼 앞이다. 확인을 받기 전에는 테두리를 그리지 않는다. 확인 뒤 처리는 [ConfirmingGuide]가 한다. */
    data class Confirm(val step: ConnectomeStep.Guide) : GuideTurn

    /** 로딩 · 결제 · 민감 화면. [ConnectomeStep.Wait.sendScreen]이 false면 화면 정보를 보내지 않는다. */
    data class Wait(val step: ConnectomeStep.Wait) : GuideTurn

    /** 대상 앱 로그인을 사용자가 마치기를 기다린다. */
    data object WaitLogin : GuideTurn

    /** 홈 값을 못 읽었다. 화면을 한 번 더 읽어 [ContinuousGuide.onScreen]에 넣는다. */
    data object ReadAgain : GuideTurn

    /** 기기에서 정하지 못했다. [snapshotId] 화면을 서버에 한 번 묻는다. [reason]이 null이면 쓸 커넥톰이 없다. */
    data class AskServer(val snapshotId: String, val reason: ConnectomeStep.Reason?) : GuideTurn

    /** 안전하게 짚을 곳이 없다. 표시하지 않고 다음 화면을 기다린다. */
    data class Hold(val screen: String?, val reason: ConnectomeStep.Reason) : GuideTurn

    /** 할 일을 마쳤다. 안내는 여기서 끝난다. [progress]는 마지막 단계까지 찬 값이다. */
    data class Done(val screen: String, val progress: GuideProgress?) : GuideTurn
}

/**
 * 3.5.1.3 연속 안내. 같은 목표로 역 · 날짜 · 열차 · 좌석을 잇는다.
 *
 * - 길 고르기는 [ConnectomeDecider]가 하고, 여기서는 안내 한 번의 상태(지나온 화면 · 지금 칸 · 고르기 끝 · 읽어 드림 · 진척도)를 가진다.
 * - 정해진 순서를 강요하지 않는다. 화면이 들어올 때마다 목표와 지금 화면으로 다시 정한다.
 * - 이미 낸 명령과 같으면 null을 돌려준다. null이면 지금 표시를 그대로 둔다.
 * - 통신 · 표시 · 음성은 하지 않는다. 같은 스레드(메인)에서 부른다고 가정한다.
 */
internal class ContinuousGuide(
    private val today: () -> LocalDate = { LocalDate.now() },
    newRequestId: () -> String = { UUID.randomUUID().toString() },
    private val loadMap: () -> Connectome?,
) {

    private var session: GuideSession? = null
    private var map: Connectome? = null
    private var current: String? = null
    private var tappedHome: HomeField? = null
    private var shown = false
    private var last: Any? = null
    var waiting = false
        private set
    private var entryPlayed = false

    /** 표시 쪽에서 결제 진입 문구를 실제로 재생한 경우에만 알린다. */
    fun paymentEntryPlayed() {
        if (last == ("confirm" to "e10c-to-payment")) entryPlayed = true
    }

    enum class WaitAction { DONE, END }

    /** 대기 중 토리 메뉴(315). 메뉴를 열어도 안내나 추가 설명 요청을 만들지 않는다. */
    fun protectedMenu(): List<WaitAction>? = if (waiting) listOf(WaitAction.DONE, WaitAction.END) else null

    /** 승인 카드 상태에 화면을 넘기기 전에도 같은 지도와 기기 단서를 확인한다. */
    fun isProtected(elements: List<UiText>): Boolean {
        if (SensitiveScreen.isSensitive(elements)) return true
        val source = map ?: return false
        val match = ScreenMatcher.identify(source, elements.filterNot { it.editable })
        return match == ScreenMatch.Protected ||
            match is ScreenMatch.Found && source.screen(match.key)?.protection()?.blocked == true
    }
    private var returning = false
    private val scroll = ServerScroll(newRequestId)

    /** 스크롤 지시를 받았을 때의 화면. */
    private var scrollScreen: String? = null

    /** 스크롤 뒤 `next`를 이미 만든 새 화면. 같은 화면의 [GuideTurn.AskServer]를 한 번 뺀다. */
    private var scrolledTo: String? = null

    /** 지금 화면에 앞 화면에서 커넥톰의 길로 이어서 왔는지. */
    private var followed = false

    /** 지금 달력 머리의 연 · 월. 달력이 아니거나 못 읽으면 null이다. */
    private var month: YearMonth? = null

    /** 방금 읽은 화면이 [current]인지. 모르는 화면 · 로딩 · 민감 화면이 떠 있으면 false이고, 그때 누른 것은 [current]에서 누른 것이 아니다. */
    private var onCurrent = false

    /** 결제 버튼을 누른 뒤 아직 취소하지 않았는지. 카드사 화면을 거친 이번 결제와 이전 승차권을 나누는 근거다. */
    private var payPressed = false

    /** 지금 위치([current])를 떠나 등록되지 않은 화면이나 로그인 · 인증 화면을 봤는지. */
    private var strayed = false

    val isGuiding: Boolean get() = session != null

    /** 안내 중인 목표. 표시용 날짜 값은 뺀다. */
    val goal: GuideGoalValues? get() = session?.let { s -> GuideGoalValues(s.feature, s.slots.filterKeys { !it.startsWith("date_") }) }

    /** 방금 읽은 화면이 등록된 일반 화면이면 그 이름. 결제 · 로그인 · 로딩 · 모르는 화면이면 null이다. */
    val normalScreen: String? get() = screen?.takeIf { map?.screen(it)?.sensitiveKind == null }

    /** 방금 읽은 화면의 이름. 하나로 못 정했거나 로딩 · 민감 화면이면 null이다. */
    var screen: String? = null
        private set

    /**
     * 방금 읽은 화면이 화면 정보를 보내면 안 되는 곳(로그인 · 비밀번호 · 결제)이면 그 기다리기 명령. 로딩과 일반 화면이면 null이다.
     * 같은 명령을 또 내지 않는 [onScreen]과 달리 화면마다 다시 정한다.
     */
    var sensitiveWait: GuideTurn? = null
        private set

    /** 전체 단계를 모르거나 안내 중이 아니면 null이다. null이면 바를 숨긴다. */
    var progress: GuideProgress? = null
        private set

    /**
     * 이번 안내에서 홈에서 읽은 값(실제 화면 글자). 목표 값이 아니라 화면에서 본 것이고, 열차 · 자리처럼 뒤에서 고른 것은 없다.
     * 홈을 볼 때마다 새로 읽는다. 못 읽은 칸은 옛 값을 남기지 않고 뺀다. 313 카드의 구간 · 날짜 · 인원에 쓴다(3.5.3.2).
     */
    var homeValues: Map<HomeField, String> = emptyMap()
        private set

    /** 안내를 시작한다. [slots]는 서버가 준 목표 값이다(date는 2026-12-24 형식). 이미 안내 중이면 false이고 아무것도 바꾸지 않는다(안내 중 새 요청은 받지 않는다). */
    fun start(feature: String, slots: Map<String, String>): Boolean {
        if (isGuiding || feature.isBlank()) return false
        map = loadMap()
        session = GuideSession(feature, KorailDate.fill(slots, today()))
        progress = map?.feature(feature)?.route?.takeIf { it.isNotEmpty() }?.let { GuideProgress(it.size) }
        return true
    }

    /** 끝내기 · 취소 · 닫기. 뒤에 들어온 화면이나 누름에는 아무 명령도 내지 않는다. */
    fun stop() {
        waiting = false
        entryPlayed = false
        session = null
        map = null
        progress = null
        current = null
        tappedHome = null
        shown = false
        last = null
        followed = false
        month = null
        onCurrent = false
        returning = false
        screen = null
        sensitiveWait = null
        homeValues = emptyMap()
        payPressed = false
        strayed = false
        scroll.clear()
        scrollScreen = null
        scrolledTo = null
    }

    /**
     * 안내 중에 목표 값을 고친다. [changes]에 있는 값만 바꾸고 나머지는 그대로 둔다. 바뀐 값이 없으면 false다.
     * 자리(seat)만 바꾸면 지금 화면에서 다시 고르고, 나머지는 홈의 그 칸부터 다시 안내한다.
     */
    fun changeGoal(changes: Map<String, String>): Boolean {
        if (waiting) return false
        val session = session ?: return false
        val changed = changes.filter { (key, value) -> value.isNotBlank() && session.slots[key] != value }
        if (changed.isEmpty()) return false
        // 날짜 표시값(date_say 등)은 새 날짜로 다시 만든다.
        val kept = if ("date" in changed) session.slots.filterKeys { !it.startsWith("date") } else session.slots
        this.session = session.copy(
            slots = KorailDate.fill(kept + changed - SEAT, today()),
            pickDone = false,
            homeReread = false,
            // 바꾼 값이 홈과 다르면 모르고 지나가지 않게 조회 전에 다시 읽어 드린다.
            homeReadOutDone = false,
            // 출발역은 말한 값이 있으면 도착역처럼 홈과 비교하므로 넣지 않는다(3.5.1.3).
            toPick = session.toPick + HomeField.entries.filter { it.slot == null && it != HomeField.DEPARTURE && it.spokenSlot in changed },
        )
        // 고친 칸만 홈에서 본 값을 버린다. 나머지 구간 · 인원은 그대로 맞다.
        homeValues = homeValues.filterKeys { it.spokenSlot !in changed }
        if (changed.keys != setOf(SEAT)) returning = map?.let { homeOf(it, session) } != current
        last = null
        return true
    }

    /** 안내를 잠시 멈췄다(503). 목표는 남기고, 지금 화면에서 이어진다고 볼 근거를 모두 지운다. */
    fun leave() {
        waiting = false
        entryPlayed = false
        current = null
        screen = null
        sensitiveWait = null
        onCurrent = false
        followed = false
        tappedHome = null
        month = null
        last = null
        payPressed = false
        strayed = false
        scroll.cancel()
        scrollScreen = null
        scrolledTo = null
        forgetPick()
    }

    /** 같은 명령이라도 다음 화면에서 한 번 더 낸다. */
    fun repeatLast() {
        // 편집 중 보류된 로그인 대기는 다시 표시할 수 있다. 결제 문구는 반복하지 않는다.
        if (entryPlayed || waiting && (last as? ConnectomeStep.Wait)?.edge != null) return
        last = null
    }

    /**
     * 서버가 화면을 넘기라고 했다(GuideAction.Scroll). 번호는 그 응답의 것이다. true일 때만 넘긴다.
     * false면 이미 받은 지시거나, 목록 끝이라고 알린 화면이거나, 안내 중이 아니다.
     */
    fun onScrollOrder(snapshotId: String, requestId: String): Boolean {
        if (!isGuiding || !scroll.order(snapshotId, requestId)) return false
        scrollScreen = current
        return true
    }

    /**
     * 넘긴 결과. [orderedSnapshotId]는 지시받은 화면 번호다. 돌려준 요청을 한 번 보낸다. null이면 보내지 않는다.
     * 앱 자체 스크롤은 지시가 없으므로 늘 null이다.
     */
    fun onScrolled(orderedSnapshotId: String, result: ScrollResult): ScrollRequest? {
        if (!isGuiding) return null
        val request = scroll.result(orderedSnapshotId, result) ?: return null
        if (request.snapshotId == orderedSnapshotId) return request
        // 새 화면을 먼저 읽어 이미 서버에 묻기로 했으면 같은 화면을 두 번 묻지 않는다.
        if ((last as? GuideTurn.AskServer)?.snapshotId == request.snapshotId) return null
        scrolledTo = request.snapshotId
        return request
    }

    /** 넘기는 중에 사용자가 멈췄다. 안내는 이어지지만 이 스크롤의 결과로는 보내지 않는다. */
    fun cancelScroll() = scroll.cancel()

    /** 사용자가 누른 버튼으로 역, 날짜, 결제 진행 여부를 기록한다. 다음 화면은 [onScreen]으로 받는다. */
    fun onTap(button: UiText) {
        if (button.editable) return
        val session = session ?: return
        val map = map ?: return
        // 카드사에서 취소하면 결제 화면을 다시 읽기 전에 이전 승차권을 열어도 완료로 보지 않는다.
        if (payPressed && strayed && CANCEL_PAYMENT_BUTTON.matches(button.text)) payPressed = false
        val screen = current?.takeIf { onCurrent }
        if (screen != null && map.screen(screen)?.sensitiveKind == PAYMENT && PAY_BUTTON.matches(button.text)) {
            payPressed = true
        }
        if (waiting) return
        // 열차 목록에서 날짜를 넘기면 홈에서 본 날짜는 더는 맞지 않는다. 나머지 값은 그대로 둔다.
        if (map.packageName == KorailHome.PACKAGE && DAY_MOVES.any { it in button.text }) homeValues = homeValues - HomeField.DATE
        if (screen == null) return
        val edges = map.usableEdges(screen, session.feature)
        if (map.packageName == KorailHome.PACKAGE && screen == homeOf(map, session)) {
            tappedHome = KorailHome.fieldEdges(edges).entries.singleOrNull { (field, edge) ->
                val not = edge.selector?.string("text_not_has")
                field.label in button.text && (not == null || not !in button.text)
            }?.key
            return
        }
        // 달력에서 목표 날짜를 누르면 고른 것이다. 다른 날짜를 누르면 다시 고르게 한다. 시간대 버튼은 상관없다.
        // 칸에는 연도가 없어 달력 머리의 연 · 월까지 맞아야 한다.
        val goal = KorailDate.goal(session.slots) ?: return
        if (KorailDate.isCalendar(edges)) {
            KorailDate.sameCell(button.text, goal)?.let { this.session = session.copy(pickDone = it && month == YearMonth.from(goal)) }
        }
    }

    /**
     * 직접 고르기(인원 · 좌석)를 마쳤는지. 고르기를 풀면 false로 알린다.
     * 무엇을 눌렀는지만으로는 알 수 없어(순방향 · 다음 호차 등) 화면을 읽는 쪽이 「예매」가 켜졌는지 등으로 정해 알린다.
     */
    fun onPicked(done: Boolean = true) {
        if (waiting || current == null || !onCurrent) return
        session = session?.copy(pickDone = done)
    }

    /**
     * 화면을 읽었다. [snapshotId]는 새 화면마다 바뀌는 번호다.
     * 새로 할 일이 있으면 명령을, 이미 낸 명령과 같거나 안내 중이 아니면 null을 돌려준다.
     */
    fun onScreen(
        snapshotId: String, elements: List<UiText>, login: LoginFacts = LoginFacts.UNKNOWN,
        soundEnabled: Boolean = true,
    ): GuideTurn? {
        if (!isGuiding) return null
        screen = null
        val labels = elements.filterNot { it.editable }
        val next = decide(snapshotId, labels, login, SensitiveScreen.isSensitive(elements))
        // 넘기는 사이 다른 화면 · 로그인 · 결제로 갔다. 앞 화면의 스크롤 결과는 쓰지 않는다.
        if (scroll.isWaiting && (current != scrollScreen || next is GuideTurn.Wait || next == GuideTurn.WaitLogin)) scroll.cancel()
        val turn = if (next.isSensitive) {
            val speak = soundEnabled && !waiting && !entryPlayed
            waiting = true
            entryPlayed = false
            if (!speak && next is GuideTurn.Wait) GuideTurn.Wait(next.step.copy(say = null)) else next
        } else {
            if (waiting && (next is GuideTurn.Wait || next is GuideTurn.AskServer && screen == null)) return null
            waiting = false
            if (next !is GuideTurn.Confirm || next.step.edge.id != "e10c-to-payment") entryPlayed = false
            next
        }
        sensitiveWait = turn.takeIf { it.isSensitive }
        // 말이나 첫 단계 표시만 다른 것은 같은 명령이다. 화면을 떠났다 오면 사이에 다른 명령이 있어 다시 낸다.
        val key: Any = when (turn) {
            // 달을 넘기면 화면이 바뀐 것이다. 더 넘겨야 하면 같은 길이라도 다시 낸다.
            is GuideTurn.Show -> Triple("show", turn.step.edge.id, KorailDate.shownMonth(labels).takeIf { turn.step.edge.repeatUntil != null })
            is GuideTurn.Wait -> turn.step.copy(say = null)
            is GuideTurn.Confirm -> "confirm" to turn.step.edge.id
            else -> turn
        }
        if (key == last) return null
        last = key
        if (turn is GuideTurn.AskServer && turn.snapshotId == scrolledTo) {
            scrolledTo = null
            return null
        }
        when (turn) {
            is GuideTurn.Show, is GuideTurn.Confirm -> shown = true
            GuideTurn.ReadAgain -> session = session?.copy(homeReread = true)
            is GuideTurn.Done -> stop()
            else -> Unit
        }
        return turn
    }

    private val GuideTurn.isSensitive: Boolean
        get() = this == GuideTurn.WaitLogin || this is GuideTurn.Wait && (!step.sendScreen || step.reason == ConnectomeStep.WaitReason.SENSITIVE)

    private fun decide(snapshotId: String, elements: List<UiText>, login: LoginFacts, blocked: Boolean): GuideTurn {
        val feature = requireNotNull(session).feature
        onCurrent = false
        val match = map?.let { ScreenMatcher.identify(it, elements) }
        val protectedKey = (match as? ScreenMatch.Found)?.key?.takeIf { map?.screen(it)?.protection()?.blocked == true }
        if (blocked || protectedKey != null) {
            // 결제 화면에 비밀번호 칸이 있으면 여기서 걸린다. 결제를 거쳤다는 것만 기억하고 보내지 않는다.
            if (protectedKey != null) {
                val source = requireNotNull(map)
                enter(source, protectedKey, elements)
                val step = ConnectomeDecider.decideOn(source, requireNotNull(session), protectedKey, emptyList())
                if (step is ConnectomeStep.Wait && !step.sendScreen) return GuideTurn.Wait(step)
            }
            if (!onCurrent) {
                strayed = true
                forgetPick()
            }
            return GuideTurn.Wait(ConnectomeStep.Wait(null, null, null, false, ConnectomeStep.WaitReason.SENSITIVE))
        }
        if (match != ScreenMatch.Protected && LoginGate.mustWait(login)) {
            strayed = true
            forgetPick()
            return GuideTurn.WaitLogin
        }
        val map = map ?: return GuideTurn.AskServer(snapshotId, null)
        val screen = when (match) {
            null -> return GuideTurn.AskServer(snapshotId, null)
            ScreenMatch.Protected -> {
                strayed = true
                forgetPick()
                return GuideTurn.Wait(ConnectomeStep.Wait(null, null, null, false, ConnectomeStep.WaitReason.SENSITIVE))
            }
            is ScreenMatch.Found -> match.key
            is ScreenMatch.Ambiguous -> nearby(map, match.keys) ?: run {
                if (waiting && match.keys.any { map.screen(it)?.protection()?.blocked == true }) {
                    return GuideTurn.Wait(ConnectomeStep.Wait(null, null, null, false, ConnectomeStep.WaitReason.SENSITIVE))
                }
                // 어느 화면인지는 몰라도 앞 화면은 떠난 것이다. 결제에서 이어 온 것이나 고른 상태를 남기지 않는다.
                current = null
                return GuideTurn.AskServer(snapshotId, ConnectomeStep.Reason.AMBIGUOUS)
            }
            ScreenMatch.None -> {
                // 결제 중 카드사 화면일 수 있어 지금 위치는 남기고, 고른 상태만 지운다.
                forgetPick()
                strayed = true
                return GuideTurn.AskServer(snapshotId, ConnectomeStep.Reason.UNREGISTERED)
            }
        }
        // 로딩은 지나가는 화면이다. 지금 위치와 고른 상태를 바꾸지 않는다.
        if (!isLoading(map, feature, screen)) {
            enter(map, screen, elements)
            this.screen = screen
        }
        val session = checkPickedDate(map, screen, elements)
        val step = ConnectomeDecider.decideOn(map, session, screen, elements)
        // 결제 · 로딩에서 기다리기와 공지 닫기(공통 길)는 그대로 둔다. 결제 화면은 서버에 보내지 않는다.
        if (returning && (step is ConnectomeStep.Guide && step.edge.feature != null || step is ConnectomeStep.Unresolved && step.sendScreen)) {
            return GuideTurn.AskServer(snapshotId, ConnectomeStep.Reason.GOAL_CHANGED)
        }
        return when (step) {
            is ConnectomeStep.Guide -> if (step.confirm) GuideTurn.Confirm(step) else show(step)
            is ConnectomeStep.Wait -> GuideTurn.Wait(step)
            is ConnectomeStep.Done ->
                if (followed) GuideTurn.Done(step.screen, progress?.copy(done = true)) else GuideTurn.Hold(step.screen, ConnectomeStep.Reason.NO_NEXT)
            is ConnectomeStep.Unresolved -> unresolved(snapshotId, step)
        }
    }

    /** 고르던 화면을 떠났다. 돌아왔을 때 선택이 남아 있는지 알 수 없어 다시 고르게 한다. 로딩은 떠난 것으로 보지 않는다. */
    private fun forgetPick() {
        session = session?.copy(pickDone = false)
    }

    /**
     * 달력에서 고른 날짜가 아직 맞는지 화면마다 다시 본다. 목표와 다른 달로 넘어갔으면 고른 상태를 지워 돌아와도 다시 고르게 한다.
     * 머리를 못 읽은 화면에서는 고른 것으로 보지 않되 지우지는 않는다. 판단에 쓸 세션을 돌려준다.
     */
    private fun checkPickedDate(map: Connectome, screen: String, elements: List<UiText>): GuideSession {
        val now = requireNotNull(session)
        val goal = KorailDate.goal(now.slots)
        if (goal == null || !KorailDate.isCalendar(map.usableEdges(screen, now.feature))) {
            month = null
            return now
        }
        month = KorailDate.shownMonth(elements)
        if (month == YearMonth.from(goal)) {
            // 코레일톡이 날짜 터치를 전달하지 않아도 선택 결과가 보이면 화면에 맞춘다.
            val picked = KorailDate.selectedDayMatches(elements, goal) ?: return now
            return now.copy(pickDone = picked).also { session = it }
        }
        return now.copy(pickDone = false).also { if (month != null) session = it }
    }

    /**
     * 점수가 비긴 화면 중 바로 다음 화면을 먼저, 없으면 가장 최근에 지나온 화면(지금 화면 포함)을 고른다.
     * 다음 화면이 둘 이상이거나 지나온 적도 없으면 정하지 않는다.
     * 열차 시트처럼 위에 뜬 화면은 뒤의 목록 글자도 같이 읽혀 비기기 때문이다.
     */
    private fun nearby(map: Connectome, keys: List<String>): String? {
        if (keys.any { map.screen(it)?.protection()?.blocked == true }) return null
        val session = requireNotNull(session)
        val next = current?.let { here -> map.usableEdges(here, session.feature).map { it.to }.toSet() - here }.orEmpty()
        val ahead = keys.filter { it in next }
        return if (ahead.isEmpty()) session.seen.lastOrNull { it in keys } else ahead.singleOrNull()
    }

    private fun isLoading(map: Connectome, feature: String, screen: String): Boolean =
        map.screen(screen)?.sensitiveKind == null &&
            map.usableEdges(screen, feature).let { edges -> edges.isNotEmpty() && edges.all { it.action == "WAIT" } }

    private fun enter(map: Connectome, screen: String, elements: List<UiText>) {
        onCurrent = true
        var next = requireNotNull(session)
        val home = homeOf(map, next)
        if (screen != current) {
            if (screen == home) tappedHome = null
            followed = current?.let { from ->
                // 결제 화면 뒤에 모르는 화면을 거쳤으면 결제 버튼을 누른 때만 이어 온 것이다. 아니면 이전 승차권일 수 있다.
                val paying = map.screen(from)?.sensitiveKind != PAYMENT || !strayed || payPressed
                paying && map.usableEdges(from, next.feature).any { it.to == screen }
            } == true
            next = next.copy(seen = next.seen + screen, pickDone = false, homeReread = false)
            current = screen
            payPressed = false
        } else if (strayed) {
            // 결제를 그만두고 결제 화면으로 돌아왔다. 다시 눌러야 결제한 것이다.
            payPressed = false
        }
        strayed = false
        if (map.packageName == KorailHome.PACKAGE && screen == home) {
            val read = KorailHome.read(KorailHome.fieldEdges(map.usableEdges(screen, next.feature)), elements)
            homeValues = read.entries.mapNotNull { (field, value) -> value?.let { field to it } }.toMap()
        }
        if (map.packageName == KorailHome.PACKAGE && screen == KorailHome.stationScreen(map, next.feature)) {
            next = next.copy(homeItem = stationItem(elements))
        }
        if (screen == home) returning = false
        next = next.copy(toPick = next.toPick - opened(map, next, screen))
        session = next
        // 결제에서 이어서 오지 않은 승차권 화면(이전 승차권)은 순번을 올리지 않는다. 예매하다 홈이나 목록으로 나갔다 연 것도 같다.
        val feature = map.feature(next.feature) ?: return
        val done = ScreenStatus.classify(map, next.feature, screen, next.seen) == ScreenKind.DONE && followed
        if (screen != feature.done?.screen || done) progress = progress?.at(feature.route, screen)
    }

    /** 지금 화면이 고르는 화면인 홈 칸. 역 고르기 화면은 [GuideSession.homeItem]으로 나눈다. */
    private fun opened(map: Connectome, session: GuideSession, screen: String): Set<HomeField> {
        val home = homeOf(map, session) ?: return emptySet()
        val fields = KorailHome.fieldEdges(map.usableEdges(home, session.feature)).filterValues { it.to == screen }.keys
        return if (screen == KorailHome.stationScreen(map, session.feature)) fields.filter { it == session.homeItem }.toSet() else fields
    }

    /** 제목이 하나만 보이면 제목으로, 아니면 홈에서 누른 칸으로 정한다. 둘 다 모르면 짐작하지 않는다. */
    private fun stationItem(elements: List<UiText>): HomeField? =
        listOf(HomeField.DEPARTURE, HomeField.ARRIVAL)
            .filter { field -> elements.any { "${field.label} 선택" in it.text } }
            .singleOrNull()
            ?: tappedHome?.takeIf { it == HomeField.DEPARTURE || it == HomeField.ARRIVAL }

    private fun homeOf(map: Connectome, session: GuideSession) = map.feature(session.feature)?.route?.firstOrNull()

    /** 말풍선은 첫 단계, 직접 고르기 · 입력, 밀기에서 important와 상관없이 유지한다([GuideEngine]과 같은 규칙). */
    private fun show(step: ConnectomeStep.Guide): GuideTurn.Show {
        val first = !shown
        val keep = first || step.edge.action in setOf("PICK_BY_USER", "INPUT", "SCROLL")
        // 읽어 드렸으면 이번 안내에서 다시 읽지 않는다.
        if (readsHome(step)) session = session?.copy(homeReadOutDone = true)
        return GuideTurn.Show(withoutEmptyReadOut(step), bubble = step.bubble || keep, firstStep = first)
    }

    private fun unresolved(snapshotId: String, step: ConnectomeStep.Unresolved): GuideTurn = when {
        !step.sendScreen -> GuideTurn.Hold(step.screen, step.reason)
        step.reason == ConnectomeStep.Reason.REREAD_HOME -> GuideTurn.ReadAgain
        step.reason == ConnectomeStep.Reason.ASK_HOME || step.reason == ConnectomeStep.Reason.DATE_NOT_FOUND -> GuideTurn.AskServer(snapshotId, step.reason)
        else -> GuideTurn.Hold(step.screen, step.reason)
    }

    /** 조회 전 출발역 · 인원 · 좌석 중 하나라도 실제로 읽어 주는 말인지. */
    private fun readsHome(step: ConnectomeStep.Guide): Boolean {
        val say = step.edge.say?.takeIf { HOME_VALUE in it } ?: return false
        return step.say != ConnectomeDecider.say(say, requireNotNull(session).slots)
    }

    /** 읽어 줄 값이 없으면 「바꾸시려면 그 칸을」이 가리킬 칸이 없다. 「맞으면 '열차 조회'를 누르세요」만 말한다(12/22 결정). */
    private fun withoutEmptyReadOut(step: ConnectomeStep.Guide): ConnectomeStep.Guide =
        if (HOME_VALUE in step.edge.say.orEmpty() && !readsHome(step)) step.copy(say = step.say.replace(CHANGE_CLAUSE, "")) else step

    private companion object {
        const val SEAT = "seat"
        const val PAYMENT = "PAYMENT"

        /** 버튼 글자 전체가 「59,800원 결제」 · 「결제하기」 · 「결제」일 때만이다. 「59,800원 결제 취소」 · 「결제 내역」 · 「결제 동의」는 아니다. 끝의 「, 버튼」은 접근성 글자라 뺀다. */
        val PAY_BUTTON = Regex("""\s*([0-9][0-9,]*\s*원\s*)?결제(하기)?(,?\s*버튼)?\s*""")
        val CANCEL_PAYMENT_BUTTON = Regex("""\s*(결제\s*)?취소(,?\s*버튼)?\s*""")
        val DAY_MOVES = listOf("이전날", "다음날")
        const val HOME_VALUE = "{${ConnectomeDecider.HOME_PREFIX}"
        const val CHANGE_CLAUSE = "바꾸시려면 그 칸을 누르고, "
    }
}
