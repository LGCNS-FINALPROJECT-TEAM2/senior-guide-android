package kr.co.lgcns.dotori.guide.baemin

import kr.co.lgcns.dotori.guide.start.StartCard
import kr.co.lgcns.dotori.guide.start.StartCardFlow
import kr.co.lgcns.dotori.guide.start.StartStep

/** 배민 안내 중 화면에 보일 것 하나. 그리는 일 · 읽는 일은 부르는 쪽이 한다. */
sealed interface BaeminEffect {
    /** 204 · 206 · 404 시작 카드. [learningNotice]면 카드 위에 학습 중 안내 한 줄을 보인다. */
    data class ShowStart(val card: StartCard, val learningNotice: Boolean) : BaeminEffect

    /** 서버가 고른 후보 번호 [idx]를 강조한다(좌표는 [kr.co.lgcns.dotori.guide.highlight.planBaeminHighlight]). */
    data class Highlight(val step: String, val idx: Int, val line: String) : BaeminEffect

    /** 이전 대상의 테두리 · 말풍선을 지운다. 안내를 끝낼 때는 대기 · 직접 선택 말풍선도 이것으로 지운다. */
    data object ClearHighlight : BaeminEffect

    /** 402 직접 선택 카드. 후보 이름 · 위치 · 번호는 넘기지 않는다. [canRetry]면 「다시 해 볼게요」를 함께 보인다. */
    data class DirectPick(val line: String, val canRetry: Boolean) : BaeminEffect

    /** 대기 카드. 강조 없이 [line]만 보인다. */
    data class Waiting(val line: String) : BaeminEffect

    /** [line]을 읽는다. 소리 안내가 켜져 있을 때만 나온다. */
    data class Speak(val line: String) : BaeminEffect
}

/**
 * 배민 시작 안내와 직접 선택 · 대기 화면(3.4.2.2, APP-06-16 · APP-06-17 · APP-06-19 · APP-08-06).
 *
 * - 배민 홈에서는 204 「음식 주문, 맞으세요?」로 **한 번만** 확인한다. 「네, 맞아요」를 누르기 전에는 어떤 버튼도 강조하지 않는다.
 * - 분석 가능한 학습 상태면 시작할 때 「이건 아직 익히는 중이에요. 같이 찾아볼게요」를 한 번만 알린다(소리 설정을 따른다).
 * - 402 직접 선택 · 대기로 바뀌면 이전 강조를 먼저 지운다. 402에는 후보 이름 · 위치 · 번호를 넘기지 않는다.
 * - 204 확인 전에는 대기 · 직접 선택 응답도 받지 않는다(204를 그대로 두고 표시 · 발화 · 강조 0건).
 * - 같은 안내를 다시 받으면(같은 종류 · 같은 문장) 다시 읽지 않는다. 같은 문장이라도 화면에 보일 것이 바뀌면
 *   (후보 번호, 「다시 해 볼게요」 버튼 유무) 화면은 새로 그리고 읽지는 않는다. 무음이면 어떤 안내도 읽지 않는다.
 * - 화면에서 지웠다고 알리면([cleared]) 보인 기록만 비운다. 같은 안내를 다시 받으면 다시 그리되, 같은 문장은 다시 읽지 않는다.
 * - 끝내면([stop]) 테두리뿐 아니라 대기 · 직접 선택 말풍선도 지운다. 끝난 뒤에는 아무것도 보이거나 읽지 않는다.
 */
class BaeminGuideFlow(private val soundOn: () -> Boolean) {
    private val start = StartCardFlow()
    private var learningSpoken = false
    private var lastShown: String? = null
    private var lastSpoken: String? = null
    private var highlighting = false
    /** 대기 · 직접 선택 말풍선이 떠 있는지. 끝낼 때 지운다. */
    private var bubbleShown = false
    private var stopped = false

    /** 강조해도 되는지. 204에서 「네, 맞아요」를 받았을 때만 true. */
    val confirmed: Boolean get() = start.isConfirmed && !stopped

