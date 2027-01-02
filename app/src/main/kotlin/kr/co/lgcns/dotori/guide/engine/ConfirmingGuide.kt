package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.Connectome
import kr.co.lgcns.dotori.data.route.ConnectomeDecider
import kr.co.lgcns.dotori.data.route.HomeField
import kr.co.lgcns.dotori.data.route.KorailDate
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.response.C1Confirm
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.InterpretedResponse
import kr.co.lgcns.dotori.guide.response.TapPolicy

/** 313 카드의 여정. 화면이나 말에서 읽지 못한 값은 null이다. */
internal data class Journey(
    val departure: String?,
    val arrival: String?,
    val date: String?,
    val time: String?,
    val seat: String?,
    val passengers: String?,
) {
    /** 카드의 세 줄(APP-06-13). 줄에 들어갈 값이 하나라도 없으면 그 줄은 null이다. 예: 「서울 → 대전」 */
    val section: String? get() = line(departure, arrival, " → ")

    /** 예: 「12월 17일(목) 15:45」 */
    val dateTime: String? get() = line(date, time, " ")

    /** 예: 「18호차 6C, 어른 1명」 */
    val seatAndPassengers: String? get() = line(seat, passengers, ", ")

    /** 세 줄이 다 있어야 「네, 맞아요」 카드다. 카드와 처리기가 같은 기준을 쓴다. */
    val isComplete: Boolean get() = section != null && dateTime != null && seatAndPassengers != null

    /** 못 읽은 구간 · 날짜 · 인원만 홈에서 본 값으로 채운다. 화면에서 읽은 실제 선택이 먼저다. 시각과 자리는 홈에 없어 채우지 않는다. */
    fun withHome(home: Map<HomeField, String>): Journey = copy(
        departure = departure.orHome(home[HomeField.DEPARTURE]),
        arrival = arrival.orHome(home[HomeField.ARRIVAL]),
        date = date.orHome(home[HomeField.DATE]?.let(KorailDate::cardDay)),
        passengers = passengers.orHome(home[HomeField.PASSENGERS]),
    )

    private fun String?.orHome(value: String?): String? = if (isNullOrBlank()) value else this

    private fun line(first: String?, second: String?, between: String): String? =
        if (first.isNullOrBlank() || second.isNullOrBlank()) null else first + between + second
}

/** 313 카드의 버튼. 204의 확인과 섞지 않는다. */
internal enum class ConfirmChoice {
    /** 「네, 맞아요」. 여정을 읽은 카드에만 있다. */
    APPROVE,

    /** 「확인했어요」. 여정을 읽지 못한 직접 확인 카드에만 있다. */
    CHECKED,

    /** 「수정하기」. 말로 한 「아니요」도 여기로 온다. */
    EDIT,
}

/** 313에서 말로 한 답. 문장 전체가 네 · 아니요일 때만 정한다. 「네 아니요」나 다른 말이 섞이면 null이고 카드를 그대로 둔다. */
internal enum class SpokenAnswer {
    YES,
    NO;

    companion object {
        // 서버의 204 확인과 같은 말이다. 「어」는 머뭇거리는 소리일 수 있어 되돌릴 수 없는 버튼 앞에서는 받지 않는다.
        private val YES_WORDS = setOf(
            "네", "예", "응", "그래", "그래요", "맞아", "맞아요", "네맞아요", "맞습니다", "좋아", "좋아요", "네네", "네좋아요",
        )
        private val NO_WORDS = setOf("아니", "아니요", "아니오", "아뇨", "아니에요", "틀려", "틀려요", "틀렸어요")
        private val MARKS = Regex("[\\s.,!?~…]")

        fun of(text: String): SpokenAnswer? = when (text.replace(MARKS, "")) {
            in YES_WORDS -> YES
            in NO_WORDS -> NO
            else -> null
        }
    }
}

