package kr.co.lgcns.dotori.guide.menu

/** 지금 단계가 무엇을 하는 단계인지. 쓰는 단계(304)는 306 메뉴가 다르다. */
enum class StepKind { NORMAL, WRITING }

/** 직접 해야 하는 보호 화면(315). 이 화면은 보내거나 저장하지 않는다. */
enum class Protected { PAYMENT, LOGIN }

/** 토리 버튼 · 이탈 · 종료로 띄우는 공통 카드(화면 명세 확정본 306 · 310 · 315 · 503). */
enum class GuideCard(val choices: List<GuideChoice>) {
    /** 306 기본: 윗줄 「다시 듣기」 · 「수정하기」, 둘째 줄 「모르겠어요」, 맨 아래 「끝내기」, 닫기. */
    MENU(listOf(GuideChoice.REPLAY, GuideChoice.EDIT, GuideChoice.DONT_KNOW, GuideChoice.END, GuideChoice.CLOSE)),

    /** 306 쓰는 단계: 「다 썼어요」 · 「모르겠어요」 · 「끝내기」, 닫기. 다시 듣기 · 수정하기는 넣지 않는다(확정본 결정 11). */
    MENU_WRITING(listOf(GuideChoice.DONE_WRITING, GuideChoice.DONT_KNOW, GuideChoice.END, GuideChoice.CLOSE)),

    /** 315 결제 · 로그인 대기 중 토리 버튼: 「다 했어요」 · 「끝내기」만. */
    WAITING(listOf(GuideChoice.DONE, GuideChoice.END)),

    /** 310 같은 단계에서 두 번째 이탈: 「안내를 끝낼까요?」 「안내 끝내기」 · 「계속하기」. 새 요청은 받지 않는다. */
    OFF_TRACK(listOf(GuideChoice.END, GuideChoice.CONTINUE)),

    /** 503 안내 종료: 「안내를 끝냈어요 / 하던 일은 남겨 둘게요」 「이어서 하기」 · 「닫기」. 다시 묻지 않는다. */
    ENDED(listOf(GuideChoice.RESUME, GuideChoice.CLOSE)),
}

enum class GuideChoice { REPLAY, EDIT, DONT_KNOW, DONE_WRITING, DONE, END, CLOSE, CONTINUE, RESUME }

/** 정해진 안내 문장. 글은 화면 쪽(strings.xml)에서 고른다. */
enum class GuideLine {
    /** 310 처음: 「다른 곳이 열렸어요. 이어서 할게요」 */
    OFF_TRACK_FIRST,

    /** 310 두 번째: 「안내를 끝낼까요?」 */
    OFF_TRACK_ASK,

    /** 사전 안내(314) 없이 결제 화면에 들어옴: 「결제는 직접 해 주세요. 기다리고 있을게요」 */
    PAY_YOURSELF,

    /** 사전 안내(314) 없이 로그인 화면에 들어옴: 「로그인은 직접 해 주세요. 기다리고 있을게요」 */
    LOGIN_YOURSELF,

    /** 503: 「안내를 끝냈어요. 하던 일은 남겨 둘게요」 */
    ENDED,
}

/** [GuideMenuFlow]가 바깥(카드 창 · 음성 재생기 · 상태 처리기)에 시키는 일. */
sealed interface GuideEffect {
    /** 공통 카드를 띄운다. 고른 값은 같은 [key]로 [GuideMenuFlow.choose]에 돌려준다. */
    data class ShowCard(val card: GuideCard, val key: Long, val step: String?) : GuideEffect

    /** 떠 있는 카드를 지운다. */
    data object HideCard : GuideEffect

    /** 카드 없이 한 줄을 보인다(310 처음, 보호 화면 직접 처리 안내). */
    data class Notice(val line: GuideLine) : GuideEffect

    /**
     * 읽는다. [forced]면 소리 안내가 꺼져 있어도 이번 한 번만 읽고 설정은 바꾸지 않는다(306 「다시 듣기」).
     * [line]이 있으면 정해진 문장, 없으면 [text](지금 단계 안내 문장).
     */
    data class Speak(val line: GuideLine?, val text: String?, val forced: Boolean) : GuideEffect

    /** 「수정하기」 → 204 「무엇을 바꿀까요?」 */
    data object OpenEdit : GuideEffect

    /** 「모르겠어요」 → 307 기본 카드(상세는 이월). */
    data class OpenExplain(val step: String) : GuideEffect

    /** 「다 썼어요」 → 다음 판단을 요청한다. */
    data object WritingDone : GuideEffect

    /** 315 「다 했어요」 → 결제 · 로그인을 마쳤다고 상태 처리기에 알린다(502 · 501 판단은 그쪽). */
    data object ProtectedDone : GuideEffect

