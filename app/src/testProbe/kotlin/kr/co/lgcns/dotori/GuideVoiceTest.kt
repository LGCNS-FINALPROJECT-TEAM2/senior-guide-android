package kr.co.lgcns.dotori

import org.junit.Assert.*
import org.junit.Test

class GuideVoiceTest {
    @Test fun preserveAlternativesWithoutChangingDates() {
        val raw = listOf(" 올해 서울에서 대전 ", "올해 서울에서 대전", "", "모레 서울에서 대전")
        assertEquals(listOf("올해 서울에서 대전","모레 서울에서 대전"), speechChoices(raw))
        assertEquals(listOf("올해"), speechChoices(listOf("올해")))
    }

    @Test fun rejectOverlongAndEmptyInput() {
        assertTrue(speechChoices(listOf("   ","가".repeat(501))).isEmpty())
        assertEquals(3, speechChoices(listOf("가","나","다","라")).size)
    }
}