    /** 목표를 알아들었다. 배민 화면이면 204, 아니면 206을 띄운다. [learning]이면 학습 중 안내를 한 번 붙인다. */
    fun begin(inTargetApp: Boolean, learning: Boolean): List<BaeminEffect> {
        stopped = false
        learningSpoken = false
        lastShown = null
        lastSpoken = null
        highlighting = false
        bubbleShown = false
        val step = start.begin(inTargetApp, learning) as? StartStep.Card ?: return emptyList()
        val effects = mutableListOf<BaeminEffect>(BaeminEffect.ShowStart(step.card, step.learningNotice))
        if (step.learningNotice && !learningSpoken) {
            learningSpoken = true
            if (soundOn()) effects += BaeminEffect.Speak(LEARNING)
        }
        return effects
    }

    /** 204 「네, 맞아요」. 두 번째부터는 무시한다. */
    fun confirm(): Boolean = !stopped && start.confirm() == StartStep.FirstGuide

    /** 서버가 후보 [idx]를 강조하라고 했다. 확인 전이면 강조하지 않는다. */
    fun highlight(step: String, idx: Int, line: String): List<BaeminEffect> {
        if (!confirmed) return emptyList()
        highlighting = true
        bubbleShown = false
        // 후보 번호가 바뀌면 새로 그린다. 읽기는 같은 단계 · 같은 문장이면 한 번만.
        return show("highlight:$step:$idx", "highlight:$step", line, BaeminEffect.Highlight(step, idx, line))
    }

    /** 402 직접 선택. 이전 강조를 지우고 후보 없이 카드만 보인다. */
    fun directPick(line: String?, canRetry: Boolean): List<BaeminEffect> {
        if (!confirmed) return emptyList()
        val text = line?.takeIf { it.isNotBlank() } ?: DIRECT
        // 「다시 해 볼게요」 유무가 바뀌면 새로 그린다. 같은 문장은 다시 읽지 않는다.
        return clear().also { bubbleShown = true } +
            show("direct:$canRetry", "direct", text, BaeminEffect.DirectPick(text, canRetry))
    }

    /** 대기. 이전 강조를 지우고 대기 카드만 보인다. */
    fun waiting(line: String?): List<BaeminEffect> {
        if (!confirmed) return emptyList()
        val text = line?.takeIf { it.isNotBlank() } ?: WAITING
        return clear().also { bubbleShown = true } + show("waiting", "waiting", text, BaeminEffect.Waiting(text))
    }

    /**
     * 테두리 · 말풍선을 화면에서 지웠다(「강조 지우기」, 화면이 바뀜 등). 보인 기록만 비운다.
     * 그래서 같은 대기 · 직접 선택을 다시 받으면 다시 그린다. 읽은 기록은 남겨 같은 문장을 또 읽지 않는다.
     */
    fun cleared() {
        lastShown = null
        highlighting = false
        bubbleShown = false
    }

    /** 안내를 끝냈다. 이 뒤의 응답은 모두 무시한다. */
    fun stop(): List<BaeminEffect> {
        if (stopped) return emptyList()
        stopped = true
        val bubble = bubbleShown
        bubbleShown = false
        // 테두리든 말풍선이든 떠 있던 것을 한 번 지운다.
        return clear().ifEmpty { if (bubble) listOf(BaeminEffect.ClearHighlight) else emptyList() }
    }

    private fun clear(): List<BaeminEffect> {
        if (!highlighting) return emptyList()
        highlighting = false
        return listOf(BaeminEffect.ClearHighlight)
    }

    /**
     * 화면에 보일 것([shownKey])이 같으면 그리지도 읽지도 않는다. 다르면 그린다.
     * 읽기는 [spokenKey]와 문장이 처음일 때만, 소리가 켜져 있을 때만 한다.
     */
    private fun show(shownKey: String, spokenKey: String, line: String, effect: BaeminEffect): List<BaeminEffect> {
        val shown = "$shownKey|$line"
        if (shown == lastShown) return emptyList()
        lastShown = shown
        val effects = mutableListOf(effect)
        val spoken = "$spokenKey|$line"
        if (spoken != lastSpoken && soundOn()) {
            lastSpoken = spoken
            effects += BaeminEffect.Speak(line)
        }
        return effects
    }

    companion object {
        const val LEARNING = "이건 아직 익히는 중이에요. 같이 찾아볼게요"
        const val DIRECT = "직접 골라 주세요"
        const val WAITING = "화면을 살펴보고 있어요. 잠깐만 기다려 주세요" // 화면 설계 확정판 v1.2 공통 상태 PROCESSING
    }
}
