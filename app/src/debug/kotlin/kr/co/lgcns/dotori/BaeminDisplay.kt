package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.perception.bounds.PixelBox

/** 배민 안내의 강조 · 말풍선 · 음성. 음성은 [allowSpeech]일 때만 나온다. */
internal class BaeminDisplay(
    overlay: HighlightDisplay,
    private val speech: GuideSpeech,
    private val learning: String,
    private val allowSpeech: () -> Boolean,
) {
    private var notice = false
    private var spokenAlone: String? = null
    private val presenter = HighlightPresenter(overlay) { _, line, started -> speak(line, started) }

    /** 첫 안내를 읽을 때 앞에 한 번 붙인다. 읽기가 실제로 시작돼야 알린 것으로 본다. */
    fun announceLearning() { notice = true }

    fun show(step: String, line: String, target: PixelBox?, buttons: List<PixelBox>): Boolean {
        if (target != null) {
            val area = target.area()
            // 대상을 감싼 큰 칸까지 비키면 말풍선을 둘 곳이 없다.
            val others = buttons.filter { it != target && !it.contains(target) }.map { it.area() }
            return presenter.show(step, area, line, others, others + area)
        }
        if (presenter.showBubble(step, line, buttons.map { it.area() })) return true
        // 버튼이 많아 말풍선을 둘 곳이 없으면 말로만 한 번 알린다.
        if (spokenAlone != step) speak(line) { spokenAlone = step }
        return false
    }

    private fun speak(line: String, started: () -> Unit) {
        if (!allowSpeech()) return
        speech.readScreen(if (notice) "$learning. $line" else line) {
            notice = false
            started()
        }
    }

    fun hide() {
        presenter.hide()
        speech.cancelScreen()
    }

    fun close() {
        presenter.close()
        speech.cancelScreen()
    }
}
