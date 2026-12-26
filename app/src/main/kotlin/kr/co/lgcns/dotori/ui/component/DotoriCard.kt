package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/** 카드에서 사용자가 고른 버튼. 주요는 오른쪽(세로로 놓이면 위), 보조는 왼쪽(세로면 아래)이다. */
enum class Choice { Primary, Secondary }

/**
 * 공통 카드. 제목(24sp)과 본문(20sp), 아래쪽 버튼 영역으로 이뤄진다.
 * 204 확인, 206 앱 열기, 313 예매 확인, 배민 카드가 같은 틀을 쓴다. 색과 모서리는 [DotoriTokens]의 임시값이다.
 *
 * [maxHeight]를 주면 카드가 그 높이를 넘지 않게 본문만 카드 안에서 스크롤한다(공통 규칙 14, 화면 명세 6-1, 3.4.1.2).
 * 제목과 버튼은 상한을 넘어도 줄이지 않는다(12/22 해원님 확인). 본문은 줄 단위로 잘리고 최소 한 줄은 보인다.
 * 제목은 단어 단위로 줄을 바꾼다(「맞으세 / 요?」처럼 단어 중간에서 끊지 않게, Android 13 이상).
 * [leading]은 제목 왼쪽에 둘 그림이다(공통 규칙: 왼쪽 위 마스코트 40dp, 앱 열기 카드는 앱 아이콘 56dp).
 */
@Composable
fun DotoriCard(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    maxHeight: Dp? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit = {},
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DotoriTokens.CARD_CORNER_DP.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
    ) {
        val padding = DotoriTokens.CARD_PADDING_DP.dp
        Layout(
            modifier = Modifier.padding(padding),
            content = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp),
                ) {
                    leading?.invoke()
                    Text(
                        text = title,
                        modifier = Modifier.weight(1f).semantics { heading() },
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(
                            fontSize = DotoriTokens.TITLE_SP.sp,
                            lineHeight = DotoriTokens.TITLE_LINE_SP.sp,
                            fontWeight = FontWeight.Bold,
                            lineBreak = LineBreak.Heading,
                        ),
                    )
                }
                if (body != null) {
                    Text(
                        text = body,
                        // 상한이 있을 때만 스크롤한다(상한이 없으면 높이 제한이 없어 스크롤할 일이 없다).
                        modifier = if (maxHeight != null) Modifier.verticalScroll(rememberScrollState()) else Modifier,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = TextStyle(
                            fontSize = DotoriTokens.BODY_SP.sp,
                            lineHeight = DotoriTokens.BODY_LINE_SP.sp,
                        ),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(DotoriTokens.STACKED_BUTTON_GAP_DP.dp)) { actions() }
            },
        ) { measurables, constraints ->
            val free = constraints.copy(minHeight = 0)
            val gap = DotoriTokens.CARD_ITEM_GAP_DP.dp.roundToPx()
            val header = measurables.first().measure(free)
            val buttons = measurables.last().measure(free)
            val bodyPart = if (measurables.size == 3) measurables[1] else null
            val gaps = gap * ((if (bodyPart != null) 1 else 0) + (if (buttons.height > 0) 1 else 0))
            val body = bodyPart?.let { part ->
                if (maxHeight == null) {
                    part.measure(free)
                } else {
                    // 상한 안에서 남는 높이를 줄 단위로 내림하되 최소 한 줄은 보인다. 그래서 글자 중간에서 잘리지 않고,
                    // 버튼이 커서 본문 자리가 없을 때는 상한을 넘어 한 줄만큼 커진다(12/22 미리보기: 206 100%에서 본문이 사라짐).
                    val line = DotoriTokens.BODY_LINE_SP.sp.roundToPx().coerceAtLeast(1)
                    val room = maxHeight.roundToPx() - padding.roundToPx() * 2 - header.height - buttons.height - gaps
                    part.measure(free.copy(maxHeight = (room / line).coerceAtLeast(1) * line))
                }
            }
            val height = header.height + (body?.height ?: 0) + buttons.height + gaps
            layout(constraints.maxWidth, height) {
                var y = 0
                header.place(0, y)
                y += header.height + gap
                if (body != null) {
                    body.place(0, y)
                    y += body.height + gap
                }
                buttons.place(0, y)
            }
        }
    }
}

/**
 * 두 가지 선택 버튼(예: 「수정하기」 · 「네, 맞아요」). 두 버튼 모두 높이 72dp 이상, 사이 20dp다.
 * 기본은 한 줄에 나란히 둔다. 「코레일+ 열기」처럼 긴 글은 버튼 안에서 단어 사이로 두 줄까지 나눈다(「코레일+ / 열기」, 화면 명세 4-3).
 * 단어 가운데에서 끊어야만 들어가면(폰 글자를 키운 경우 등) 위아래로 놓고 사이를 12dp로 줄인다(12/22 해원님 확인).
 * 줄을 나누는 자리는 앱이 직접 정한다. 기기 · 미리보기마다 다른 글자 단위 줄바꿈(「열 / 기」)에 맡기지 않는다.
 * 빠르게 여러 번 눌러도 [onChoice]는 한 번만 부른다. 다음 질문으로 바뀌면 [resetKey]를 바꾼다.
 *
 * 주요 버튼을 쓸 수 없으면([primaryEnabled] false) 버튼을 흐리게 두고 [disabledReason]을 버튼 바로 위에 보인다(TalkBack도 읽음).
 * 이때 주요 버튼은 눌리지 않는다. 다시 쓸 수 있게 되면 이유를 지우고, 한 번 누르면 한 번만 부른다(12/23 석주님 리뷰 ③).
 * 두 버튼이 같은 무게면(306 「다시 듣기」 · 「수정하기」) [emphasizePrimary]를 false로 둬 둘 다 테두리 버튼으로 그린다.
 */
