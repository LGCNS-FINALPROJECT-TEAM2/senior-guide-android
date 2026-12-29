package kr.co.lgcns.dotori.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.ui.theme.DotoriTypography
import kr.co.lgcns.dotori.ui.theme.LightDotoriColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeReadabilityTest {
    @Test
    fun homeUsesLargeTitleDefaultBodyAndSupportingTextSizes() {
        assertEquals(28.sp, DotoriTypography.headlineMedium.fontSize)
        assertEquals(20.sp, DotoriTypography.bodyLarge.fontSize)
        assertEquals(18.sp, DotoriTypography.bodySmall.fontSize)
    }

    @Test
    fun textContrastsWithBackground() {
        fun contrast(text: Color) = (LightDotoriColors.background.luminance() + 0.05f) / (text.luminance() + 0.05f)
        assertTrue(contrast(LightDotoriColors.ink) >= 7f)
        assertTrue(contrast(LightDotoriColors.sub) >= 7f)
    }

    /** Material 컴포넌트를 그대로 써도 글자는 네 크기와 두 굵기 안에 있고, 줄 높이는 글자를 따라 커진다. */
    @Test
    fun everyMaterialStyleStaysInFourSizesAndTwoWeights() {
        val all: List<TextStyle> = with(DotoriTypography) {
            listOf(
                displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall,
                titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall,
            )
        }
        assertEquals(setOf(28.sp, 24.sp, 20.sp, 18.sp), all.map { it.fontSize }.toSet())
        assertEquals(setOf(FontWeight.Normal, FontWeight.Bold), all.map { it.fontWeight }.toSet())
        assertTrue(all.all { it.lineHeight.isEm })
    }
}