    /** 보호 화면에 들어왔다: 강조 · 카드를 지우고 토리 버튼 옆 「기다리는 중」. 화면 수집 · 재시도는 상태 처리기가 멈춘다. */
    data class Waiting(val kind: Protected) : GuideEffect

    /** 일반 화면으로 돌아왔다: 묻지 않고 이어 간다. */
    data object WaitingOver : GuideEffect

    /** 503으로 멈췄다(중단). 상태 처리기는 요청 · 재시도를 멈추고 이전 명령을 버린다. */
    data object Interrupted : GuideEffect

    /** 503 「이어서 하기」(재개). 새 화면을 확인하고 이어 간다. */
    data object Resumed : GuideEffect

    /** 306 「안내 계속하기」 · 310 「계속하기」: 지금 화면에서 하던 일을 이어 간다. */
    data object Continued : GuideEffect

    /** 503 「닫기」: 안내를 끝낸다. 이 뒤로는 표시 · 음성 0건이다. */
    data object Closed : GuideEffect
}

/**
 * 306 메뉴 · 310 이탈 · 315 보호 대기 · 503 종료의 공통 처리(3.2.1.3, TEAM-843). Android에 기대지 않아 단위 시험으로 확인한다.
 *
 * - 토리 버튼(3.2.1.1 메뉴 이벤트) → [openMenu]: 보통 306, 쓰는 단계는 「다 썼어요」 메뉴, 보호 대기 중에는 315의 「다 했어요」 · 「끝내기」만.
 * - 카드마다 [GuideEffect.ShowCard.key]를 붙인다. 지난 카드의 늦은 입력은 무시한다(보호 대기로 바뀐 뒤 늦게 온 「모르겠어요」가 307을 열지 않음).
 * - 「다시 듣기」는 소리 안내가 꺼져 있어도 누른 한 건만 읽고 설정은 그대로 둔다.
 * - 310은 「안내 끝내기 / 계속하기」만 둔다. 같은 단계에서 처음이면 한 줄만, 두 번째부터 카드.
 * - 사전 안내(314) 없이 결제 · 로그인 화면에 들어오면 직접 하라는 글을 보이고, 소리 안내가 켜져 있으면 이 안내에서 처음 한 번만 읽는다.
 *   그 뒤로는 조용히 기다린다. 보호 대기 중에는 강조 · 추가 음성 · 307 호출이 0건이다.
 * - 소리 안내가 켜져 있으면 예외 화면(306 · 310 · 503)을 한 번씩 자동으로 읽는다(APP-06-07 처리 ⑨).
 *   보호 대기 중에는 315 카드도, 315에서 「끝내기」로 띄운 503도 읽지 않는다.
 * - 503 「닫기」 뒤로는 무엇이 와도 표시 · 음성 0건이다.
 *
 * 메인 스레드에서만 부른다.
 */
