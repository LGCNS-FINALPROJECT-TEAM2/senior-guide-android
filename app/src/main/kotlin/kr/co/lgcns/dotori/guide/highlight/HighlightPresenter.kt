package kr.co.lgcns.dotori.guide.highlight

import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.interaction.overlay.Box

/** 강조를 실제로 그리는 쪽. 앱에서는 [kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay]가 맡는다. */
interface HighlightDisplay {
    /** 강조선 · 말풍선을 띄운다. 창을 띄우는 데 성공했을 때만 true. */
    fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean

    /** 강조선 · 말풍선을 모두 지운다. 이미 없으면 아무 일도 하지 않는다. 토리 버튼은 건드리지 않는다. */
    fun hide()
}

/**
 * 강조 표시 · 제거를 따로 부를 수 있게 묶은 창구(3.4.1.3). #27의 `DotoriApplication.showCurrentHighlight()`에
 * [show]와 [hide]를 그대로 넘긴다.
 *
 * ```
 * app.showCurrentHighlight(target, frame,
 *     show = { presenter.show(step, it.bounds.toBox(), message, neighbors, keepClear) },
 *     hide = presenter::hide)
 * ```
 *
 * - [show]: 확인된 버튼 위치에 강조선과 말풍선을 띄운다. 같은 단계의 위치만 바뀐 경우에는 다시 읽지 않는다.
 * - [hide]: 화면 전환 · 기존 강조 교체 때 강조선과 말풍선을 바로 지운다. 그 전에 계산한 좌표가 늦게 와도 다시 띄우지 않는다.
 *   토리 버튼은 그대로 둔다(겹쳐서 비켜 있었다면 원래 자리로 돌아간다).
 * - 강조 없이 말풍선만: [showBubble] · [hideBubble]. #27 `showCurrentBubble(frame, show, hide)`에 넘긴다.
 *   ```
 *   app.showCurrentBubble(frame, show = { presenter.showBubble(step, message, keepClear) }, hide = presenter::hideBubble)
 *   ```
 * - 말풍선 놓을 자리가 없으면(가는날 버튼 · 역 교환 아이콘 등을 덮게 되면) 말풍선은 그리지 않고 보류한다. 강조선은 남고 안내는 음성으로 간다.
 * - 접근성 권한 해제 · 안내 종료는 [close]. 이 뒤로는 표시 · 음성 0건이다. 토리 버튼 창은 서비스가 따로 지운다.
 *
 * - 강조 대상 좌표가 같아도 [show]·[showBubble]에 넘긴 neighbors · keepClear가 바뀌면 배치만 다시 계산한다. 이때는 읽지 않는다.
 *
 * 읽기는 표시 성공 후 요청하고 실제 발화가 시작된 단계만 중복을 막는다. 메인 스레드에서만 부른다.
 */
