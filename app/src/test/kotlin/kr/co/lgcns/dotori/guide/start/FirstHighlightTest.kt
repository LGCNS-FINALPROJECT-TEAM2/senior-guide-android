package kr.co.lgcns.dotori.guide.start

import kr.co.lgcns.dotori.interaction.overlay.Box
import org.junit.Assert.assertEquals
import org.junit.Test

class FirstHighlightTest {
    /** 석주님 12/22 실측: 코레일톡 7.1.5 출발 버튼 [101, 496, 472, 631], 화면 1080 × 2340. */
    private val departure = Box(101f, 496f, 472f, 631f)
    private val w = 1080f
    private val h = 2340f

    /** 시험용 최소 노출값. 실제 값은 12/23 석주님 좌표 판정과 함께 정한다. */
    private val minShown = 48f

    private fun decide(
        target: Box?,
        source: TargetSource = TargetSource.AI,
        confidence: Double? = 0.95,
        confirmed: Boolean = true,
    ) = FirstHighlight.decide(confirmed, target, source, confidence, w, h, minShown)

    @Test fun heldUntilConfirmed() {
        assertEquals(HighlightDecision.Hold(HoldReason.NOT_CONFIRMED), decide(departure, confirmed = false))
    }

    @Test fun heldWithoutPosition() {
        assertEquals(HighlightDecision.Hold(HoldReason.NO_POSITION), decide(null))
    }

    @Test fun aiAtOrAbovePointNineIsShown() {
        assertEquals(HighlightDecision.Show(departure), decide(departure, TargetSource.AI, 0.9))
        assertEquals(HighlightDecision.Show(departure), decide(departure, TargetSource.AI, 0.97))
    }

    @Test fun aiBelowPointNineIsHeldForDirectChoice() {
        assertEquals(HighlightDecision.Hold(HoldReason.LOW_CONFIDENCE), decide(departure, TargetSource.AI, 0.89))
    }

    @Test fun aiWithoutScoreIsHeldForDirectChoice() {
        assertEquals(HighlightDecision.Hold(HoldReason.LOW_CONFIDENCE), decide(departure, TargetSource.AI, null))
    }

    @Test fun connectomeSkipsTheConfidenceCheck() {
        assertEquals(HighlightDecision.Show(departure), decide(departure, TargetSource.CONNECTOME, 0.5))
        assertEquals(HighlightDecision.Show(departure), decide(departure, TargetSource.CONNECTOME, null))
    }

    @Test fun connectomeStillNeedsConfirmationAndPosition() {
        assertEquals(HighlightDecision.Hold(HoldReason.NOT_CONFIRMED), decide(departure, TargetSource.CONNECTOME, null, confirmed = false))
        assertEquals(HighlightDecision.Hold(HoldReason.NO_POSITION), decide(null, TargetSource.CONNECTOME, null))
    }

    @Test fun offScreenOrEmptyTargetIsHeld() {
        assertEquals(HighlightDecision.Hold(HoldReason.OFF_SCREEN), decide(Box(0f, 2400f, 100f, 2500f)))
        assertEquals(HighlightDecision.Hold(HoldReason.OFF_SCREEN), decide(Box(10f, 10f, 10f, 50f)))
    }

    @Test fun onePixelAtTheBottomEdgeIsHeld() {
        // 석주님 재현: [0, 2339, 400, 2500]은 화면 안에 1픽셀만 보인다.
        assertEquals(HighlightDecision.Hold(HoldReason.OFF_SCREEN), decide(Box(0f, 2339f, 400f, 2500f)))
    }

    @Test fun slimSliverAtTheSideEdgeIsHeld() {
        assertEquals(HighlightDecision.Hold(HoldReason.OFF_SCREEN), decide(Box(1060f, 900f, 1300f, 1100f)))
    }

    @Test fun pressableItemNearTheBottomIsShownRightAway() {
        // 목록 맨 아래에서 실제로 누를 수 있는 항목(예: 역 목록의 마지막 줄)은 바로 강조한다.
        val lastRow = Box(0f, 2180f, 1080f, 2340f)
        assertEquals(HighlightDecision.Show(lastRow), decide(lastRow))
        val partlyCut = Box(0f, 2250f, 1080f, 2420f)
        assertEquals("화면 안에 90픽셀이 보이면 강조", HighlightDecision.Show(partlyCut), decide(partlyCut))
    }

    @Test fun cardHeightCapIsAThirdAtNormalTextAndHalfAtDouble() {
        assertEquals(780f, CardHeightCap.maxHeight(h, 1f), 0.5f)
        assertEquals(1170f, CardHeightCap.maxHeight(h, 2f), 0.5f)
        assertEquals(1170f, CardHeightCap.maxHeight(h, 3f), 0.5f)
        assertEquals(780f, CardHeightCap.maxHeight(h, 0.85f), 0.5f)
        assertEquals(975f, CardHeightCap.maxHeight(h, 1.5f), 0.5f)
    }
}
