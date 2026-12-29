package kr.co.lgcns.dotori.guide.baemin

import kr.co.lgcns.dotori.guide.baemin.BaeminEffect.ClearHighlight
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect.DirectPick
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect.Highlight
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect.ShowStart
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect.Speak
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect.Waiting
import kr.co.lgcns.dotori.guide.start.StartCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaeminGuideFlowTest {
    private var sound = true
    private val flow = BaeminGuideFlow { sound }
    private fun started(learning: Boolean = false) = flow.also { it.begin(inTargetApp = true, learning = learning); it.confirm() }

    @Test fun homeConfirmsOnceWith204() {
        assertEquals(listOf(ShowStart(StartCard.CONFIRM, false)), flow.begin(inTargetApp = true, learning = false))
        assertTrue(flow.confirm())
        assertFalse(flow.confirm())
    }

    @Test fun noHighlightBeforeYes() {
        flow.begin(inTargetApp = true, learning = false)
        assertEquals(emptyList<BaeminEffect>(), flow.highlight("menu", 30, "메뉴를 눌러 주세요"))
        flow.confirm()
        assertEquals(listOf(Highlight("menu", 30, "메뉴를 눌러 주세요"), Speak("메뉴를 눌러 주세요")),
            flow.highlight("menu", 30, "메뉴를 눌러 주세요"))
    }

    @Test fun learningNoticeIsReadOnceAtStart() {
        val first = flow.begin(inTargetApp = true, learning = true)
        assertEquals(listOf(ShowStart(StartCard.CONFIRM, true), Speak(BaeminGuideFlow.LEARNING)), first)
        flow.confirm()
        assertTrue(flow.highlight("menu", 30, "메뉴").none { it == Speak(BaeminGuideFlow.LEARNING) })
    }

    @Test fun mutedLearningNoticeIsShownButNotRead() {
        sound = false
        assertEquals(listOf(ShowStart(StartCard.CONFIRM, true)), flow.begin(inTargetApp = true, learning = true))
    }

    @Test fun waitingClearsHighlightAndReadsOnce() {
        started().highlight("menu", 30, "메뉴")
        assertEquals(listOf(ClearHighlight, Waiting("잠시만요"), Speak("잠시만요")), flow.waiting("잠시만요"))
        assertEquals(emptyList<BaeminEffect>(), flow.waiting("잠시만요"))
    }

    @Test fun directPickClearsHighlightWithoutCandidates() {
        started().highlight("menu", 30, "메뉴")
        val effects = flow.directPick(null, canRetry = true)
        assertEquals(listOf(ClearHighlight, DirectPick(BaeminGuideFlow.DIRECT, true), Speak(BaeminGuideFlow.DIRECT)), effects)
        assertTrue(effects.none { it is Highlight })
    }

    @Test fun sameGuideAgainIsNotReadAgain() {
        started().highlight("menu", 30, "메뉴")
        assertEquals(emptyList<BaeminEffect>(), flow.highlight("menu", 30, "메뉴"))
    }

    @Test fun mutedNeverSpeaks() {
        sound = false
        started().highlight("menu", 30, "메뉴")
        val all = flow.waiting(null) + flow.directPick(null, false) + flow.highlight("opt", 53, "옵션")
        assertTrue(all.none { it is Speak })
    }

    @Test fun waitingWithoutHighlightHasNothingToClear() {
        assertEquals(listOf(Waiting(BaeminGuideFlow.WAITING), Speak(BaeminGuideFlow.WAITING)), started().waiting(null))
    }

    @Test fun nothingAfterStop() {
        started().highlight("menu", 30, "메뉴")
        assertEquals(listOf(ClearHighlight), flow.stop())
        assertEquals(emptyList<BaeminEffect>(), flow.highlight("menu", 31, "다른 메뉴"))
        assertEquals(emptyList<BaeminEffect>(), flow.waiting(null))
        assertEquals(emptyList<BaeminEffect>(), flow.directPick(null, false))
        assertFalse(flow.confirm())
    }
}
