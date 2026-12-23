package kr.co.lgcns.dotori.guide.highlight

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
 * 읽기는 [speak]로 넘긴다. 표시에 성공한 뒤, 단계마다 한 번만 부른다. 메인 스레드에서만 부른다.
 */
class HighlightPresenter(
    private val display: HighlightDisplay,
    private val speak: (step: String, message: String) -> Unit = { _, _ -> },
) {
    private var session = HighlightSession()
    private var seq = 0L

    val isShowing: Boolean get() = session.isShowing

    /** 단계 [step]의 확인된 위치 [target](화면 px)에 강조를 띄운다. 보이는 중이면 true. */
    fun show(
        step: String,
        target: Box,
        message: String,
        neighbors: List<Box> = emptyList(),
        keepClear: List<Box> = emptyList(),
    ): Boolean = present(session.confirmed(step, target, message, ++seq), neighbors, keepClear)

    /** 강조는 보류하고 단계 [step]의 안내 [message]를 말풍선으로만 띄운다. [keepClear]는 덮지 않는다. 보이는 중이면 true. */
    fun showBubble(step: String, message: String, keepClear: List<Box> = emptyList()): Boolean =
        present(session.bubble(step, message, ++seq), emptyList(), keepClear)

    /** 말풍선만 보이던 것을 지운다. 강조와 한 창이라 [hide]와 같다(화면 전환 · 교체). */
    fun hideBubble() = hide()

    private fun present(command: HighlightCommand, neighbors: List<Box>, keepClear: List<Box>): Boolean = when (command) {
        is HighlightCommand.Show -> {
            val shown = display.show(command, neighbors, keepClear)
            if (shown) {
                session.displayed(command.step)
                if (command.speak) speak(command.step, command.message)
            } else {
                session.displayFailed()
            }
            shown
        }
        is HighlightCommand.Hide -> {
            display.hide()
            false
        }
        HighlightCommand.Keep -> session.isShowing
    }

    /** 화면 전환 · 기존 강조 교체. 지금까지 받은 좌표는 늦게 와도 쓰지 않는다. */
    fun hide() {
        session.unexpectedScreen(seq)
        display.hide()
    }

    /** 스크롤 시작: 숨긴다. 멈춘 뒤([scrollSettled]) 새 좌표가 [show]로 와야 다시 보인다. */
    fun scrollStarted() {
        session.scrollStarted(seq)
        display.hide()
    }

    fun scrollSettled() = session.scrollSettled()

    /** 서버 WAIT: 강조를 지운다. */
    fun waiting() {
        session.waiting()
        display.hide()
    }

    /** 안내 종료 · 접근성 권한 해제. 다음 안내는 [restart]로 새로 시작한다. */
    fun close() {
        session.cancel()
        display.hide()
    }

    /** 새 안내를 시작한다. 읽은 단계 기록도 처음부터. */
    fun restart() {
        display.hide()
        session = HighlightSession()
        seq = 0
    }
}
