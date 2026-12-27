package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.tori.ToriPainter
import org.junit.Assert.assertEquals
import org.junit.Test

/** 카드 창은 카드와 토리의 자리에서만 터치를 받는다. 토리의 양옆과 화면 끝 여백은 대상 앱의 것이다. */
class CardTouchTest {
    @Test fun theSpaceBesideToriBelongsToTheAppBelow() {
        // 1px = 1dp로 본 306 카드: 창 360 x 433, 여백 8, 토리 84 가운데 8은 카드 뒤에 가려짐
        val (card, tori) = CardTouch.areas(width = 360, height = 433, cardTop = 84, margin = 8, below = 8, overlap = 8)
        assertEquals(Box(8f, 84f, 352f, 425f), card)
        assertEquals("토리는 카드 윗선까지", 8f to 84f, tori.top to tori.bottom)
        assertEquals("토리의 너비만큼", 84 / ToriPainter.RATIO, tori.width, .01f)
        assertEquals("가운데", 180f, (tori.left + tori.right) / 2, .01f)
    }

    @Test fun aCardWithoutToriIsTheOnlyPlace() {
        assertEquals(listOf(Box(8f, 8f, 352f, 425f)), CardTouch.areas(width = 360, height = 433, cardTop = 8, margin = 8, below = 8, overlap = 8))
        assertEquals("그림자 자리는 카드가 아니다", 413f, CardTouch.areas(width = 360, height = 433, cardTop = 8, margin = 8, below = 20, overlap = 8).single().bottom)
    }
}
