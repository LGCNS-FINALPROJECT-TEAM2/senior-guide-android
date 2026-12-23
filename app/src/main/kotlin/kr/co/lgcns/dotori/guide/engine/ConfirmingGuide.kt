package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.Connectome
import kr.co.lgcns.dotori.data.route.ConnectomeDecider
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
 * - 요청 번호와 화면 번호가 지금 기다리는 것과 다른 응답은 버린다.
 * - 통신 · 표시 · 음성은 하지 않는다. 같은 스레드(메인)에서 부른다고 가정한다.
 *
 * @param journey 지금 화면의 여정. 모르면 null.
 * @param newRequestId 부를 때마다 새 번호를 준다.
 */
internal class ConfirmingGuide(
    private val guide: ContinuousGuide,
    private val journey: () -> Journey?,
    private val newRequestId: () -> String,
) {
    private sealed interface State {
        /** 확인할 버튼 앞이 아니다. */
        data object Idle : State

        /** 응답을 기다린다. [approved]는 이번에 「네」라고 한 confirmId다. */
        data class Asking(val request: ConfirmRequest, val approved: String?) : State

        data class Card(val confirmId: String, val snapshotId: String, val direct: Boolean) : State

        /** 「네」를 들었고 새 화면을 기다린다. */
        data class Rereading(val confirmId: String, val oldSnapshotId: String) : State

        /** 바꿀 값을 듣는다. [confirmId]는 아직 보내지 않은 「아니요」다. */
        data class Editing(val confirmId: String?, val oldSnapshotId: String) : State

        data class Highlighted(val snapshotId: String) : State

        /** 사용자가 버튼을 눌렀다. 다음 화면까지 다시 짚지 않는다. */
        data object Tapped : State

        /** 서버가 짚을 곳을 주지 않았다. [retryOnNewScreen]이 false면 다른 단계로 가거나 사용자가 다시 물을 때까지 묻지 않는다. */
        data class Held(val snapshotId: String, val retryOnNewScreen: Boolean) : State
    }

    private var state: State = State.Idle
    private var edge: Connectome.Edge? = null
    private var userAsked = false

    /** 응답을 못 받은 요청. 끊김 · 429 · 503 뒤에는 이 값을 그대로(같은 requestId로) 다시 보낸다. */
    val pending: ConfirmRequest? get() = (state as? State.Asking)?.request

    // Invalidate the current approval without ending the journey or losing an edit in progress.
    fun invalidateScreen() {
        val editing = state as? State.Editing
        if (editing != null) {
            state = editing.copy(confirmId = null)
        } else if (state != State.Idle && state != State.Tapped) {
            reset()
            guide.repeatLast()
        }
    }

    fun onScreen(snapshotId: String, elements: List<UiText>, login: LoginFacts = LoginFacts.UNKNOWN): List<ConfirmCommand> {
        if (!guide.isGuiding) return emptyList()
        val turn = guide.onScreen(snapshotId, elements, login)
        (state as? State.Editing)?.let { return onScreenWhileEditing(it, turn, snapshotId) }
        if (turn is GuideTurn.Confirm) {
            edge = turn.step.edge
            // 자리 고르기처럼 앞 단계의 테두리와 말도 지우고 묻는다.
            return listOf(ConfirmCommand.Clear) + ask(snapshotId)
        }
        if (turn != null) {
            val clear = clearIfShown()
            reset()
            return clear + ConfirmCommand.Guide(turn)
        }
        return when (val now = state) {
            is State.Rereading -> if (snapshotId == now.oldSnapshotId) emptyList() else answer(snapshotId, now.confirmId, YES)
            // 같은 단계라도 화면이 새로 읽혔으면 앞 화면의 요청과 허락은 쓰지 않는다. 처음부터 다시 확인한다.
            is State.Asking -> if (snapshotId == now.request.snapshotId) emptyList() else ask(snapshotId)
            is State.Highlighted -> if (snapshotId == now.snapshotId) emptyList() else listOf(ConfirmCommand.Clear) + ask(snapshotId)
            is State.Held -> if (snapshotId == now.snapshotId || !now.retryOnNewScreen) emptyList() else ask(snapshotId)
            // 카드가 떠 있으면 그대로 둔다. 화면이 달라졌는지는 「네」 뒤에 서버가 다시 읽은 화면으로 본다.
            is State.Card, is State.Editing, State.Idle, State.Tapped -> emptyList()
        }
    }

    fun onResponse(response: InterpretedResponse): List<ConfirmCommand> {
        val asking = state as? State.Asking ?: return emptyList()
        val request = asking.request
        if (response.requestId != request.requestId || response.key != request.snapshotId) return emptyList()
        return when (val action = response.action) {
            is GuideAction.ConfirmBeforeTap -> {
                val read = journey() ?: Journey(null, null, null, null, null, null)
                state = State.Card(action.confirm.confirmId, request.snapshotId, direct = !read.isComplete)
                listOf(ConfirmCommand.ShowCard(action.confirm, read, direct = !read.isComplete))
            }
            is GuideAction.Highlight -> {
                val allowed = action.tapPolicy == TapPolicy.CONFIRM_THEN_GUIDE &&
                    asking.approved != null && action.confirmedId == asking.approved
                if (allowed) {
                    state = State.Highlighted(request.snapshotId)
                    listOf(ConfirmCommand.Highlight(action.target, request.snapshotId, action.say, action.sub))
                } else {
                    state = State.Held(request.snapshotId, retryOnNewScreen = true)
                    listOf(ConfirmCommand.Refused)
                }
            }
            is GuideAction.Wait -> listOf(ConfirmCommand.Wait(request.requestId, action.retryAfterMs, action.say))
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

    /** WAIT 뒤 다시 묻기. 같은 화면 번호에 새 요청 번호를 쓴다. 기다리던 요청이 [requestId]가 아니면 아무것도 보내지 않는다. */
    fun askWaiting(requestId: String): List<ConfirmCommand> {
        val asking = state as? State.Asking ?: return emptyList()
        if (asking.request.requestId != requestId) return emptyList()
        val request = ConfirmRequest(asking.request.snapshotId, newRequestId(), stuck = "WAITING")
        state = asking.copy(request = request)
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
                state = State.Editing(confirmId, card.snapshotId)
                return listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange, ConfirmCommand.ReadScreen)
            }
        }
        state = State.Rereading(confirmId, card.snapshotId)
        return listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen)
    }

    /** 306 메뉴의 「수정하기」. 짚고 있던 것과 기다리던 응답을 모두 버린다. */
    fun onMenuEdit(): List<ConfirmCommand> {
        if (!guide.isGuiding || state is State.Editing) return emptyList()
        val card = state as? State.Card
        if (card != null) return onChoice(card.confirmId, ConfirmChoice.EDIT)
        state = State.Editing(confirmId = null, oldSnapshotId = "")
        return listOf(ConfirmCommand.Clear, ConfirmCommand.AskWhatToChange)
    }

    /** 바꿀 값을 들었다. [changes]에는 바뀐 값만 넣는다. 바뀐 것이 없으면 다시 확인한다. */
    fun onEdited(changes: Map<String, String>): List<ConfirmCommand> {
        if (state !is State.Editing) return emptyList()
        if (!guide.changeGoal(changes)) return askAgain()
        reset()
        return listOf(ConfirmCommand.Clear, ConfirmCommand.ReadScreen)
    }

    /** 「무엇을 바꿀까요?」에서 「그만하기」, 또는 [다시 해 볼게요]. 값은 그대로 두고 새 카드를 받는다. */
    fun askAgain(): List<ConfirmCommand> {
        if (state !is State.Editing && state !is State.Held) return emptyList()
        reset()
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
        return listOf(ConfirmCommand.Clear)
    }

    /** 끝내기 · 취소 · 닫기. 뒤에 온 응답과 버튼에는 아무 명령도 내지 않는다. */
    fun stop(): List<ConfirmCommand> {
        if (!guide.isGuiding) return emptyList()
        guide.stop()
        reset()
        return listOf(ConfirmCommand.Clear)
    }

    /** 확인 화면 그대로일 때만 「아니요」를 보낸다. 듣는 동안에는 다른 안내를 하지 않는다. */
    private fun onScreenWhileEditing(now: State.Editing, turn: GuideTurn?, snapshotId: String): List<ConfirmCommand> {
        // 듣는 사이 지나간 명령은 답을 들은 뒤 다시 낸다.
        if (turn != null) guide.repeatLast()
        val confirmId = now.confirmId ?: return emptyList()
        if (snapshotId == now.oldSnapshotId) return emptyList()
        state = now.copy(confirmId = null)
        if (turn != null) return emptyList()
        return listOf(ConfirmCommand.Send(ConfirmRequest(snapshotId, newRequestId(), confirmId = confirmId, answer = NO)))
    }

    private fun ask(snapshotId: String): List<ConfirmCommand> {
        val request = ConfirmRequest(snapshotId, newRequestId(), stuck = if (userAsked) "USER" else "NONE")
        userAsked = false
        state = State.Asking(request, approved = null)
        return listOf(ConfirmCommand.Send(request))
    }

    private fun answer(snapshotId: String, confirmId: String, answer: String): List<ConfirmCommand> {
        val request = ConfirmRequest(snapshotId, newRequestId(), confirmId = confirmId, answer = answer)
        state = State.Asking(request, approved = confirmId)
        return listOf(ConfirmCommand.Send(request))
    }

    private fun clearIfShown(): List<ConfirmCommand> =
        if (state == State.Idle || state == State.Tapped) emptyList() else listOf(ConfirmCommand.Clear)

    private fun reset() {
        state = State.Idle
        edge = null
        userAsked = false
    }

    private companion object {
        const val YES = "YES"
        const val NO = "NO"
        const val NO_AI_CONSENT = "NO_AI_CONSENT"
    }
}
