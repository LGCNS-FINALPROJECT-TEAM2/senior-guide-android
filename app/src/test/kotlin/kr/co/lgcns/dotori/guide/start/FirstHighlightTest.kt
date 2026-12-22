package kr.co.lgcns.dotori.guide.start

import kr.co.lgcns.dotori.interaction.overlay.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class FirstHighlightTest {
    /** 석주님 12/22 실측: 코레일톡 7.1.5 출발 버튼 [101, 496, 472, 631], 화면 1080 × 2340. */
    private val departure = Box(101f, 496f, 472f, 631f)
    private val w = 1080f
    private val h = 2340f

    @Test fun heldUntilConfirmed() {
        assertEquals(HighlightDecision.Hold(HoldReason.NOT_CONFIRMED), FirstHighlight.decide(false, departure, 0.95, w, h))
    }

    @Test fun heldWithoutPosition() {
        assertEquals(HighlightDecision.Hold(HoldReason.NO_POSITION), FirstHighlight.decide(true, null, 0.95, w, h))
    }

    @Test fun aiChoiceBelowPointNineIsHeld() {
        assertEquals(HighlightDecision.Hold(HoldReason.LOW_CONFIDENCE), FirstHighlight.decide(true, departure, 0.89, w, h))
        assertEquals(HighlightDecision.Show(departure), FirstHighlight.decide(true, departure, 0.9, w, h))
    }

    @Test fun responseWithoutConfidenceIsNotGatedByIt() {
        assertEquals(HighlightDecision.Show(departure), FirstHighlight.decide(true, departure, null, w, h))
    }

    @Test fun offScreenOrEmptyTargetIsHeld() {
        assertEquals(HighlightDecision.Hold(HoldReason.OFF_SCREEN), FirstHighlight.decide(true, Box(0f, 2400f, 100f, 2500f), null, w, h))
        assertEquals(HighlightDecision.Hold(HoldReason.OFF_SCREEN), FirstHighlight.decide(true, Box(10f, 10f, 10f, 50f), null, w, h))
    }

    @Test fun cardHeightCapIsAThirdAtNormalTextAndHalfAtDouble() {
        assertEquals(780f, CardHeightCap.maxHeight(h, 1f), 0.5f)
        assertEquals(1170f, CardHeightCap.maxHeight(h, 2f), 0.5f)
        assertEquals(1170f, CardHeightCap.maxHeight(h, 3f), 0.5f)
        assertEquals(780f, CardHeightCap.maxHeight(h, 0.85f), 0.5f)
        assertEquals(975f, CardHeightCap.maxHeight(h, 1.5f), 0.5f)
    }
}
