package kr.co.lgcns.dotori.ui.settings

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class TextSizeTest {
    /** 폰의 글자 배율이 [phone]일 때 [sp] 글자의 실제 크기(dp). */
    private fun TextSize.shown(sp: Float, phone: Float = 1f) = with(on(Density(1f, phone))) { sp.sp.toPx() }

    /** 견본의 값. 안드로이드의 큰 글자 표를 지나도 본문이 이만큼 커져야 한다. */
    @Test fun bodyGrowsToTwentyFourAndTwentyEight() {
        assertEquals("보통", 20f, TextSize.NORMAL.shown(DotoriTokens.BODY_SP), 0f)
        assertEquals("크게", 24f, TextSize.LARGE.shown(DotoriTokens.BODY_SP), .1f)
        assertEquals("아주 크게", 28f, TextSize.LARGEST.shown(DotoriTokens.BODY_SP), .1f)
    }

    /** 폰에서 이미 글자를 키운 사람에게도 「크게」는 더 커져야 한다. */
    @Test fun everySizeIsLargerThanTheOneBefore() {
        for (phone in listOf(.85f, 1f, 1.3f, 1.5f, 1.8f, 2f, 2.4f)) for (sp in listOf(DotoriTokens.SMALL_SP, DotoriTokens.BODY_SP, DotoriTokens.TITLE_SP, DotoriTokens.TITLE_LARGE_SP)) {
            val sizes = TextSize.entries.map { it.shown(sp, phone) }
            assertTrue("폰 $phone, 글자 $sp: $sizes", sizes[0] < sizes[1] && sizes[1] < sizes[2])
        }
    }

    /** 폰에서 이미 글자를 키운 사람이 「아주 크게」를 골랐을 때. 곱하기만 하면 130%에서 42와 59, 200%에서 65와 91이 되어 낱말이 끊긴다. */
    @Test fun lettersDoNotJumpWhenThePhoneIsAlreadyLarge() {
        fun largest(phone: Float) = listOf(DotoriTokens.BODY_SP, DotoriTokens.TITLE_LARGE_SP).map { TextSize.LARGEST.shown(it, phone).roundToInt() }
        assertEquals("폰 100%", listOf(28, 31), largest(1f))
        assertEquals("폰 130%", listOf(34, 38), largest(1.3f))
        assertEquals("폰 200%", listOf(38, 42), largest(2f))
    }
}
