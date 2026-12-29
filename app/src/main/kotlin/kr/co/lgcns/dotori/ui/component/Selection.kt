package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 스위치의 그림. 누르는 일과 읽는 이름은 줄([SwitchRow])이 맡는다. 켜짐과 꺼짐은 면의 색과 손잡이의 자리로 다르고 테두리가 없다. */
@Composable
internal fun SwitchMark(checked: Boolean, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    val on by animateFloatAsState(if (checked) 1f else 0f, tween(DotoriTokens.SWITCH_MS, easing = EaseOut), label = "switch")
    Spacer(
        modifier.size(DotoriTokens.SWITCH_WIDTH_DP.dp, DotoriTokens.SWITCH_HEIGHT_DP.dp).drawBehind {
            drawRoundRect(lerp(colors.faint, colors.working, on), cornerRadius = CornerRadius(size.height / 2))
            val thumb = DotoriTokens.SWITCH_THUMB_DP.dp.toPx() / 2
            val left = DotoriTokens.SWITCH_PADDING_DP.dp.toPx() + thumb
            drawCircle(Color(DotoriTokens.SWITCH_THUMB_ARGB), thumb, Offset(left + (size.width - 2 * left) * on, center.y))
        },
    )
}

/** 셋 가운데 하나(110.2 · 110.3). 고른 칸만 솟고 굵어진다. 글자를 키워 한 칸의 글이 접히면 칸이 모두 그 높이에 맞춰진다. */
@Composable
fun SegmentPicker(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.soft, RoundedCornerShape(DotoriTokens.SEGMENT_CORNER_DP.dp))
            .padding(DotoriTokens.SEGMENT_PADDING_DP.dp)
            .height(IntrinsicSize.Min)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(DotoriTokens.SEGMENT_PADDING_DP.dp),
    ) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = DotoriTokens.SEGMENT_CELL_HEIGHT_DP.dp)
                    .then(if (on) Modifier.raised(colors.segmentSelected) else Modifier)
                    .clip(CellShape)
                    .selectable(on, role = Role.RadioButton, onClick = { onSelect(i) })
                    .padding(horizontal = DotoriTokens.SEGMENT_CELL_PADDING_DP.dp, vertical = DotoriTokens.BUTTON_PADDING_Y_DP.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(option, color = if (on) colors.ink else colors.sub, style = if (on) DotoriType.labelStrong else DotoriType.label, textAlign = TextAlign.Center)
            }
        }
    }
}

private val CellShape = RoundedCornerShape(DotoriTokens.SEGMENT_CELL_CORNER_DP.dp)

/** 솟은 칸: 옅은 그림자와 1dp 선. */
private fun Modifier.raised(color: Color): Modifier {
    val shadow = Shadow(
        radius = DotoriTokens.SEGMENT_SHADOW_RADIUS_DP.dp, color = Color(DotoriTokens.SEGMENT_SHADOW_ARGB),
        offset = DpOffset(0.dp, DotoriTokens.SEGMENT_SHADOW_Y_DP.dp),
    )
    return dropShadow(CellShape, shadow)
        .dropShadow(CellShape, Shadow(radius = 0.dp, color = Color(DotoriTokens.SEGMENT_EDGE_ARGB), spread = 1.dp))
        .background(color, CellShape)
}

@Preview(name = "고르기", widthDp = 360)
@Preview(name = "고르기 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun SelectionPreview() {
    DotoriTheme {
        Column(Modifier.background(LocalDotoriColors.current.background).padding(DotoriTokens.CARD_PADDING_DP.dp), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
            SegmentPicker(listOf("보통", "크게", "아주 크게"), 0, onSelect = {})
            Row(horizontalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp), verticalAlignment = Alignment.CenterVertically) {
                SwitchMark(true)
                SwitchMark(false)
                DotoriSmallButton("지우기", onClick = {})
            }
        }
    }
}
