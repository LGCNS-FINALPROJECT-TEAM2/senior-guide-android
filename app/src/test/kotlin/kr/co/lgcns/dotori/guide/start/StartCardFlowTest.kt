package kr.co.lgcns.dotori.guide.start

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartCardFlowTest {
    private val flow = StartCardFlow()

    @Test fun inTargetAppConfirmsOnceWith204ThenFirstGuide() {
        assertEquals(StartStep.Card(StartCard.CONFIRM, learningNotice = false), flow.begin(inTargetApp = true, learning = false))
        assertFalse(flow.isConfirmed)
        assertEquals(StartStep.FirstGuide, flow.confirm())
        assertTrue(flow.isConfirmed)
        assertEquals(StartStep.Ignored, flow.confirm())
    }

    @Test fun fromHomeOrAnotherApp206OpensAndNever204Again() {
        assertEquals(StartStep.Card(StartCard.OPEN_APP, false), flow.begin(inTargetApp = false, learning = false))
        assertEquals(StartStep.Opening, flow.openApp())
        assertFalse("앱을 여는 중에는 강조하지 않는다", flow.isConfirmed)
        assertEquals(StartStep.FirstGuide, flow.targetAppShown())
        assertTrue(flow.isConfirmed)
        assertEquals("206을 거치면 204를 다시 묻지 않는다", StartStep.Ignored, flow.confirm())
        assertEquals(StartStep.Ignored, flow.openApp())
    }

    @Test fun learningNoticeIsShownOnceBeforeConfirmation() {
        assertEquals(StartStep.Card(StartCard.CONFIRM, learningNotice = true), flow.begin(true, learning = true))
        assertEquals(StartStep.Card(StartCard.EDIT, learningNotice = false), flow.edit())
        assertEquals(StartStep.Card(StartCard.CONFIRM, learningNotice = false), flow.edited(inTargetApp = true))
        assertEquals(StartStep.FirstGuide, flow.confirm())
    }

    @Test fun learningNoticeAlsoOn206() {
        assertEquals(StartStep.Card(StartCard.OPEN_APP, learningNotice = true), flow.begin(false, learning = true))
    }

    @Test fun editKeepsAskingUntilConfirmed() {
        flow.begin(true, false)
        flow.edit()
        assertEquals("수정 중에는 「네, 맞아요」를 받지 않는다", StartStep.Ignored, flow.confirm())
        assertEquals(StartStep.Card(StartCard.CONFIRM, false), flow.edited(inTargetApp = true))
        assertEquals(StartStep.FirstGuide, flow.confirm())
        assertEquals("확인한 뒤의 수정은 306 메뉴에서", StartStep.Ignored, flow.edit())
    }

    @Test fun editFrom206CannotSkipOpeningTheApp() {
        // 석주님 재현: 206 → 수정하기 → 「네, 맞아요」만으로 앱을 열지 않고 첫 안내가 나오면 안 된다.
        flow.begin(inTargetApp = false, learning = false)
        assertEquals(StartStep.Card(StartCard.EDIT, false), flow.edit())
        assertEquals(StartStep.Ignored, flow.confirm())
        assertFalse(flow.isConfirmed)
        assertEquals("수정 뒤 206으로 돌아가 다시 확인", StartStep.Card(StartCard.OPEN_APP, false), flow.edited(inTargetApp = false))
        assertEquals(StartStep.Ignored, flow.confirm())
        assertEquals(StartStep.Opening, flow.openApp())
        assertEquals(StartStep.FirstGuide, flow.targetAppShown())
    }

    @Test fun outOfOrderEditCallsAreIgnored() {
        flow.begin(true, false)
        assertEquals("수정하기를 누르기 전의 수정 완료는 무시", StartStep.Ignored, flow.edited(inTargetApp = true))
        flow.edit()
        assertEquals("수정 중에 다시 수정하기는 무시", StartStep.Ignored, flow.edit())
        assertEquals(StartStep.Ignored, flow.openApp())
        assertFalse(flow.isConfirmed)
    }

    @Test fun cannotOpenAppFrom204OrConfirmFrom206() {
        flow.begin(true, false)
        assertEquals(StartStep.Ignored, flow.openApp())
        flow.begin(false, false)
        assertEquals(StartStep.Ignored, flow.confirm())
    }

    @Test fun firstScreenWithoutOpeningIsIgnored() {
        flow.begin(true, false)
        assertEquals(StartStep.Ignored, flow.targetAppShown())
    }

    @Test fun aNewGoalStartsFresh() {
        flow.begin(true, true)
        flow.confirm()
        assertEquals(StartStep.Card(StartCard.CONFIRM, learningNotice = true), flow.begin(true, learning = true))
        assertFalse(flow.isConfirmed)
    }
}
