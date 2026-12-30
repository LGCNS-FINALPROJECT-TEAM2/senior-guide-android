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

    // 12/30 석주님 #104 리뷰(2d1d985 기준). 각 경우는 새 BaeminGuideFlow { true }에서 시작한다.
    @Test fun changedCandidateIsHighlightedWithoutReadingAgain() {
        val fresh = BaeminGuideFlow { true }
        fresh.begin(inTargetApp = true, learning = false)
        fresh.confirm()
        fresh.highlight("menu", 30, "메뉴를 눌러 주세요")
        assertEquals(listOf(Highlight("menu", 31, "메뉴를 눌러 주세요")), fresh.highlight("menu", 31, "메뉴를 눌러 주세요"))
        assertEquals(emptyList<BaeminEffect>(), fresh.highlight("menu", 31, "메뉴를 눌러 주세요"))
    }

    @Test fun retryButtonChangeRedrawsDirectPickWithoutReadingAgain() {
        val fresh = BaeminGuideFlow { true }
        fresh.begin(inTargetApp = true, learning = false)
        fresh.confirm()
        fresh.directPick(null, canRetry = true)
        assertEquals(listOf(DirectPick(BaeminGuideFlow.DIRECT, false)), fresh.directPick(null, canRetry = false))
    }

    @Test fun waitingAndDirectPickBefore204ChangeNothing() {
        for (response in listOf<(BaeminGuideFlow) -> List<BaeminEffect>>(
            { it.waiting(null) }, { it.directPick(null, canRetry = true) },
        )) {
            val fresh = BaeminGuideFlow { true }
            fresh.begin(inTargetApp = true, learning = false)
            assertEquals(emptyList<BaeminEffect>(), response(fresh))
            assertTrue(fresh.confirm())
        }
    }

    @Test fun stoppingDuringWaitingOrDirectPickClearsTheBubbleOnce() {
        for (response in listOf<(BaeminGuideFlow) -> List<BaeminEffect>>(
            { it.waiting(null) }, { it.directPick(null, canRetry = false) },
        )) {
            val fresh = BaeminGuideFlow { true }
            fresh.begin(inTargetApp = true, learning = false)
            fresh.confirm()
            response(fresh)
            assertEquals(listOf(ClearHighlight), fresh.stop())
            assertEquals(emptyList<BaeminEffect>(), fresh.stop())
            // 종료 뒤 늦게 들어온 응답은 화면 · 음성을 다시 띄우지 않는다.
            assertEquals(emptyList<BaeminEffect>(), response(fresh) + fresh.highlight("menu", 30, "메뉴"))
        }
    }

    @Test fun clearingAllowsTheSameWaitingToBeDrawnAgainWithoutSpeakingTwice() {
        started()
        assertEquals(listOf(Waiting(BaeminGuideFlow.WAITING), Speak(BaeminGuideFlow.WAITING)), flow.waiting(null))
        // 「강조 지우기」: 화면 표시 기록만 비운다.
        flow.cleared()
        assertEquals("다시 누르면 다시 그리고 읽지는 않는다", listOf(Waiting(BaeminGuideFlow.WAITING)), flow.waiting(null))
        assertEquals("지우지 않았으면 같은 대기는 그대로 둔다", emptyList<BaeminEffect>(), flow.waiting(null))
    }

    @Test fun clearingAfterHighlightNeedsNoSecondClearBeforeDirectPick() {
        started()
        flow.highlight("menu", 30, "메뉴를 눌러 주세요")
        flow.cleared()
        // 이미 지운 테두리는 다시 지우라고 하지 않는다.
        assertEquals(listOf(DirectPick(BaeminGuideFlow.DIRECT, false), Speak(BaeminGuideFlow.DIRECT)),
            flow.directPick(null, canRetry = false))
        flow.cleared()
        assertEquals(listOf(DirectPick(BaeminGuideFlow.DIRECT, false)), flow.directPick(null, canRetry = false))
    }
}
