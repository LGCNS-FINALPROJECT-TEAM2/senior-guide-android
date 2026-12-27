package kr.co.lgcns.dotori.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class RowFitTest {
    /** 이름과 값이 함께 쓰는 폭 240, 둘 사이 14. 이름과 값은 한 줄로 쓴 너비와 가장 긴 낱말의 너비로 준다. */
    private fun fit(name: Pair<Int, Int>, value: Pair<Int, Int>) = RowFit.of(name.first, name.second, value.first, value.second, gap = 14, width = 240)

    @Test fun shortNamesAndValuesStayOnOneLine() {
        assertEquals("「소리」 · 「보통」", RowFit.ONE_LINE, fit(36 to 36, 32 to 32))
        assertEquals("딱 맞음", RowFit.ONE_LINE, fit(100 to 60, 126 to 80))
    }

    /** 이름이 먼저 읽혀야 해서 값부터 접는다. */
    @Test fun theValueWrapsBeforeTheName() {
        assertEquals("「영희님」 · 「카카오로 로그인」", RowFit.VALUE_WRAPS, fit(108 to 108, 180 to 110))
        assertEquals("둘 사이를 비울 수 없음", RowFit.VALUE_WRAPS, fit(100 to 60, 127 to 80))
        assertEquals("값의 가장 긴 낱말이 딱 들어감", RowFit.VALUE_WRAPS, fit(116 to 60, 180 to 110))
        assertEquals("값이 한 낱말이면 이름을 접는다", RowFit.NAME_WRAPS, fit(180 to 90, 100 to 100))
    }

    /** 어느 쪽을 접어도 낱말 가운데에서 끊기면 값을 이름 아래로 보낸다. */
    @Test fun noWordIsEverSplit() {
        assertEquals("이름의 가장 긴 낱말이 딱 들어감", RowFit.NAME_WRAPS, fit(200 to 126, 100 to 100))
        assertEquals(RowFit.BELOW, fit(200 to 127, 100 to 100))
        assertEquals("값의 가장 긴 낱말이 1 모자람", RowFit.BELOW, fit(117 to 60, 180 to 110))
        assertEquals("값 하나가 폭보다 넓음", RowFit.BELOW, fit(60 to 60, 260 to 200))
    }
}