/** 확인 때문에 서버에 보낼 `guideNext`의 값. 화면과 목표는 보내는 쪽이 [snapshotId]의 것을 붙인다. */
internal data class ConfirmRequest(
    val snapshotId: String,
    val requestId: String,
    val stuck: String = "NONE",
    val confirmId: String? = null,
    val answer: String? = null,
)

/** 확인 처리기가 시키는 일. 차례대로 실행한다. */
internal sealed interface ConfirmCommand {

    /** 확인과 상관없는 안내 명령이다. 그대로 실행한다. [GuideTurn.Confirm]은 여기로 나오지 않는다. */
    data class Guide(val turn: GuideTurn) : ConfirmCommand

    data class Send(val request: ConfirmRequest) : ConfirmCommand

    /** 313 카드. [direct]면 「내용을 직접 봐 주세요」 카드다. [journey]의 못 읽은 줄은 null이다. 테두리는 그리지 않는다. */
    data class ShowCard(val confirm: C1Confirm, val journey: Journey, val direct: Boolean) : ConfirmCommand

    /** 카드, 테두리, 말풍선, 음성을 지운다. */
    data object Clear : ConfirmCommand

    /** 화면을 다시 읽어 새 snapshotId로 [ConfirmingGuide.onScreen]에 넣는다. */
    data object ReadScreen : ConfirmCommand

    /** 「무엇을 바꿀까요?」라고 묻고 듣는다. */
    data object AskWhatToChange : ConfirmCommand

    /** 서버가 허락했다. [target]만 한 번 짚는다. 누르는 것은 사용자다. */
    data class Highlight(val target: C1Target, val snapshotId: String, val say: String?, val sub: String?) : ConfirmCommand

    /** [retryAfterMs] 뒤 [requestId]로 [ConfirmingGuide.askWaiting]을 부른다. */
    data class Wait(val requestId: String, val retryAfterMs: Long, val say: String?) : ConfirmCommand

    /** 확인 대신 온 응답(모름 · 멈춤 등). 표시 쪽이 알리고, 버튼은 짚지 않는다. */
    data class Other(val action: GuideAction) : ConfirmCommand

    /** 허락 없이 짚으라는 응답이다. 짚지 않는다. */
    data object Refused : ConfirmCommand
}

/**
 * 3.5.3.2 되돌릴 수 없는 버튼(예매) 앞의 확인. [ContinuousGuide]를 감싸 화면은 이쪽으로만 받는다.
 *
 * 순서: 확인할 버튼 → 서버에 묻기 → 카드(313) → 「네」 → 화면 다시 읽기 → 새 번호로 대답 → 허락이 오면 한 번 짚기.
 *
 * - 카드를 띄운 것, 204에서 받은 확인, 커넥톰에서 찾은 것은 허락이 아니다. CONFIRM_THEN_GUIDE와 대답한 confirmId가 맞아야 짚는다.
 * - 카드를 띄운 뒤 여정이 달라지면 그 카드와 그 카드로 받은 허락은 버리고 새로 확인한다. 화면 번호가 그대로여도 같다.
 * - 요청 번호와 화면 번호가 지금 기다리는 것과 다른 응답은 버린다.
 * - 통신 · 표시 · 음성은 하지 않는다. 같은 스레드(메인)에서 부른다고 가정한다.
 *
 * @param journey 지금 화면에서 읽은 실제 여정. 모르면 null. 못 읽은 구간 · 날짜 · 인원은 [ContinuousGuide.homeValues]로 채운다. [onScreen]을 부르기 전에 그 화면의 값으로 바꿔 둔다.
 * @param newRequestId 부를 때마다 새 번호를 준다.
 */
