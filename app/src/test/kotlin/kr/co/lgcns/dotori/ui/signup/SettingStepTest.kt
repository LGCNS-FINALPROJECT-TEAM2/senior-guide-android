package kr.co.lgcns.dotori.ui.signup

import org.junit.Assert.assertEquals
import org.junit.Test

/** 순서 그림. 높이와 밀어 그리는 값은 폭 360인 폰 화면에서의 dp다. */
class SettingStepTest {
    @Test fun thePhoneShowsItsTopWhenThePictureIsTallEnough() {
        assertEquals("상태 표시줄만 가린다", 30f, SettingStep.MORE.scroll(328f), 0f)
        assertEquals(30f, SettingStep.ALLOW_RESTRICTED.scroll(328f), 0f)
        assertEquals(30f, SettingStep.DOTORI.scroll(328f), 0f)
    }

    /** 글자를 키우면 그림이 낮아진다. 그래도 누를 곳은 늘 보여야 한다. */
    @Test fun aLowPictureScrollsToThePlaceToPress() {
        assertEquals("허용 버튼이 옅어지는 자리에 걸리지 않게", 39f, SettingStep.TURN_ON.scroll(328f), 0f)
        assertEquals("설치된 앱", 94f, SettingStep.INSTALLED_APPS.scroll(240f), 0f)
        assertEquals("허용", 127f, SettingStep.TURN_ON.scroll(240f), 0f)
        assertEquals("점 세 개는 맨 위라 그대로", 30f, SettingStep.MORE.scroll(240f), 0f)
    }
}
