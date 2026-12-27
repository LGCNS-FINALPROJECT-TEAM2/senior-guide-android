package kr.co.lgcns.dotori.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

/** 아직 옮기지 않은 Material 컴포넌트도 도토리의 색으로 나오게 잇는다. primary = INK, secondaryContainer = SOFT. */
private fun DotoriColors.material(dark: Boolean): ColorScheme =
    (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = ink, onPrimary = onInk, primaryContainer = soft, onPrimaryContainer = ink,
        secondary = ink, onSecondary = onInk, secondaryContainer = soft, onSecondaryContainer = ink,
        background = background, onBackground = ink,
        surface = background, onSurface = ink, surfaceVariant = soft, onSurfaceVariant = sub, surfaceTint = background,
        surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = soft,
        error = error, onError = onInk, outline = faint, outlineVariant = line,
    )

/** [dark]를 주지 않으면 폰의 어두운 화면 설정을 따른다. 다른 앱 위의 창도 같다. */
@Composable
fun DotoriTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkDotoriColors else LightDotoriColors
    CompositionLocalProvider(LocalDotoriColors provides colors) {
        MaterialTheme(colorScheme = colors.material(dark), typography = DotoriTypography, content = content)
    }
}