internal class ConfirmingGuide(
    private val guide: ContinuousGuide,
    private val journey: () -> Journey?,
    private val newRequestId: () -> String,
) {
    /** 카드를 띄울 때 본 것. 여정을 다 읽지 못했으면 [texts]로 달라졌는지 본다. */
    private data class Basis(val journey: Journey, val texts: List<UiText>)

    /** 화면을 다시 읽은 뒤 보낼 「아니요」. [screen]은 카드를 띄운 화면이다. */
    private data class OwedNo(val confirmId: String, val oldSnapshotId: String, val screen: String?)

    private enum class Decline { EDITING, RESUME }

    private sealed interface State {
        /** 확인할 버튼 앞이 아니다. */
        data object Idle : State

        /** 응답을 기다린다. [approved]는 이번에 「네」라고 한 confirmId, [basis]는 그 카드 때 본 것, [waiting]은 이 요청의 WAIT를 이미 받았는지다. */
        data class Asking(
            val request: ConfirmRequest,
            val approved: String?,
            val basis: Basis? = null,
            val waiting: Boolean = false,
            val decline: Decline? = null,
        ) : State

        data class Card(val confirmId: String, val snapshotId: String, val basis: Basis) : State {
            val direct: Boolean get() = !basis.journey.isComplete
        }

        /** 「네」를 들었고 새 화면을 기다린다. */
        data class Rereading(val confirmId: String, val oldSnapshotId: String, val basis: Basis) : State

        /** 바꿀 값을 듣는다. */
        data object Editing : State

        data class Highlighted(val snapshotId: String, val basis: Basis?) : State

        /** 사용자가 버튼을 눌렀다. 다음 화면까지 다시 짚지 않는다. */
        data object Tapped : State

        /** 서버가 짚을 곳을 주지 않았다. [retryOnNewScreen]이 false면 다른 단계로 가거나 사용자가 다시 물을 때까지 묻지 않는다. */
        data class Held(val snapshotId: String, val retryOnNewScreen: Boolean) : State
    }

    private var state: State = State.Idle
    private var edge: Connectome.Edge? = null
    private var userAsked = false
    private var texts: List<UiText> = emptyList()
    private var confirmScreen: String? = null
    private var owedNo: OwedNo? = null
    private val editing: Boolean
        get() = state == State.Editing || (state as? State.Asking)?.decline == Decline.EDITING

    /** 응답을 못 받은 요청. 끊김 · 429 · 503 뒤에는 이 값을 그대로(같은 requestId로) 다시 보낸다. */
    val pending: ConfirmRequest? get() = (state as? State.Asking)?.request

    fun invalidateScreen() {
        owedNo = null
        if (editing) {
            state = State.Editing
        } else if (state != State.Idle && state != State.Tapped) {
            reset()
            guide.repeatLast()
        }
    }

    fun onScreen(snapshotId: String, elements: List<UiText>, login: LoginFacts = LoginFacts.UNKNOWN): List<ConfirmCommand> {
        if (!guide.isGuiding) return emptyList()
        val turn = guide.onScreen(snapshotId, elements, login)
        texts = elements
        sendOwedNo(snapshotId)?.let { return it }
        val asking = state as? State.Asking
        val decline = asking?.decline
        if (asking != null && decline != null) {
            if (snapshotId == asking.request.snapshotId && guide.screen == confirmScreen &&
                asking.basis?.let(::isChanged) == false) {
                if (turn != null) guide.repeatLast()
                return emptyList()
            }
            state = if (decline == Decline.EDITING) State.Editing else State.Idle
        }
        if (state == State.Editing) {
            // 듣는 사이 지나간 명령은 답을 들은 뒤 다시 낸다.
            if (turn != null) guide.repeatLast()
            return if (decline == null) emptyList() else listOf(ConfirmCommand.Clear)
        }
        if (turn is GuideTurn.Confirm) {
            edge = turn.step.edge
            confirmScreen = guide.screen
            // 자리 고르기처럼 앞 단계의 테두리와 말도 지우고 묻는다.
            return listOf(ConfirmCommand.Clear) + ask(snapshotId)
        }
        if (turn != null) {
            val clear = clearIfShown()
            reset()
            return clear + ConfirmCommand.Guide(turn)
        }
        return when (val now = state) {
            is State.Rereading -> when {
                snapshotId == now.oldSnapshotId -> emptyList()
                isChanged(now.basis) -> ask(snapshotId)
                else -> answer(snapshotId, now)
            }
            // 같은 단계라도 화면이 새로 읽혔으면 앞 화면의 요청과 허락은 쓰지 않는다. 처음부터 다시 확인한다.
            is State.Asking -> when {
                snapshotId != now.request.snapshotId -> ask(snapshotId)
                now.basis != null && isChanged(now.basis) -> readForNewCard(snapshotId)
                else -> emptyList()
            }
            is State.Highlighted -> when {
                snapshotId != now.snapshotId -> listOf(ConfirmCommand.Clear) + ask(snapshotId)
                now.basis != null && isChanged(now.basis) -> readForNewCard(snapshotId)
                else -> emptyList()
            }
            is State.Held -> if (snapshotId == now.snapshotId || !now.retryOnNewScreen) emptyList() else ask(snapshotId)
            // 다시 읽기만 했으면 카드를 그대로 둔다. 자리 등이 달라졌으면 옛 카드를 닫고 다시 확인한다.
            is State.Card -> when {
                !isChanged(now.basis) -> emptyList()
                snapshotId != now.snapshotId -> listOf(ConfirmCommand.Clear) + ask(snapshotId)
                else -> readForNewCard(snapshotId)
            }
            State.Editing, State.Idle, State.Tapped -> emptyList()
        }
    }

    fun onResponse(response: InterpretedResponse): List<ConfirmCommand> {
        val asking = state as? State.Asking ?: return emptyList()
        val request = asking.request
        // WAIT를 받은 요청은 끝났다. 재조회에서 발급한 새 번호의 응답만 받는다.
        if (asking.waiting || response.requestId != request.requestId || response.key != request.snapshotId) {
            return emptyList()
        }
        val action = response.action
        if (action is GuideAction.Wait) {
            state = asking.copy(waiting = true)
            return listOf(ConfirmCommand.Wait(request.requestId, action.retryAfterMs, action.say))
        }
        if (asking.decline != null) {
            if (action !is GuideAction.Stop || action.reason != "USER_DECLINED")
                return listOf(ConfirmCommand.Refused)
            if (asking.decline == Decline.EDITING) {
                state = State.Editing
                return listOf(ConfirmCommand.Other(action))
            }
            state = State.Idle
            guide.repeatLast()
            return listOf(ConfirmCommand.Other(action), ConfirmCommand.ReadScreen)
        }
        return when (action) {
            is GuideAction.ConfirmBeforeTap -> {
                val read = readJourney()
                state = State.Card(action.confirm.confirmId, request.snapshotId, Basis(read, texts))
                listOf(ConfirmCommand.ShowCard(action.confirm, read, direct = !read.isComplete))
            }
            is GuideAction.Highlight -> {
                val allowed = action.tapPolicy == TapPolicy.CONFIRM_THEN_GUIDE &&
                    asking.approved != null && action.confirmedId == asking.approved
                if (allowed) {
                    state = State.Highlighted(request.snapshotId, asking.basis)
                    listOf(ConfirmCommand.Highlight(action.target, request.snapshotId, action.say, action.sub))
                } else {
                    state = State.Held(request.snapshotId, retryOnNewScreen = true)
                    listOf(ConfirmCommand.Refused)
                }
            }
            else -> {
                // 멈춤(STOP)은 같은 화면에서 저절로 다시 묻지 않는다. 직접 고르기만 새 화면에서 다시 찾는다.
                state = State.Held(request.snapshotId, retryOnNewScreen = action is GuideAction.PickByUser)
                if (action is GuideAction.Done || action is GuideAction.Stop && action.reason == NO_AI_CONSENT) {
                    // 서버가 세션을 끝냈다. 직접 선택으로 바꾸지 않고 안내를 닫는다.
                    guide.stop()
                    reset()
                }
                listOf(ConfirmCommand.Other(action))
            }
        }
    }

    /** 해당 요청의 WAIT를 받은 뒤에만 같은 화면 번호와 새 요청 번호로 다시 묻는다. */
    fun askWaiting(requestId: String): List<ConfirmCommand> {
        val asking = state as? State.Asking ?: return emptyList()
        if (!asking.waiting || asking.request.requestId != requestId) return emptyList()
        val request = ConfirmRequest(asking.request.snapshotId, newRequestId(), stuck = "WAITING")
        state = asking.copy(request = request, waiting = false)
        return listOf(ConfirmCommand.Send(request))
    }

    /** 카드의 버튼. [confirmId]는 그 카드의 번호다. 지금 카드가 아니거나 두 번째 누름이면 무시한다. */
    fun onChoice(confirmId: String, choice: ConfirmChoice): List<ConfirmCommand> {
        val card = state as? State.Card ?: return emptyList()
        if (card.confirmId != confirmId) return emptyList()
        when (choice) {
            ConfirmChoice.APPROVE -> if (card.direct) return emptyList()
            ConfirmChoice.CHECKED -> if (!card.direct) return emptyList()
            ConfirmChoice.EDIT -> {
                state = State.Editing
                owedNo = OwedNo(confirmId, card.snapshotId, confirmScreen)
                return listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange, ConfirmCommand.ReadScreen)
            }
        }
        state = State.Rereading(confirmId, card.snapshotId, card.basis)
        return listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen)
    }

    /**
     * 카드가 떠 있을 때 알아들은 문장. [confirmId]는 듣기 시작할 때 떠 있던 카드의 번호다.
     * 기본 카드의 「네」는 「네, 맞아요」, 「아니요」는 「수정하기」와 같다. 버튼과 겹치면 먼저 온 하나만 쓴다.
     * 직접 확인 카드의 「네」는 승인이 아니다. 「확인했어요」 버튼으로만 승인한다.
     */
    fun onVoice(confirmId: String, text: String): List<ConfirmCommand> {
        val card = state as? State.Card ?: return emptyList()
        if (card.confirmId != confirmId) return emptyList()
        val answer = SpokenAnswer.of(text) ?: return emptyList()
        // 카드에 적힌 여정이 지금과 다르면 그 대답을 쓰지 않고 새 카드로 다시 묻는다.
        if (isChanged(card.basis)) return readForNewCard(card.snapshotId)
        return when (answer) {
            SpokenAnswer.YES -> onChoice(confirmId, ConfirmChoice.APPROVE)
            SpokenAnswer.NO -> onChoice(confirmId, ConfirmChoice.EDIT)
        }
    }

    /** 306 메뉴의 「수정하기」. 짚고 있던 것과 기다리던 응답을 모두 버린다. */
    fun onMenuEdit(): List<ConfirmCommand> {
        if (!guide.isGuiding || editing) return emptyList()
        val card = state as? State.Card
        if (card != null) return onChoice(card.confirmId, ConfirmChoice.EDIT)
        state = State.Editing
        return listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange)
    }

    /** 바꿀 값을 들었다. [changes]에는 바뀐 값만 넣는다. 바뀐 것이 없으면 다시 확인한다. */
    fun onEdited(changes: Map<String, String>): List<ConfirmCommand> {
        if (!editing) return emptyList()
        if (!guide.changeGoal(changes)) return askAgain()
        resetKeepingNo()
        return listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen)
    }

    /** 「무엇을 바꿀까요?」에서 「그만하기」, 또는 [다시 해 볼게요]. 값은 그대로 두고 새 카드를 받는다. */
    fun askAgain(): List<ConfirmCommand> {
        if (!editing && state !is State.Held) return emptyList()
        resetKeepingNo()
        guide.repeatLast()
        userAsked = true
        return listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen)
    }

    /** 사용자가 대상 앱에서 누른 버튼. 확인하던 버튼을 직접 눌렀으면 사용자가 정한 것으로 보고 모두 지운다. */
    fun onTap(button: UiText): List<ConfirmCommand> {
        guide.onTap(button)
        val target = edge ?: return emptyList()
        if (state == State.Idle || state == State.Tapped) return emptyList()
        if (ConnectomeDecider.isVisible(target, emptyMap(), listOf(button)) != true) return emptyList()
        state = State.Tapped
        owedNo = null
        return listOf(ConfirmCommand.Clear)
    }

    /** 안내는 두고 카드 · 표시 · 기다리던 요청과 허락만 버린다. 다음 화면에서 처음부터 다시 정한다(3.5.1.4). */
    fun discard(): List<ConfirmCommand> {
        if (!guide.isGuiding) return emptyList()
        guide.repeatLast()
        guide.cancelScroll()
        reset()
        return listOf(ConfirmCommand.Clear)
    }

    /** 끝내기 · 취소 · 닫기. 뒤에 온 응답과 버튼에는 아무 명령도 내지 않는다. */
    fun stop(): List<ConfirmCommand> {
        if (!guide.isGuiding) return emptyList()
        guide.stop()
        reset()
        return listOf(ConfirmCommand.Clear)
    }

    /**
     * 아직 보내지 않은 「아니요」를 보낸다. 바꿀 값을 먼저 들었어도 확인 화면 그대로면 보낸다. 보낼 것이 없으면 null이다.
     * 홈 · 로그인 · 로딩처럼 다른 화면이 한 번이라도 나오면 보내지 않고 버린다.
     * 이미 값을 들었으면 거절 결과를 받은 뒤 새 화면 번호로 다음 안내를 시작한다.
     */
    private fun sendOwedNo(snapshotId: String): List<ConfirmCommand>? {
        val no = owedNo ?: return null
        if (no.screen == null || guide.screen != no.screen) {
            // 확인 화면을 떠났다. 돌아와도 옛 카드의 대답을 보내지 않게 버린다.
            owedNo = null
            return null
        }
        guide.repeatLast()
        if (snapshotId == no.oldSnapshotId) return emptyList()
        owedNo = null
        val request = ConfirmRequest(snapshotId, newRequestId(), confirmId = no.confirmId, answer = NO)
        state = State.Asking(
            request, approved = null, basis = Basis(readJourney(), texts),
            decline = if (editing) Decline.EDITING else Decline.RESUME,
        )
        return listOf(ConfirmCommand.Send(request))
    }

    private fun readJourney(): Journey = (journey() ?: NOTHING_READ).withHome(guide.homeValues)

    private fun isChanged(basis: Basis): Boolean {
        val now = readJourney()
        return now != basis.journey || !now.isComplete && texts != basis.texts
    }

    /** 화면 번호는 그대로인데 여정이 달라졌다. 앞의 카드와 허락을 버리고, 새 번호로 읽은 화면에서 다시 확인한다. */
    private fun readForNewCard(snapshotId: String): List<ConfirmCommand> {
        state = State.Held(snapshotId, retryOnNewScreen = true)
        return listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen)
    }

    private fun ask(snapshotId: String): List<ConfirmCommand> {
        val request = ConfirmRequest(snapshotId, newRequestId(), stuck = if (userAsked) "USER" else "NONE")
        userAsked = false
        state = State.Asking(request, approved = null)
        return listOf(ConfirmCommand.Send(request))
    }

    private fun answer(snapshotId: String, card: State.Rereading): List<ConfirmCommand> {
        val request = ConfirmRequest(snapshotId, newRequestId(), confirmId = card.confirmId, answer = YES)
        state = State.Asking(request, approved = card.confirmId, basis = card.basis)
        return listOf(ConfirmCommand.Send(request))
    }

    private fun clearIfShown(): List<ConfirmCommand> =
        if (state == State.Idle || state == State.Tapped) emptyList() else listOf(ConfirmCommand.Clear)

    private fun reset() {
        resetKeepingNo()
        owedNo = null
    }

    private fun resetKeepingNo() {
        state = State.Idle
        edge = null
        userAsked = false
    }

    private companion object {
        val NOTHING_READ = Journey(null, null, null, null, null, null)
        const val YES = "YES"
        const val NO = "NO"
        const val NO_AI_CONSENT = "NO_AI_CONSENT"
    }
}
