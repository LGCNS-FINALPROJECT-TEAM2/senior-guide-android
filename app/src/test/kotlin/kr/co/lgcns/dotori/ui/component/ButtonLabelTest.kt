package kr.co.lgcns.dotori.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ButtonLabelTest {
    /** 시험용: 한 줄에 [n]글자까지 들어간다고 본다. */
    private fun width(n: Int): (String) -> Boolean = { it.length <= n }

    @Test fun shortLabelStaysOnOneLine() {
        assertEquals("수정하기", splitLabel("수정하기", width(5)))
    }

    @Test fun longLabelBreaksBetweenWordsNotInsideOne() {
        assertEquals("코레일+\n열기", splitLabel("코레일+ 열기", width(5)))
    }

    @Test fun singleWordLongerThanALineCannotSitSideBySide() {
        assertNull("「수정하 / 기」로 끊지 않고 위아래로 쌓는다", splitLabel("수정하기", width(3)))
    }

    @Test fun aWordLongerThanALineInsideAPhraseAlsoStacks() {
        assertNull(splitLabel("코레일+ 열기", width(3)))
    }

    @Test fun firstLineTakesAsManyWordsAsFit() {
        assertEquals("네, 맞아요\n확인", splitLabel("네, 맞아요 확인", width(6)))
    }

    @Test fun threeLinesAreNotAllowed() {
        assertNull(splitLabel("가 나 다", width(1)))
    }
}
