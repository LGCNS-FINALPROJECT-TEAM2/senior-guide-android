package kr.co.lgcns.dotori.ui.component

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil

/**
 * 가운데로 맞춘 글. 두 줄이 되면 상자를 가장 긴 줄에 맞춰 줄인다. [align]을 [TextAlign.Start]로 주면 왼쪽에 맞춘다(말풍선).
 * Compose는 접힌 글의 상자를 남는 폭만큼 넓게 잡아서, 그대로 두면 앞에 붙은 아이콘이나 두 눈이 글에서 멀리 떨어진다.
 */
@Composable
internal fun SnugText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Center,
) {
    val policy = remember(align) { SnugPolicy(centered = align == TextAlign.Center) }
    Layout(
        content = {
            Text(
                text, color = color, style = style, textAlign = align,
                overflow = TextOverflow.Ellipsis, maxLines = maxLines, onTextLayout = { policy.lines = it },
            )
        },
        modifier = modifier,
        measurePolicy = policy,
    )
}

private class SnugPolicy(private val centered: Boolean) : MeasurePolicy {
    /** 글을 잴 때마다 바로 채워진다. */
    var lines: TextLayoutResult? = null

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val box = measurables.first().measure(constraints.copy(minWidth = 0))
        val width = lines?.takeIf { it.lineCount > 1 }
            ?.let { l -> ceil((0 until l.lineCount).maxOf { l.getLineRight(it) - l.getLineLeft(it) }).toInt() }
            ?.coerceAtMost(box.width) ?: box.width
        return layout(width.coerceAtLeast(constraints.minWidth), box.height) { box.place(if (centered) (width - box.width) / 2 else 0, 0) }
    }

    // 버튼 그룹이 「한 줄이면 얼마나 넓은가」를 물을 때는 접히지 않은 너비로 답한다.
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = measurables.first().minIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = measurables.first().maxIntrinsicWidth(height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = measurables.first().minIntrinsicHeight(width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = measurables.first().maxIntrinsicHeight(width)
}
