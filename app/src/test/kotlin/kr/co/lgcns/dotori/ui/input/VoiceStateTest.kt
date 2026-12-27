package kr.co.lgcns.dotori.ui.input

import kr.co.lgcns.dotori.ui.component.TalkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStateTest {
    @Test fun listeningLooksTheSameBeforeAndWhileSpeaking() {
        assertEquals(TalkMode.Listening, VoiceState.READY.talkMode(asksAgain = true))
        assertEquals(TalkMode.Listening, VoiceState.SPEAKING.talkMode(asksAgain = true))
    }

    /** 마이크가 열리기 전에 「듣고 있어요」라고 하지 않는다. 그때 한 말은 들리지 않는다. */
    @Test fun openingDoesNotClaimToListen() {
        assertEquals(TalkMode.Opening, VoiceState.OPENING.talkMode(asksAgain = false))
    }

    /** 앱이 스스로 다시 듣는 동안에는 「다시 말하기」를 보이지 않는다. 누르지 않아도 이미 듣고 있다. */
    @Test fun retryAsksOnlyWhenTheScreenWaitsForAPress() {
        assertEquals(TalkMode.Missed, VoiceState.RETRY.talkMode(asksAgain = true))
        assertEquals(TalkMode.Listening, VoiceState.RETRY.talkMode(asksAgain = false))
    }

    /** 들은 말과 못 들었다는 말은 TalkBack이 스스로 알린다. 듣는 동안의 말할 거리는 마이크로 들어가므로 알리지 않는다. */
    @Test fun theExampleIsNotReadAloudWhileListening() {
        assertTrue(announced(TalkMode.Thinking, VoiceState.THINKING))
        assertTrue(announced(TalkMode.Missed, VoiceState.RETRY))
        assertTrue(announced(TalkMode.Listening, VoiceState.RETRY))
        assertFalse(announced(TalkMode.Listening, VoiceState.READY))
        assertFalse(announced(TalkMode.Listening, VoiceState.SPEAKING))
        assertFalse(announced(TalkMode.Idle, null))
    }
}
