package kr.co.lgcns.dotori.ui.component

import kr.co.lgcns.dotori.ui.design.DotoriTokens as T
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 견본과 같은 360 x 780dp에서 계산한다. 1px = 1dp로 놓고, 상태 표시줄 36과 내비게이션 바 46을 뺀 높이는 698이다. */
class TalkLayoutTest {
    /** 폭 [screen]인 폰의 버튼 그룹 안쪽. 글의 폭은 100%에서 왼쪽 91, 오른쪽 94(두 눈 옆의 「듣고 있어요」)다. */
    private fun cells(screen: Int = 360, left: Int = 91, right: Int = 94): TalkLayout.Cells {
        val full = screen - 2 * T.HOME_GROUP_MARGIN_DP.toInt() - 2 * T.HOME_GROUP_PADDING_DP.toInt()
        return TalkLayout.cells(
            full, gap = 6, leftNeed = left + 16, rightNeed = right + 51 + 10 + 32, rightWish = (full * T.TALK_RIGHT_RATIO).toInt(),
        )
    }

    @Test fun theListeningCellFitsItsWordsAndTheLeftTakesTheRest() {
        assertEquals(TalkLayout.Cells(left = 115, right = 187, stacked = false), cells())
    }

    @Test fun aWiderPhoneWidensBothCells() {
        val wide = cells(screen = 412)
        assertEquals(218, wide.right)
        assertEquals("두 칸과 사이가 안쪽 폭을 다 쓴다", 360, wide.left + 6 + wide.right)
    }

    @Test fun theRightCellNeverTakesRoomFromTheLeftWords() {
        val tight = cells(screen = 400, left = 125)
        assertFalse(tight.stacked)
        assertEquals("왼쪽 글이 접히지 않는 폭", 125 + 16, tight.left)
        assertTrue("바라는 폭(211)보다 좁아짐", tight.right in 187..210)
    }

    /** 폰 글자를 키우거나 폰이 좁으면 처음부터 위아래다. 두 칸 모두 폭을 다 쓴다. */
    @Test fun wordsThatDoNotFitInOneRowStack() {
        assertEquals("폰 글자 200%", TalkLayout.Cells(308, 308, stacked = true), cells(left = 155, right = 160))
        assertTrue("320dp 폰", cells(screen = 320).stacked)
        assertFalse("딱 맞음", TalkLayout.cells(full = 300, gap = 6, leftNeed = 107, rightNeed = 187, rightWish = 182).stacked)
        assertTrue("1이 모자람", TalkLayout.cells(full = 299, gap = 6, leftNeed = 107, rightNeed = 187, rightWish = 182).stacked)
    }

    private fun spaces(tori: Float = T.HOME_TORI_DP, gap: Float = T.HOME_WORDS_GAP_DP) = TalkLayout.Spaces(
        tori = tori.toInt(), toriLeast = T.TALK_TORI_LEAST_DP.toInt(), toriSeat = T.TALK_SEAT_RATIO, overlap = T.TALK_TORI_OVERLAP_DP.toInt(),
        wordsGap = gap.toInt(), bottom = T.TALK_BOTTOM_DP.toInt(), tightBottom = T.TALK_BOTTOM_TIGHT_DP.toInt(),
    )

    private fun stage(words: Int, height: Int = 698, top: Int = 56, group: Int = 68, spaces: TalkLayout.Spaces = spaces()) =
        TalkLayout.stage(height, top, words.coerceAtMost(TalkLayout.wordsRoom(height, top, group, spaces)), group, spaces)

    /** 견본의 109.1: 버튼 그룹은 646, 인사는 246에서 시작한다(상태 표시줄 36을 뺀 값과 비교). */
    @Test fun homeMatchesTheDesign() {
        val home = stage(words = 114)
        assertEquals(646 - 36, home.groupTop)
        assertEquals(246 - 36, home.wordsTop)
        assertEquals(236, home.tori)
    }

    /** 듣기 시작해 글이 짧아져도 토리와 버튼은 제자리이고, 글의 아래 끝도 그대로다. */
    @Test fun shorterWordsMoveNothingElse() {
        val before = stage(words = 114)
        val listening = stage(words = 66)
        assertEquals(before.tori, listening.tori)
        assertEquals(before.groupTop, listening.groupTop)
        assertEquals(before.wordsTop + 114, listening.wordsTop + 66)
    }

    @Test fun toriShrinksThenLeavesAsTheWordsGrow() {
        val sizes = (100..620 step 4).map { stage(words = it, group = 130).tori }
        assertEquals("자리가 있으면 그대로", 236, sizes.first())
        assertEquals("줄기만 한다", sizes.sortedDescending(), sizes)
        assertTrue("60보다 작은 토리는 없다", sizes.all { it == 0 || it >= 60 })
        assertEquals(0, sizes.last())
    }

    /** 글은 상단 바와 버튼 그룹 사이에만 있다. 넘치면 남는 높이만 쓰고 그 안에서 스크롤한다. */
    @Test fun wordsNeverCoverTheBarOrTheButtons() {
        for (words in 0..900 step 7) for (height in listOf(698, 558)) {
            val shown = words.coerceAtMost(TalkLayout.wordsRoom(height, 56, 130, spaces()))
            val placed = stage(words, height, group = 130)
            assertTrue("$words $height", placed.wordsTop >= 56)
            assertTrue("$words $height", placed.wordsTop + shown <= placed.groupTop)
            assertTrue("$words $height", placed.groupTop + 130 <= height)
        }
    }

    /** 아주 좁아도(가로로 눕힌 폰) 죽지 않고 버튼이 보인다. */
    @Test fun aVeryShortScreenKeepsTheButtons() {
        val placed = stage(words = 114, height = 150)
        assertEquals(0, placed.tori)
        assertEquals(150 - 8 - 68, placed.groupTop)
        assertEquals(0, TalkLayout.wordsRoom(100, 56, 68, spaces()))
    }

    private fun leaf(wordsTop: Int) = TalkLayout.leaf(wordsTop, gap = 14, reach = 254, least = T.LEAF_LEAST, most = T.LEAF_MOST)

    @Test fun theLeafEndsAboveTheWords() {
        assertEquals("109.1", 232 / 254f, leaf(246), .001f)
        assertEquals("알림이 있는 홈", 138 / 254f, leaf(152), .001f)
        assertEquals("글이 멀어도 로고에 닿지 않게 멈춘다", T.LEAF_MOST, leaf(400), 0f)
        assertEquals("글이 상단 바에 붙으면 두지 않는다", 0f, leaf(100), 0f)
    }
}
