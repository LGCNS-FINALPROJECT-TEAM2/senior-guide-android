package kr.co.lgcns.dotori.ui.signup

import kr.co.lgcns.dotori.ui.signup.Agreement.AGE
import kr.co.lgcns.dotori.ui.signup.Agreement.EXTERNAL_AI
import kr.co.lgcns.dotori.ui.signup.Agreement.PRIVACY
import kr.co.lgcns.dotori.ui.signup.Agreement.SCREEN_IMAGE
import kr.co.lgcns.dotori.ui.signup.Agreement.TERMS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgreementTest {
    @Test fun allRequiredItemsAreNamedAtOnce() {
        assertEquals(setOf(TERMS, PRIVACY, EXTERNAL_AI, AGE), emptySet<Agreement>().missing())
        assertEquals("103.3", setOf(PRIVACY, EXTERNAL_AI), setOf(TERMS, AGE).missing())
        assertTrue("선택 항목은 빠져도 된다", (Agreement.entries.toSet() - SCREEN_IMAGE).missing().isEmpty())
    }

    /** 화면 이미지는 외부 인공지능에 보내는 것이라 혼자 켜질 수 없다. */
    @Test fun screenImagesNeedTheExternalAi() {
        assertEquals("이미지를 켜면 인공지능도 켜짐", setOf(EXTERNAL_AI, SCREEN_IMAGE), emptySet<Agreement>().changed(SCREEN_IMAGE, true))
        assertEquals("인공지능을 끄면 이미지도 꺼짐", setOf(TERMS), setOf(TERMS, EXTERNAL_AI, SCREEN_IMAGE).changed(EXTERNAL_AI, false))
        assertEquals("이미지만 끄면 인공지능은 그대로", setOf(EXTERNAL_AI), setOf(EXTERNAL_AI, SCREEN_IMAGE).changed(SCREEN_IMAGE, false))
        assertEquals("인공지능만 켜면 이미지는 그대로", setOf(EXTERNAL_AI), emptySet<Agreement>().changed(EXTERNAL_AI, true))
    }

    @Test fun otherItemsChangeAlone() {
        assertEquals(setOf(TERMS, AGE), setOf(TERMS).changed(AGE, true))
        assertEquals(setOf(TERMS), setOf(TERMS, AGE).changed(AGE, false))
    }
}
