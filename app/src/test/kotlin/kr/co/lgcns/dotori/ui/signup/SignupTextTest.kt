package kr.co.lgcns.dotori.ui.signup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SignupTextTest {
    @Test fun onlyDigitsAreKept() {
        assertEquals("01012345678", PhoneNumber.clean("010-1234-5678"))
        assertEquals("01012345678", PhoneNumber.clean(" 010 1234 5678 "))
        assertEquals("열한 자리까지만", "01012345678", PhoneNumber.clean("010123456789"))
        assertEquals("", PhoneNumber.clean("번호"))
    }

    /** 폰이 저절로 채워 주는 번호는 나라 번호로 시작할 때가 많다. */
    @Test fun theCountryCodeBecomesZero() {
        assertEquals("01012345678", PhoneNumber.clean("+82 10-1234-5678"))
        assertEquals("01012345678", PhoneNumber.clean("+821012345678"))
        assertEquals("01012345678", PhoneNumber.clean("+82 010-1234-5678"))
        assertEquals("010을 쓰다가 붙여 넣음", "01012345678", PhoneNumber.clean("010+82 10-1234-5678"))
    }

    @Test fun dashesAppearOnlyWhenTheNextDigitDoes() {
        assertEquals("", PhoneNumber.dashed(""))
        assertEquals("010", PhoneNumber.dashed("010"))
        assertEquals("010-1", PhoneNumber.dashed("0101"))
        assertEquals("010-1234", PhoneNumber.dashed("0101234"))
        assertEquals("010-1234-56", PhoneNumber.dashed("010123456"))
        assertEquals("010-1234-5678", PhoneNumber.dashed("01012345678"))
    }

    /** 커서의 자리. 하나라도 글의 밖을 가리키면 입력란이 멈춘다. */
    @Test fun theCursorStaysInsideTheNumber() {
        assertEquals("010- 뒤에 쓴 한 자리의 끝", 5, PhoneNumber.toDashed(4))
        assertEquals("줄 바로 뒤를 누르면 앞 세 자리의 끝", 3, PhoneNumber.fromDashed(4))
        for (length in 0..PhoneNumber.LENGTH) {
            val digits = "01012345678".take(length)
            val shown = PhoneNumber.dashed(digits)
            for (at in 0..length) {
                assertTrue("$shown $at", PhoneNumber.toDashed(at) in 0..shown.length)
                assertEquals("$shown $at", at, PhoneNumber.fromDashed(PhoneNumber.toDashed(at)))
            }
            for (at in 0..shown.length) assertTrue("$shown $at", PhoneNumber.fromDashed(at) in 0..length)
        }
    }

    @Test fun theCodeIsWrittenOneDigitAtATime() {
        assertEquals("4", SmsCode.next("", "4"))
        assertEquals("482", SmsCode.next("48", "482"))
        assertEquals("지우기", "4", SmsCode.next("48", "4"))
        assertEquals("여섯 자리까지만", "482913", SmsCode.next("482913", "4829137"))
    }

    @Test fun aPastedMessageLeavesOnlyTheCode() {
        assertEquals("482913", SmsCode.next("", "482913"))
        assertEquals("482913", SmsCode.next("", "[도토리] 인증번호 482913 을 10분 안에 써 주세요"))
        assertEquals("다른 숫자가 앞에 있음", "482913", SmsCode.next("", "3분 안에 482913 을 입력해 주세요"))
        assertEquals("몇 자리를 쓰다가 붙여 넣음", "482913", SmsCode.next("48", "483분 안에 482913 을 입력해 주세요"))
        assertEquals("482913", SmsCode.next("", "482 913"))
        assertEquals("폰이 칸을 통째로 바꿔 채움", "482913", SmsCode.next("57", "482913"))
        assertEquals("앞자리가 같아도 그대로", "482913", SmsCode.next("48", "482913"))
    }

    /** 문자를 보면서 몇 자리를 쓰다가 키보드가 권하는 번호를 누르면, 쓰던 번호 뒤에 여섯 자리가 붙는다. */
    @Test fun aWholeCodePastedAfterAFewDigitsReplacesThem() {
        assertEquals("482913", SmsCode.next("48", "48482913"))
        assertEquals("새로 받은 번호", "571204", SmsCode.next("482913", "482913571204"))
        assertEquals("빈칸까지 붙여 넣음", "571204", SmsCode.next("482913", "482913 571204"))
    }

    /** 키보드가 번호를 넣은 뒤 확정이나 커서 이동을 따로 보내도 확인은 한 번이다. 틀려서 칸을 비운 뒤에는 같은 번호도 다시 알린다. */
    @Test fun theSameCodeIsToldOnce() {
        val typing = CodeTyping("")
        assertEquals(listOf("482913", null, null), List(3) { typing.next("482913") })
        assertEquals("지우기", "48291", typing.next("48291"))
        assertEquals("다시 여섯 자리", "482913", typing.next("482913"))
        assertEquals("비운 뒤", "482913", CodeTyping("").next("482913"))
    }

    @Test fun eachDigitHasItsOwnCell() {
        assertEquals(listOf("4", "8", "2", "", "", ""), SmsCode.cells("482"))
        assertEquals("다음에 쓸 칸", 3, SmsCode.current("482"))
        assertEquals(0, SmsCode.current(""))
        assertNull("다 쓰면 커서가 없다", SmsCode.current("482913"))
    }

    @Test fun secondsAreShownAsMinutes() {
        assertEquals("8:41", timeLeft(521))
        assertEquals("10:00", timeLeft(600))
        assertEquals("0:05", timeLeft(5))
        assertEquals("0:00", timeLeft(0))
        assertEquals("늦게 불려도 음수가 보이지 않는다", "0:00", timeLeft(-3))
    }
}
