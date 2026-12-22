package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/** 카드에서 사용자가 고른 버튼. 주요는 오른쪽(세로로 놓이면 위), 보조는 왼쪽(세로면 아래)이다. */
enum class Choice { Primary, Secondary }

/**
 * 공통 카드. 제목(24sp)과 본문(20sp), 아래쪽 버튼 영역으로 이뤄진다.
 * 204 확인, 206 앱 열기, 313 예매 확인, 배민 카드가 같은 틀을 쓴다. 색과 모서리는 [DotoriTokens]의 임시값이다.
 */
@Composable
fun DotoriCard(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DotoriTokens.CARD_CORNER_DP.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.padding(DotoriTokens.CARD_PADDING_DP.dp),
            verticalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                color = MaterialTheme.colorScheme.onSurface,
                style = TextStyle(
                    fontSize = DotoriTokens.TITLE_SP.sp,
                    lineHeight = DotoriTokens.TITLE_LINE_SP.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            if (body != null) {
                Text(
                    text = body,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = TextStyle(
                        fontSize = DotoriTokens.BODY_SP.sp,
                        lineHeight = DotoriTokens.BODY_LINE_SP.sp,
                    ),
                )
            }
            actions()
        }
    }
}

/**
 * 두 가지 선택 버튼(예: 「수정하기」 · 「네, 맞아요」). 두 버튼 모두 높이 72dp, 사이 20dp다.
 * 글자가 버튼 한 줄에 들어가지 않으면(폰 글자를 키운 경우 등) 위아래로 놓고 사이를 12dp로 줄인다.
 * 빠르게 여러 번 눌러도 [onChoice]는 한 번만 부른다. 다음 질문으로 바뀌면 [resetKey]를 바꾼다.
 */
@Composable
fun ChoiceButtons(
    secondaryLabel: String,
    primaryLabel: String,
    onChoice: (Choice) -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
) {
    val gate = remember(resetKey) { SingleFire() }
    val minHeight = DotoriTokens.PRIMARY_BUTTON_HEIGHT_DP.dp
    val shape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp)
    val label = TextStyle(fontSize = DotoriTokens.LABEL_LARGE_SP.sp, fontWeight = FontWeight.Bold)
    val choose = { choice: Choice -> if (gate.tryFire()) onChoice(choice) }

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            OutlinedButton(
                onClick = { choose(Choice.Secondary) },
                modifier = Modifier.heightIn(min = minHeight),
                shape = shape,
            ) { Text(secondaryLabel, style = label, textAlign = TextAlign.Center) }
            Button(
                onClick = { choose(Choice.Primary) },
                modifier = Modifier.heightIn(min = minHeight),
                shape = shape,
            ) { Text(primaryLabel, style = label, textAlign = TextAlign.Center) }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val gap = DotoriTokens.BUTTON_GAP_DP.dp.roundToPx()
        val stackGap = DotoriTokens.STACKED_BUTTON_GAP_DP.dp.roundToPx()
        val heightPx = minHeight.roundToPx()
        val half = (width - gap) / 2
        val sideBySide = measurables.all { it.maxIntrinsicWidth(heightPx) <= half }

        if (sideBySide) {
            val (secondary, primary) = measurables.map {
                it.measure(Constraints(minWidth = half, maxWidth = half, minHeight = heightPx))
            }
            val height = maxOf(secondary.height, primary.height)
            layout(width, height) {
                secondary.place(0, 0)
                primary.place(width - half, 0)
            }
        } else {
            val (secondary, primary) = measurables.map {
                it.measure(Constraints(minWidth = width, maxWidth = width, minHeight = heightPx))
            }
            layout(width, primary.height + stackGap + secondary.height) {
                primary.place(0, 0)
                secondary.place(0, primary.height + stackGap)
            }
        }
    }
}

@Preview(name = "204 기본", widthDp = 360)
@Preview(name = "204 폰 글자 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun ChoiceCardPreview() {
    DotoriTheme {
        DotoriCard(title = "기차표 예매, 맞으세요?", body = "대전 · 내일 17일(목)") {
            ChoiceButtons(secondaryLabel = "수정하기", primaryLabel = "네, 맞아요", onChoice = {})
        }
    }
}
