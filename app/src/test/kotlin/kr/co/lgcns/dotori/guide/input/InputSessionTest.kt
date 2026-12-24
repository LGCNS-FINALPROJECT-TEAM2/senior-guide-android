package kr.co.lgcns.dotori.guide.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 화면이 다시 만들어지는 경우(회전 · 글자 크기 변경)를 같은 [InputSession]을 다시 읽는 것으로 본다. */
class InputSessionTest {
    private val session = InputSession()

    @Test fun listeningStepSurvivesRecreationWithoutCountingAFailure() {
        session.moveTo(session.flow.begin(micGranted = true, onDeviceAvailable = true))
        session.moveTo(session.flow.voiceFailed())
        val attempt = session.attempt
        // 다시 만들어진 화면이 읽는 값
        assertEquals(InputStep.Listen(retry = true), session.step)
        assertEquals(attempt, session.attempt)
        // 한 번 더 못 알아들으면 203(실패 횟수가 이어진다)
        session.moveTo(session.flow.voiceFailed())
        assertEquals(InputStep.Type(TextReason.VOICE_FAILED), session.step)
    }

    @Test fun textStepKeepsItsReasonAfterRecreation() {
        session.moveTo(session.flow.begin(micGranted = false, onDeviceAvailable = true))
        assertEquals(InputStep.Type(TextReason.MIC_DENIED), session.step)
    }

    @Test fun aGoalIsSentOnlyOnceEvenAfterRecreation() {
        session.moveTo(session.flow.begin(true, true))
        val first = session.flow.heard("서울에서 대전 가는 기차표")
        session.moveTo(first)
        assertEquals(InputStep.Send("서울에서 대전 가는 기차표", InputMode.VOICE), first)
        // 회전 뒤 같은 문장이 또 들어와도 보내지 않는다
        assertEquals(InputStep.Ignored, session.flow.heard("서울에서 대전 가는 기차표"))
        assertEquals(InputStep.Ignored, session.flow.typed("서울에서 대전 가는 기차표"))
        assertEquals(first, session.step)
    }

    @Test fun ignoredKeepsTheCurrentStep() {
        session.moveTo(session.flow.begin(false, true))
        session.moveTo(session.flow.typed("   "))
        assertEquals(InputStep.Type(TextReason.MIC_DENIED), session.step)
    }

    @Test fun closingTheGuideClearsTheStep() {
        session.moveTo(session.flow.begin(true, true))
        session.clear()
        assertNull(session.step)
    }
}
