package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.offset
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 작은 버튼. 화면 오른쪽 위의 「설정」 「그만하기」처럼 이 화면을 나가는 길과 목록의 「지우기」에 쓴다. 이 화면의 할 일에는 쓰지 않는다.
 * 보이는 면은 40이고 누르는 자리는 56이다. 넘치는 자리는 둘레로 나가서 줄의 높이가 그대로다.
 *
 * @param spoken TalkBack이 읽을 이름. 같은 버튼이 줄마다 있으면 「짜장면 두 그릇 시켜 줘 지우기」처럼 무엇을 지우는지까지 준다.
 * @param color 버튼의 면. 다른 앱 위(202)에서는 카드 색을 준다.
 * @param halo 뒤에 잎 그림이 있으면 바탕색을 준다. 둘레를 그 색으로 비워 잎이 버튼에 닿아 보이지 않는다.
 */
@Composable
fun DotoriSmallButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    spoken: String = label,
    color: Color = LocalDotoriColors.current.soft,
    halo: Color? = null,
) {
    val colors = LocalDotoriColors.current
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val x = DotoriTokens.SMALL_BUTTON_TOUCH_X_DP.dp
    val y = ((DotoriTokens.MIN_TOUCH_TARGET_DP - DotoriTokens.SMALL_BUTTON_HEIGHT_DP) / 2).dp
    Box(
        modifier = modifier
            .spill(x, y)
            .clickable(source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = spoken }
            .padding(x, y)
            .drawBehind {
                if (halo == null) return@drawBehind
                val ring = DotoriTokens.SMALL_BUTTON_HALO_DP.dp.toPx()
                val corner = CornerRadius(DotoriTokens.SMALL_BUTTON_CORNER_DP.dp.toPx() + ring)
                drawRoundRect(halo, Offset(-ring, -ring), Size(size.width + ring * 2, size.height + ring * 2), corner)
            }
            .clip(RoundedCornerShape(DotoriTokens.SMALL_BUTTON_CORNER_DP.dp))
            .background(if (pressed) colors.softPressed else color)
            .indication(source, ripple())
            .heightIn(min = DotoriTokens.SMALL_BUTTON_HEIGHT_DP.dp)
            .padding(horizontal = DotoriTokens.SMALL_BUTTON_PADDING_DP.dp, vertical = DotoriTokens.SMALL_BUTTON_PADDING_Y_DP.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, Modifier.clearAndSetSemantics {}, colors.ink, style = SmallLabel, maxLines = 1) }
}

private val SmallLabel = DotoriType.small.copy(lineHeight = DotoriTokens.LABEL_LINE_EM.em)

/** 차지하는 자리는 그대로 두고 둘레로 [x] · [y]만큼 넘치게 놓는다. */
private fun Modifier.spill(x: Dp, y: Dp): Modifier = layout { measurable, constraints ->
    val dx = x.roundToPx()
    val dy = y.roundToPx()
    val inner = measurable.measure(constraints.offset(2 * dx, 2 * dy))
    layout(inner.width - 2 * dx, inner.height - 2 * dy) { inner.place(-dx, -dy) }
}
