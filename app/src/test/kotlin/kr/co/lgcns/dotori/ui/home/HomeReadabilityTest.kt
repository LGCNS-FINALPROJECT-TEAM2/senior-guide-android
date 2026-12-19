package kr.co.lgcns.dotori.ui.home

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.ui.theme.Cream
import kr.co.lgcns.dotori.ui.theme.DotoriTypography
import kr.co.lgcns.dotori.ui.theme.Forest
import kr.co.lgcns.dotori.ui.theme.Ink
import kr.co.lgcns.dotori.ui.theme.Moss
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
    fun textContrastsWithCreamBackground() {
        fun contrast(text: Color) = (Cream.luminance() + 0.05f) / (text.luminance() + 0.05f)
        assertTrue(contrast(Forest) >= 4.5f)
        assertTrue(contrast(Ink) >= 7f)
        assertTrue(contrast(Moss) >= 7f)
    }
}
