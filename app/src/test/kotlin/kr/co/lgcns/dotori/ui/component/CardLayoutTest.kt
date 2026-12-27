package kr.co.lgcns.dotori.ui.component

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLayoutTest {
    /** 카드 안쪽 304에 두 버튼. [left] · [right]는 글만의 너비다. 안쪽 여백은 왼쪽 8 이상, 오른쪽 18(줄이면 14). */
    private fun pair(left: Int, right: Int, equal: Boolean = false) = CardLayout.pair(
        left = left + 16, right = right + 36, rightLeast = right + if (equal) 16 else 28, fixed = 112, gap = 8, width = 304, equal = equal,
    )

    @Test fun theLeftButtonKeepsItsWidth() {
        assertEquals("「수정하기」 · 「네, 맞아요」", ButtonPair.FIXED, pair(72, 82))
        assertEquals("딱 맞음", ButtonPair.FIXED, pair(96, 148))
    }

    @Test fun aLabelThatWouldWrapSplitsTheRoomInHalf() {
        assertEquals("왼쪽 글이 고정 폭에 안 들어감", ButtonPair.HALF, pair(97, 82))
        assertEquals("반쪽에 딱 맞음", ButtonPair.HALF, pair(132, 120))
    }

    @Test fun whenHalfIsNotEnoughTheButtonsStack() {
        assertEquals(ButtonPair.STACKED, pair(133, 60))
        assertEquals("오른쪽은 반쪽에서도 14씩 비운다", ButtonPair.STACKED, pair(97, 121))
        assertEquals("오른쪽 글이 나머지에도 반쪽에도 안 들어감", ButtonPair.STACKED, pair(72, 149))
        assertEquals("폰 글자 200%", ButtonPair.STACKED, pair(122, 137))
    }

    @Test fun equalButtonsStartFromHalf() {
        assertEquals("고정 폭에 들어가도 반씩", ButtonPair.HALF, pair(72, 82, equal = true))
        assertEquals(ButtonPair.HALF, pair(132, 132, equal = true))
        assertEquals(ButtonPair.STACKED, pair(72, 133, equal = true))
    }

    private fun seat(card: Int, room: Int = 700) = CardLayout.seat(card, room, overlap = 8, sizes = listOf(84, 60))

    @Test fun toriShrinksThenLeavesWhenTheCardGrows() {
        assertEquals("보통", 84, seat(288))
        assertEquals("딱 맞음", 84, seat(624))
        assertEquals("작게", 60, seat(625))
        assertEquals(60, seat(648))
        assertEquals("뺌", 0, seat(649))
        assertEquals("카드가 화면을 다 씀", 0, seat(700))
    }

    /** 새로 뜬 카드는 0.6초 동안 누름을 받지 않는다. */
    @Test fun aPressRightAfterTheCardAppearsIsIgnored() {
        assertTrue("앞 화면에서 두 번 누른 것", tooEarly(shownAt = 1_000, pressedAt = 1_180))
        assertTrue(tooEarly(shownAt = 1_000, pressedAt = 1_599))
        assertFalse(tooEarly(shownAt = 1_000, pressedAt = 1_600))
    }

    /** 빠르게 두 번 누른 것은 한 번이다. [SingleFire]와 달리 잠시 뒤에는 다시 눌린다. */
    @Test fun onlyTheSecondOfTwoQuickPressesIsIgnored() {
        val gap = PressGap()
        assertEquals(listOf(true, false, false, true), listOf(1_000L, 1_150L, 1_599L, 1_600L).map { gap.tryPass(it) })
    }

    private fun lines(text: String) = text.keepTogether().split(' ')

    @Test fun wordsThatBelongTogetherStayOnOneLine() {
        assertEquals(listOf("앉으실", "자리를", "골라\u00A0주세요"), lines("앉으실 자리를 골라 주세요"))
        assertEquals(listOf("누를\u00A0곳을", "찾을\u00A0수\u00A0없어요"), lines("누를 곳을 찾을 수 없어요"))
        assertEquals(listOf("뒤로\u00A0가기로", "첫\u00A0화면에", "가\u00A0주시면", "이어서", "할게요"), lines("뒤로 가기로 첫 화면에 가 주시면 이어서 할게요"))
        assertEquals(listOf("이", "화면은", "잘\u00A0모르겠어요"), lines("이 화면은 잘 모르겠어요"))
        assertEquals("문장 가운데의 낱말은 그대로", listOf("주세요라고", "말했어요"), lines("주세요라고 말했어요"))
    }

    /** 「뒤로 가기」 뒤에만 그림이 붙고, 나머지 글은 한 글자도 달라지지 않는다. */
    @Test fun theBackArrowFollowsItsWords() {
        val shown = withBackArrow("뒤로 가기로 코레일+ 첫 화면에 가 주시면 이어서 할게요".keepTogether()).text
        assertEquals("뒤로\u00A0가기(\uFFFD)로 코레일+ 첫\u00A0화면에 가\u00A0주시면 이어서 할게요", shown.replace("\u2060", ""))
        assertEquals("인터넷이 연결되면 이어서 도와드릴게요", withBackArrow("인터넷이 연결되면 이어서 도와드릴게요").text)
    }
}