@Composable
fun ChoiceButtons(
    secondaryLabel: String,
    primaryLabel: String,
    onChoice: (Choice) -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
    primaryEnabled: Boolean = true,
    disabledReason: String? = null,
    emphasizePrimary: Boolean = true,
) {
    val gate = remember(resetKey) { SingleFire() }
    val minHeight = DotoriTokens.PRIMARY_BUTTON_HEIGHT_DP.dp
    val shape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp)
    val label = TextStyle(fontSize = DotoriTokens.LABEL_LARGE_SP.sp, fontWeight = FontWeight.Bold)
    val choose = { choice: Choice -> if (gate.tryFire()) onChoice(choice) }
    val measurer = rememberTextMeasurer()
    val padding = ButtonDefaults.ContentPadding
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.STACKED_BUTTON_GAP_DP.dp),
    ) {
        val reason = disabledReason?.takeIf { !primaryEnabled && it.isNotBlank() }
        if (reason != null) DisabledReason(reason)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val gap = DotoriTokens.BUTTON_GAP_DP.dp
            // 나란히 놓을 때 버튼 하나의 안쪽 글자 폭.
            val textWidthPx = with(density) {
                ((maxWidth - gap) / 2 - padding.calculateLeftPadding(direction) - padding.calculateRightPadding(direction))
                    .roundToPx().coerceAtLeast(0)
            }
            val fits = { line: String ->
                measurer.measure(text = line, style = label, softWrap = false, maxLines = 1).size.width <= textWidthPx
            }
            val secondaryText = splitLabel(secondaryLabel, fits)
            val primaryText = splitLabel(primaryLabel, fits)

            if (secondaryText != null && primaryText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    OutlinedButton(
                        onClick = { choose(Choice.Secondary) },
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = minHeight),
                        shape = shape,
                    ) { Text(secondaryText, style = label, textAlign = TextAlign.Center) }
                    PrimaryButton(
                        emphasize = emphasizePrimary,
                        onClick = { choose(Choice.Primary) },
                        enabled = primaryEnabled,
                        modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = minHeight),
                        shape = shape,
                    ) { Text(primaryText, style = label, textAlign = TextAlign.Center) }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(DotoriTokens.STACKED_BUTTON_GAP_DP.dp),
                ) {
                    PrimaryButton(
                        emphasize = emphasizePrimary,
                        onClick = { choose(Choice.Primary) },
                        enabled = primaryEnabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
                        shape = shape,
                    ) { Text(primaryLabel, style = label, textAlign = TextAlign.Center) }
                    OutlinedButton(
                        onClick = { choose(Choice.Secondary) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = minHeight),
                        shape = shape,
                    ) { Text(secondaryLabel, style = label, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

/** 채운 버튼 또는 테두리 버튼. 306처럼 두 버튼이 같은 무게면 테두리로 그린다. */
@Composable
private fun PrimaryButton(
    emphasize: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    shape: Shape,
    content: @Composable RowScope.() -> Unit,
) {
    if (emphasize) {
        Button(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, content = content)
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier, shape = shape, content = content)
    }
}

/** 주요 버튼을 쓸 수 없는 이유 한 줄. 그 버튼 바로 위에 두고, 바뀌면 TalkBack도 읽는다. */
@Composable
private fun DisabledReason(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = TextStyle(
            fontSize = DotoriTokens.BODY_SP.sp,
            lineHeight = DotoriTokens.BODY_LINE_SP.sp,
            // 어절 단위로 줄을 바꾼다(Android 13 이상). 「눌 / 러 주세요」처럼 단어 가운데에서 끊지 않게(12/24 미리보기 200%).
            lineBreak = LineBreak.Heading,
        ),
    )
}

/**
 * 버튼이 하나뿐인 카드의 버튼(404 「닫기」 등). 높이 56dp 이상, 카드 폭을 채운다.
 * 빠르게 여러 번 눌러도 [onClick]은 한 번만 부른다.
 */
@Composable
fun SingleButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
) {
    val gate = remember(resetKey) { SingleFire() }
    OutlinedButton(
        onClick = { if (gate.tryFire()) onClick() },
        modifier = modifier.fillMaxWidth().heightIn(min = DotoriTokens.SECONDARY_BUTTON_HEIGHT_DP.dp),
        shape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp),
    ) {
        Text(
            label,
            style = TextStyle(fontSize = DotoriTokens.LABEL_LARGE_SP.sp, fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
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

@Preview(name = "긴 버튼 글 100% (두 줄, 나란히)", widthDp = 360)
@Preview(name = "긴 버튼 글 200% (위아래)", widthDp = 360, fontScale = 2f)
@Composable
private fun LongLabelPreview() {
    DotoriTheme {
        ChoiceButtons(secondaryLabel = "수정하기", primaryLabel = "코레일+ 열기", onChoice = {})
    }
}
