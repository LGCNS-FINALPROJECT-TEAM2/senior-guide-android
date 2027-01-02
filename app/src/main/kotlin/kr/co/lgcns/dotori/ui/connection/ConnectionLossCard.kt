package kr.co.lgcns.dotori.ui.connection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.wait.ConnectionChoice
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect
import kr.co.lgcns.dotori.guide.wait.ConnectionLossFlow
import kr.co.lgcns.dotori.guide.wait.ConnectionPhase
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.start.startCardMaxHeight
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/**
 * 406 연결 끊김 카드(3.4.2.3). 흐름은 [ConnectionLossFlow]가 정한다.
 * 요청 중 「그만하기 / 다시 말하기」, 안내 중 「끝내기 / 다시 해 보기」. 누름은 [card]의 key로 한 번만 넘긴다.
 * 모양은 공통 카드([DotoriCard] · [ChoiceButtons])를 그대로 써서 확정 디자인(#101)과 합칠 때 함께 바뀐다.
 */
@Composable
internal fun ConnectionLossCardView(
    card: ConnectionEffect.Card,
    onChoice: (key: Int, choice: ConnectionChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    DotoriCard(title = card.title, body = card.body, modifier = modifier, maxHeight = startCardMaxHeight()) {
        ChoiceButtons(
            secondaryLabel = label(card.secondary),
            primaryLabel = label(card.primary),
            onChoice = { onChoice(card.key, if (it == Choice.Primary) card.primary else card.secondary) },
            resetKey = card.key,
        )
    }
}

/** 계속할 수 있는 끊김의 배너 한 줄. 진척도 아래에 둔다. TalkBack도 같은 문장을 읽는다. */
@Composable
internal fun ConnectionBanner(line: String, modifier: Modifier = Modifier) {
    Text(
        text = line,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = TextStyle(
            fontSize = DotoriTokens.BODY_SP.sp,
            lineHeight = DotoriTokens.BODY_LINE_SP.sp,
            lineBreak = LineBreak.Paragraph,
        ),
    )
}

@Composable
private fun label(choice: ConnectionChoice): String = stringResource(
    when (choice) {
        ConnectionChoice.STOP_REQUEST -> R.string.connection_stop_request
        ConnectionChoice.SPEAK_AGAIN -> R.string.connection_speak_again
        ConnectionChoice.END_GUIDE -> R.string.connection_end
        ConnectionChoice.TRY_AGAIN -> R.string.connection_try_again
    },
)

private fun previewCard(phase: ConnectionPhase): ConnectionEffect.Card =
    ConnectionLossFlow { false }.lost(phase, canContinue = false).filterIsInstance<ConnectionEffect.Card>().single()

@Preview(name = "406 요청 중", widthDp = 360, heightDp = 780)
@Preview(name = "406 요청 중 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun RequestingPreview() {
    DotoriTheme { ConnectionLossCardView(previewCard(ConnectionPhase.REQUESTING), onChoice = { _, _ -> }) }
}

@Preview(name = "406 안내 중", widthDp = 360, heightDp = 780)
@Preview(name = "406 안내 중 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun GuidingPreview() {
    DotoriTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ConnectionLossCardView(previewCard(ConnectionPhase.GUIDING), onChoice = { _, _ -> })
            ConnectionBanner(ConnectionLossFlow.BANNER)
        }
    }
}
