package kr.co.lgcns.dotori.guide.menu

import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.interaction.overlay.Box

/** 한 안내가 소유하는 창과 음성. 모든 호출은 메인 스레드에서 한다. */
internal interface MenuOutput {
    fun card(event: GuideEffect.ShowCard, title: String?, choose: (GuideChoice) -> Unit): Boolean
    fun notice(line: GuideLine): Boolean
    fun explain(text: String)
    fun hide()
    fun speak(event: GuideEffect.Speak)
    fun stop()
    fun release()
}

internal class GuideMenuSession(
    private val output: MenuOutput,
    display: HighlightDisplay,
    private val soundOn: () -> Boolean,
    private val action: (GuideEffect) -> Unit,
) {
    private val flow = GuideMenuFlow(soundOn, ::handle)
    private val directions = ScrollDirectionSpeech(soundOn)
    private var message: String? = null
    private var step: String? = null
    private var visible = false
    private var suspended = false
    private var released = false
    private var scrollBubble = false
    private enum class SpeechOwner { HIGHLIGHT, DIRECTION, CARD }
    private var speechOwner: SpeechOwner? = null
    private val presenter = HighlightPresenter(display) { _, text ->
        if (!scrollBubble && soundOn() && canGuide) speak(GuideEffect.Speak(null, text, false), SpeechOwner.HIGHLIGHT)
    }
    private val live get() = !released && !suspended && !flow.isClosed
    val canGuide get() = live && flow.allowsGuideSpeech && flow.openCard == null
    val waiting get() = flow.isWaiting

    fun open(): Boolean {
        if (!live) return false
        if (flow.isInterrupted) flow.reopenEnd() else flow.openMenu()
        return visible
    }

    fun stepChanged(id: String, text: String, kind: StepKind = StepKind.NORMAL) {
        if (!live || !flow.allowsGuideSpeech) return
        if (step != id || message != text) {
            flow.dismissMenu()
            silence()
            if (step != id) directions.reset()
        }
        step = id
        message = text
        flow.stepChanged(id, text, kind)
    }

    fun highlight(
        id: String, text: String, target: Box, neighbors: List<Box> = emptyList(),
        keepClear: List<Box> = emptyList(), kind: StepKind = StepKind.NORMAL,
    ): Boolean {
        if (!canGuide) return false
        stepChanged(id, text, kind)
        return presenter.show(id, target, text, neighbors, keepClear)
    }

    fun scroll(id: String, text: String, direction: ScrollDirection, keepClear: List<Box> = emptyList()): Boolean {
        if (!canGuide) return false
        stepChanged(id, text)
        scrollBubble = true
        val shown = try { presenter.showBubble(id, text, keepClear, direction = direction) } finally { scrollBubble = false }
        if (shown && directions.shouldSpeak(id, direction)) speak(GuideEffect.Speak(null, text, false), SpeechOwner.DIRECTION)
        return shown
    }

    fun invalidateHighlight() {
        presenter.hide()
        if (speechOwner == SpeechOwner.HIGHLIGHT) silence()
    }

    fun stopDirection() {
        if (speechOwner == SpeechOwner.DIRECTION) silence()
    }

    fun offTrack() {
        if (!canGuide) return
        presenter.hide()
        flow.offTrack()
    }

    fun protectedEntered(kind: Protected, notifiedBefore: Boolean) {
        if (live && !flow.isInterrupted) flow.protectedEntered(kind, notifiedBefore)
    }

    fun protectedLeft() {
        if (live && !flow.isInterrupted) flow.protectedLeft()
    }

    private fun speak(event: GuideEffect.Speak, owner: SpeechOwner = SpeechOwner.CARD) {
        speechOwner = owner
        output.speak(event)
    }

    fun silence() {
        speechOwner = null
        output.stop()
    }

    fun explainCurrent() {
        if (canGuide) message?.let { output.explain(it) }
    }

    fun suspendDisplay() {
        if (!live) return
        suspended = true
        flow.dismissMenu()
        clear()
    }

    fun restoreDisplay() {
        suspended = false
    }

    fun dispose() {
        if (released) return
        released = true
        clear()
        presenter.close()
        output.release()
    }

    private fun clear() {
        visible = false
        silence()
        output.hide()
        presenter.hide()
    }

    private fun handle(event: GuideEffect) {
        if (released) return
        when (event) {
            is GuideEffect.ShowCard -> {
                clear()
                visible = output.card(event, message) { choice ->
                    if (live && visible) flow.choose(event.key, choice)
                }
                if (!visible) flow.dismissMenu()
            }
            GuideEffect.HideCard -> {
                visible = false
                output.hide()
                silence()
            }
            is GuideEffect.Notice -> {
                silence()
                visible = output.notice(event.line)
            }
            is GuideEffect.Speak -> if (live && (event.forced || visible && soundOn())) speak(event)
            else -> {
                if (event is GuideEffect.Waiting || event == GuideEffect.Interrupted ||
                    event == GuideEffect.Closed || event == GuideEffect.WaitingOver) clear()
                action(event)
            }
        }
    }
}