class GuideMenuFlow(
    private val soundOn: () -> Boolean,
    private val emit: (GuideEffect) -> Unit,
) {
    private var closed = false
    private var interrupted = false
    private var protected: Protected? = null
    private var payNoticeDone = false
    private var key = 0L
    private var open: GuideCard? = null
    private var step: String? = null
    private var message: String? = null
    private var kind = StepKind.NORMAL
    private var offTrackCount = 0
    private val autoRead = mutableSetOf<Any>()

    val isClosed: Boolean get() = closed
    val isWaiting: Boolean get() = protected != null
    val isInterrupted: Boolean get() = interrupted
    val openCard: GuideCard? get() = open

    /** 일반 안내(302 · 303 등)를 읽어도 되는지. 보호 대기 · 중단 · 종료 중에는 읽지 않는다. */
    val allowsGuideSpeech: Boolean get() = !closed && !interrupted && protected == null

    /** 지금 단계. 다시 듣기에 쓸 안내 문장 [message]와 단계 종류를 함께 받는다. 단계가 바뀌면 310 횟수를 새로 센다. */
    fun stepChanged(step: String, message: String, kind: StepKind = StepKind.NORMAL) {
        if (closed) return
        if (step != this.step) offTrackCount = 0
        this.step = step
        this.message = message
        this.kind = kind
    }

    /** 안내 중 토리 버튼을 눌렀다(3.2.1.1). 열었으면 true. */
    fun openMenu(): Boolean {
        if (closed || interrupted) return false
        val card = when {
            protected != null -> GuideCard.WAITING
            kind == StepKind.WRITING -> GuideCard.MENU_WRITING
            else -> GuideCard.MENU
        }
        show(card)
        return true
    }

    internal fun dismissMenu() {
        if (open == null) return
        open = null
        key++
        emit(GuideEffect.HideCard)
    }

    internal fun reopenEnd() {
        if (interrupted && !closed) show(GuideCard.ENDED)
    }

    /** 카드에서 [choice]를 골랐다. [cardKey]는 그 카드를 띄울 때 받은 값이다. 받아들였으면 true. */
    fun choose(cardKey: Long, choice: GuideChoice): Boolean {
        val card = open ?: return false
        if (closed || cardKey != key || choice !in card.choices) return false
        open = null
        emit(GuideEffect.HideCard)
        when (choice) {
            GuideChoice.REPLAY -> emit(GuideEffect.Speak(null, message, forced = true))
            GuideChoice.EDIT -> emit(GuideEffect.OpenEdit)
            GuideChoice.DONT_KNOW -> if (protected == null) step?.let { emit(GuideEffect.OpenExplain(it)) }
            GuideChoice.DONE_WRITING -> emit(GuideEffect.WritingDone)
            GuideChoice.DONE -> emit(GuideEffect.ProtectedDone)
            GuideChoice.CONTINUE -> emit(GuideEffect.Continued)
            GuideChoice.END -> end()
            GuideChoice.RESUME -> {
                interrupted = false
                emit(GuideEffect.Resumed)
            }
            // 306의 닫기는 「안내 계속하기」다. 메뉴를 띄울 때 거둔 강조를 지금 화면에서 다시 보인다.
            GuideChoice.CLOSE -> if (card == GuideCard.ENDED) close() else emit(GuideEffect.Continued)
        }
        return true
    }

    /** 310: 표시하지 않은 곳을 눌러 화면이 바뀌었다. 같은 단계에서 처음이면 한 줄, 두 번째부터 「안내를 끝낼까요?」. */
    fun offTrack() {
        if (closed || interrupted || protected != null) return
        offTrackCount += 1
        if (offTrackCount == 1) {
            emit(GuideEffect.Notice(GuideLine.OFF_TRACK_FIRST))
            readOnce(GuideLine.OFF_TRACK_FIRST, "310-1")
        } else {
            show(GuideCard.OFF_TRACK)
        }
    }

    /**
     * 결제 · 로그인 화면에 들어왔다(315). [notifiedBefore]는 314 직전 알림을 이미 보였는지다.
     * 사전 안내가 없었으면 직접 하라는 글을 보이고, 소리 안내가 켜져 있으면 이 안내에서 처음 한 번만 읽는다.
     */
    fun protectedEntered(kind: Protected, notifiedBefore: Boolean) {
        if (closed || protected != null) return
        protected = kind
        if (open != null) {
            open = null
            key += 1
            emit(GuideEffect.HideCard)
        }
        emit(GuideEffect.Waiting(kind))
        if (notifiedBefore || payNoticeDone) return
        payNoticeDone = true
        val line = if (kind == Protected.PAYMENT) GuideLine.PAY_YOURSELF else GuideLine.LOGIN_YOURSELF
        emit(GuideEffect.Notice(line))
        if (soundOn()) emit(GuideEffect.Speak(line, null, forced = false))
    }

    /** 일반 화면으로 돌아왔다. 묻지 않고 이어 간다. */
    fun protectedLeft() {
        if (closed || protected == null) return
        protected = null
        if (open == GuideCard.WAITING) {
            open = null
            key += 1
            emit(GuideEffect.HideCard)
        }
        emit(GuideEffect.WaitingOver)
    }

    /** 더 안내할 수 없을 때 등 바깥에서 끝낸다(503). */
    fun end() {
        if (closed || interrupted) return
        interrupted = true
        emit(GuideEffect.Interrupted)
        show(GuideCard.ENDED)
    }

    /** 안내를 끝낸다(503 「닫기」, 접근성 권한 해제). 이 뒤로는 0건. */
    fun close() {
        if (closed) return
        closed = true
        if (open != null) emit(GuideEffect.HideCard)
        open = null
        key += 1
        emit(GuideEffect.Closed)
    }

    private fun show(card: GuideCard) {
        key += 1
        open = card
        emit(GuideEffect.ShowCard(card, key, step))
        if (open != card) return
        when (card) {
            GuideCard.MENU, GuideCard.MENU_WRITING -> if (soundOn() && autoRead.add("306:$step")) {
                emit(GuideEffect.Speak(null, message, forced = false))
            }
            GuideCard.OFF_TRACK -> readOnce(GuideLine.OFF_TRACK_ASK, "310-2:$step")
            // 보호 대기 중(315에서 「끝내기」)에는 503을 보이기만 하고 읽지 않는다(대기 중 추가 음성 0건, 12/24 석주님 리뷰).
            GuideCard.ENDED -> if (protected == null) readOnce(GuideLine.ENDED, "503")
            GuideCard.WAITING -> Unit
        }
    }

    private fun readOnce(line: GuideLine, tag: String) {
        if (soundOn() && autoRead.add(tag)) emit(GuideEffect.Speak(line, null, forced = false))
    }
}
