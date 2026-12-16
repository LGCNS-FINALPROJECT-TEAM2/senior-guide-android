package kr.co.lgcns.dotori.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DotoriColors = lightColorScheme(
    primary = Forest,
    surface = Cream,
    onSurface = Ink,
    onSurfaceVariant = Moss,
)

@Composable
fun DotoriTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DotoriColors,
        typography = DotoriTypography,
        content = content,
    )
}
