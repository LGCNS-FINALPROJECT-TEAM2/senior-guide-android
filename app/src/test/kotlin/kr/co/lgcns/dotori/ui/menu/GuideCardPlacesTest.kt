package kr.co.lgcns.dotori.ui.menu

import kr.co.lgcns.dotori.guide.menu.GuideCard
import kr.co.lgcns.dotori.guide.menu.GuideChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCardPlacesTest {
    /** 흐름이 정한 선택은 카드에 한 번씩 있어야 한다. 빠지면 갈 길이 없고, 겹치면 같은 버튼이 둘이 된다. */
    @Test fun everyChoiceHasExactlyOnePlace() = GuideCard.entries.forEach { card ->
        val places = card.places
        val shown = places.rows + listOfNotNull(places.secondary, places.primary) + if (places.close) listOf(GuideChoice.CLOSE) else emptyList()
        val expected = if (card == GuideCard.MENU) listOf(GuideChoice.END, GuideChoice.CLOSE) else card.choices
        assertEquals("$card", expected.sorted(), shown.sorted())
        assertTrue("$card", card.choices.containsAll(shown))
    }

    /** 306은 버튼 둘이다. 하던 안내로 돌아가는 일이 주요 버튼이고, 흐름에서는 닫기로 다룬다. */
    @Test fun menuHasOnlyTwoButtons() {
        val places = GuideCard.MENU.places
        assertEquals(GuideChoice.CLOSE, places.primary)
        assertEquals(GuideChoice.END, places.secondary)
        assertTrue(places.rows.isEmpty() && !places.close)
    }

    /** 안내를 끝내는 일은 권하지 않는다. 묻는 카드(310)에서는 두 버튼의 무게를 같게 둔다. */
    @Test fun endingIsNeverRecommended() = GuideCard.entries.forEach { card ->
        assertEquals("$card", card.places.primary == GuideChoice.END, card.places.equal)
    }

    /** 503은 「끝내기」를 누른 뒤의 카드라, 하려던 일인 닫기가 주요 버튼이다. */
    @Test fun closingIsTheMainThingAfterTheGuideEnded() = assertEquals(GuideChoice.CLOSE, GuideCard.ENDED.places.primary)
}
