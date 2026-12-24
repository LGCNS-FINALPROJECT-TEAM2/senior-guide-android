package kr.co.lgcns.dotori.guide.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollDirectionSpeechTest {
    private var sound = true
    private val speech = ScrollDirectionSpeech { sound }

    @Test fun firstDirectionIsReadOnce() {
        assertTrue(speech.shouldSpeak("305", ScrollDirection.DOWN))
    }

    @Test fun restoringAfterScrollingTheSameWayIsSilent() {
        speech.shouldSpeak("305", ScrollDirection.DOWN)
        assertFalse(speech.shouldSpeak("305", ScrollDirection.DOWN))
        assertFalse(speech.shouldSpeak("305", ScrollDirection.DOWN))
    }

    @Test fun eachDirectionChangeIsReadOnce() {
        val said = listOf(
            ScrollDirection.DOWN, ScrollDirection.DOWN, ScrollDirection.UP, ScrollDirection.UP, ScrollDirection.DOWN,
        ).map { speech.shouldSpeak("305", it) }
        assertEquals(listOf(true, false, true, false, true), said)
    }

    @Test fun soundOffNeverReads() {
        sound = false
        assertFalse(speech.shouldSpeak("305", ScrollDirection.DOWN))
        assertFalse(speech.shouldSpeak("305", ScrollDirection.UP))
    }

    @Test fun mutedChangeIsNotReadLaterForTheSameDirection() {
        sound = false
        speech.shouldSpeak("305", ScrollDirection.DOWN)
        sound = true
        assertFalse("방향이 그대로면 소리를 켜도 다시 읽지 않음", speech.shouldSpeak("305", ScrollDirection.DOWN))
        assertTrue(speech.shouldSpeak("305", ScrollDirection.UP))
    }

    @Test fun aNewStepStartsFresh() {
        speech.shouldSpeak("305", ScrollDirection.DOWN)
        assertTrue(speech.shouldSpeak("305-train", ScrollDirection.DOWN))
    }

    @Test fun resetStartsFresh() {
        speech.shouldSpeak("305", ScrollDirection.DOWN)
        speech.reset()
        assertTrue(speech.shouldSpeak("305", ScrollDirection.DOWN))
    }
}
