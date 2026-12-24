package kr.co.lgcns.dotori.guide.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InputFlowTest {
    private val flow = InputFlow()

    @Test fun micDeniedOpensTextInputRightAway() {
        assertEquals(InputStep.Type(TextReason.MIC_DENIED), flow.begin(micGranted = false, onDeviceAvailable = true))
    }

    @Test fun withoutOnDeviceRecognitionItNeverListensAndOpensTextInput() {
        assertEquals(InputStep.Type(TextReason.NO_ON_DEVICE), flow.begin(micGranted = true, onDeviceAvailable = false))
    }

    @Test fun allowedMicStartsListeningWithoutAnotherTouch() {
        assertEquals(InputStep.Listen(retry = false), flow.begin(micGranted = true, onDeviceAvailable = true))
    }

    @Test fun twoMissedHearingsOpenTextInput() {
        flow.begin(true, true)
        assertEquals(InputStep.Listen(retry = true), flow.voiceFailed())
        assertEquals(InputStep.Type(TextReason.VOICE_FAILED), flow.voiceFailed())
    }

    @Test fun blankRecognitionCountsAsMissed() {
        flow.begin(true, true)
        assertEquals(InputStep.Listen(retry = true), flow.heard("   "))
        assertEquals(InputStep.Type(TextReason.VOICE_FAILED), flow.heard(null))
    }

    @Test fun sameSentenceGivesSameGoalByVoiceOrText() {
        flow.begin(true, true)
        val voice = flow.heard("  내일 대전 가는\n기차표 예매해 줘 ") as InputStep.Send
        flow.begin(false, true)
        val text = flow.typed("내일 대전 가는 기차표 예매해 줘") as InputStep.Send
        assertEquals(voice.text, text.text)
        assertEquals(InputMode.VOICE, voice.mode)
        assertEquals(InputMode.TEXT, text.mode)
    }

    @Test fun goalIsSentOnlyOncePerRequest() {
        flow.begin(true, true)
        assertEquals(InputStep.Send("기차표 예매", InputMode.VOICE), flow.heard("기차표 예매"))
        assertEquals(InputStep.Ignored, flow.typed("기차표 예매"))
        assertEquals(InputStep.Ignored, flow.heard("기차표 예매"))
        assertEquals(InputStep.Ignored, flow.voiceFailed())
        assertEquals(InputStep.Ignored, flow.chooseTyping())
    }

    @Test fun aNewRequestCanSendAgain() {
        flow.begin(true, true)
        flow.heard("기차표 예매")
        flow.begin(true, true)
        assertEquals(InputStep.Send("기차표 예매", InputMode.VOICE), flow.heard("기차표 예매"))
    }

    @Test fun emptyTextDoesNothingAndKeepsTheBox() {
        flow.begin(false, true)
        assertEquals(InputStep.Ignored, flow.typed(""))
        assertEquals(InputStep.Send("대전", InputMode.TEXT), flow.typed("대전"))
    }

    @Test fun choosingTextFromVoiceAndLosingMicBothOpenTextInput() {
        flow.begin(true, true)
        assertEquals(InputStep.Type(TextReason.CHOSEN), flow.chooseTyping())
        assertEquals(InputStep.Type(TextReason.MIC_DENIED), flow.micLost())
        assertEquals(InputStep.Type(TextReason.NO_ON_DEVICE), flow.unavailable())
    }

    @Test fun goalTextIsCleanedAndLimited() {
        assertEquals("a b", GoalText.clean(" a \n\t b "))
        assertNull(GoalText.clean("x".repeat(GoalText.MAX_LENGTH + 1)))
        assertEquals(GoalText.MAX_LENGTH, GoalText.clean("x".repeat(GoalText.MAX_LENGTH))?.length)
    }
}
