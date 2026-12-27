package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 카드 · 다이얼로그 · 시트 뒤의 딤. 놓인 자리를 다 채우고 그리기만 한다(누름을 막으려면 부르는 쪽이 받는다).
 *
 * @param navigationBar 다른 앱 위면 내비게이션 바의 높이. 그 바로 위를 한 겹 더 어둡게 해서, 카드 아래 틈으로 뒤 앱의 글이
 *   잘려 보이지 않게 한다. 도토리 앱 안에서는 주지 않는다.
 * @param statusBar 오른쪽 위에 「그만하기」가 있는 화면(202)이면 상태 표시줄의 높이. 그 줄까지 한 겹 더 어둡게 한다.
 */
@Composable
fun DotoriScrim(modifier: Modifier = Modifier, navigationBar: Dp? = null, statusBar: Dp? = null) {
    val colors = LocalDotoriColors.current
    Spacer(
        modifier.fillMaxSize().drawBehind {
            drawRect(colors.dim)
            if (statusBar != null) {
                val end = (statusBar + DotoriTokens.DIM_TOP_HEIGHT_DP.dp).toPx()
                val solid = (statusBar + DotoriTokens.DIM_TOP_SOLID_DP.dp).toPx()
                val shade = Color(DotoriTokens.DIM_TOP_ARGB)
                drawRect(Brush.verticalGradient(solid / end to shade, 1f to shade.copy(alpha = 0f), endY = end), size = Size(size.width, end))
            }
            if (navigationBar == null) return@drawBehind
            val high = DotoriTokens.DIM_LOW_HEIGHT_DP.dp.toPx()
            val top = size.height - navigationBar.toPx() - high
            val fade = Brush.verticalGradient(0f to colors.dimLow.copy(alpha = 0f), DotoriTokens.DIM_LOW_STOP to colors.dimLow, startY = top, endY = top + high)
            drawRect(fade, Offset(0f, top), Size(size.width, high))
        },
    )
}