class HighlightPresenter(
    private val display: HighlightDisplay,
    private val speak: (step: String, message: String, started: () -> Unit) -> Unit,
) {
    // 시작 콜백을 제공하지 않는 기존 호출자는 종전처럼 요청 시점에 읽음을 확정한다.
    constructor(display: HighlightDisplay, speak: (String, String) -> Unit = { _, _ -> }) :
        this(display, { step, message, started ->
            started()
            speak(step, message)
        })

    private var session = HighlightSession()
    private var seq = 0L
    /** 지금 그려 둔 것과 그때의 배치 조건. 같은 좌표라도 비켜야 할 곳이 바뀌면 다시 배치한다(읽지 않음). */
    private var drawn: HighlightCommand.Show? = null
    private var drawnNeighbors: List<Box> = emptyList()
    private var drawnKeepClear: List<Box> = emptyList()

    val isShowing: Boolean get() = session.isShowing

    /** 단계 [step]의 확인된 위치 [target](화면 px)에 강조를 띄운다. 보이는 중이면 true. */
    fun show(
        step: String,
        target: Box,
        message: String,
        neighbors: List<Box> = emptyList(),
        keepClear: List<Box> = emptyList(),
        look: List<Box> = emptyList(),
        yields: List<Box> = emptyList(),
    ): Boolean = present(session.confirmed(step, target, message, ++seq, look, yields), neighbors, keepClear)

    /** 강조는 보류하고 단계 [step]의 안내 [message]를 말풍선으로만 띄운다. [keepClear]는 덮지 않는다. 보이는 중이면 true. */
    fun showBubble(
        step: String, message: String, keepClear: List<Box> = emptyList(), choices: List<Box> = emptyList(),
        direction: ScrollDirection? = null, yields: List<Box> = emptyList(), neighbors: List<Box> = emptyList(),
    ): Boolean = present(session.bubble(step, message, ++seq, choices, direction, yields), neighbors, keepClear)

    /** 말풍선만 보이던 것을 지운다. 강조와 한 창이라 [hide]와 같다(화면 전환 · 교체). */
    fun hideBubble() = hide()

    private fun present(command: HighlightCommand, neighbors: List<Box>, keepClear: List<Box>): Boolean = when (command) {
        is HighlightCommand.Show -> {
            // 같은 문구의 위치만 바뀌면 준비 중인 음성도 그대로 둔다. hide()는 drawn을 비운다.
            val continuing = drawn?.let { it.step == command.step && it.message == command.message } == true
            val shown = display.show(command, neighbors, keepClear)
            if (shown) {
                remember(command, neighbors, keepClear)
                if (command.speak && !continuing) {
                    val owner = session
                    speak(command.step, command.message) { owner.displayed(command.step) }
                }
            } else {
                session.displayFailed()
                drawn = null
            }
            shown
        }
        is HighlightCommand.Hide -> {
            display.hide()
            drawn = null
            false
        }
        HighlightCommand.Keep -> relayout(neighbors, keepClear)
    }

    /**
     * 같은 단계 · 같은 좌표를 이번 요청으로 다시 받았는데(늦은 응답 · 스크롤 중 · 종료 뒤가 아니라) 비켜야 할 곳이 바뀌었으면
     * 배치만 다시 한다. 단계는 이미 읽었으므로 음성 · 진동은 없다.
     *
     * 다시 그리기에 실패하면(창이 이미 내려간 상태) 화면에는 강조가 없으므로 표시 상태도 비운다(12/24 석주님 리뷰 ②).
     * 그래서 false를 돌려주고 [isShowing]도 false가 되며, 다음 유효한 [show]에서 다시 그린다. 그 단계는 이미 읽었으므로
     * 복구할 때 읽지 · 떨지 않는다. 보이는 중이면 true.
     */
    private fun relayout(neighbors: List<Box>, keepClear: List<Box>): Boolean {
        val current = drawn ?: return session.isShowing
        if (!session.isShowing || session.acceptedSeq != seq) return session.isShowing
        if (neighbors == drawnNeighbors && keepClear == drawnKeepClear) return true
        val again = current.copy(speak = false)
        if (display.show(again, neighbors, keepClear)) {
            remember(again, neighbors, keepClear)
            return true
        }
        display.hide()
        session.displayFailed()
        drawn = null
        return false
    }

    private fun remember(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>) {
        drawn = command
        drawnNeighbors = neighbors
        drawnKeepClear = keepClear
    }

    /** 화면 전환 · 기존 강조 교체. 지금까지 받은 좌표는 늦게 와도 쓰지 않는다. */
    fun hide() {
        session.unexpectedScreen(seq)
        display.hide()
        drawn = null
    }

    /** 스크롤 시작: 숨긴다. 멈춘 뒤([scrollSettled]) 새 좌표가 [show]로 와야 다시 보인다. */
    fun scrollStarted() {
        session.scrollStarted(seq)
        display.hide()
        drawn = null
    }

    fun scrollSettled() = session.scrollSettled()

    /** 서버 WAIT: 강조를 지운다. */
    fun waiting() {
        session.waiting()
        display.hide()
        drawn = null
    }

    /** 안내 종료 · 접근성 권한 해제. 다음 안내는 [restart]로 새로 시작한다. */
    fun close() {
        session.cancel()
        display.hide()
        drawn = null
    }

    /** 새 안내를 시작한다. 읽은 단계 기록도 처음부터. */
    fun restart() {
        display.hide()
        drawn = null
        session = HighlightSession()
        seq = 0
    }
}
