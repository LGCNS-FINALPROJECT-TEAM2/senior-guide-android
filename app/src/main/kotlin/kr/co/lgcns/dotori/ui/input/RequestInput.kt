package kr.co.lgcns.dotori.ui.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.input.AnswerPrompt
import kr.co.lgcns.dotori.guide.input.AnswerView
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.CandidateButton
import kr.co.lgcns.dotori.ui.component.CardKind
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.component.SingleFire
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.ToriPose

/**
 * 서버가 되물은 질문의 후보 버튼(07 앱 후보 · 08 할 일 후보 · 09 추가 답변).
 * 짐작해서 고르지 않는다. 사용자가 누른 후보 하나만 한 번 보낸다. 다음 질문([AnswerPrompt.key])이 오면 다시 고를 수 있다.
 * 후보가 없으면 「직접 말하기」와 「글자로 쓰기」를 둔다. 후보가 없는 질문은 사용자가 직접 답해야 해서,
 * 말이 어려운 분도 바로 글자 입력(203)으로 갈 수 있게 한다(12/22 실서버 06 오후 09-A: 후보 없이 직접 입력).
 * 되묻기 한도에 닿으면([AnswerPrompt.view], 12/22 안건 2-01) 후보가 있으면 후보 버튼만, 없으면 「잘 알아듣지 못했어요」만 보인다.
 * 그 뒤 안내를 끝내는 일은 부르는 쪽이 한다(서버 연결 #36 · #38과 함께).
 *
 * 204.3의 고르는 카드로 보인다. 후보는 무게가 같은 버튼이라 무엇을 권하지 않고, [onClose]를 주면 오른쪽 위에 닫기가 생긴다.
 * [appIcon]은 후보가 앱 이름일 때 폰에 설치된 아이콘을 돌려준다. 하나라도 모르면(null) 줄이 어긋나지 않게 모두 이름만 보인다.
 */
@Composable
internal fun AnswerCandidates(
    prompt: AnswerPrompt,
    onAnswer: (String) -> Unit,
    onSpeak: () -> Unit,
    onType: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
    appIcon: @Composable (String) -> Painter? = { null },
) {
    val gate = remember(prompt.key) { SingleFire() }
    val closing = remember(prompt.key) { SingleFire() }
    val once = { act: () -> Unit -> if (gate.tryFire()) act() }
    val speak = stringResource(R.string.answer_by_voice)
    val view = prompt.view
    DotoriCard(
        title = if (view == AnswerView.END) stringResource(R.string.answer_limit_end) else prompt.question,
        modifier = modifier,
        kind = if (view == AnswerView.END || !prompt.hasOptions) CardKind.Tell else CardKind.Ask,
        tori = if (view == AnswerView.END) ToriPose.Lost else ToriPose.Down,
        onClose = onClose?.let { close -> { if (closing.tryFire()) close() } },
        rows = if (view == AnswerView.END || !prompt.hasOptions) {
            null
        } else {
            {
                val icons = prompt.options.map { appIcon(it) }
                Column(Modifier.padding(top = DotoriTokens.CANDIDATE_TOP_GAP_DP.dp, bottom = DotoriTokens.CANDIDATE_BOTTOM_ROOM_DP.dp), Arrangement.spacedBy(DotoriTokens.CANDIDATE_GAP_DP.dp)) {
                    prompt.options.forEachIndexed { i, option ->
                        CandidateButton(option, { once { onAnswer(option) } }, appIcon = icons[i].takeIf { null !in icons })
                    }
                }
            }
        },
        actions = if (view != AnswerView.NORMAL) {
            null
        } else {
            {
                if (prompt.hasOptions) {
                    SingleButton(speak, { once(onSpeak) }, resetKey = prompt.key, primary = false)
                } else {
                    ChoiceButtons(
                        secondaryLabel = stringResource(R.string.voice_to_text),
                        primaryLabel = speak,
                        onChoice = { once(if (it == Choice.Primary) onSpeak else onType) },
                        resetKey = prompt.key,
                    )
                }
            }
        },
    )
}

@Preview(name = "07 앱 후보", widthDp = 360)
@Composable
private fun AnswerCandidatesPreview() {
    DotoriTheme {
        AnswerCandidates(
            prompt = AnswerPrompt("preview", "어떤 앱을 도와드릴까요?", listOf("코레일톡", "카카오톡", "배달의민족")),
            onAnswer = {},
            onSpeak = {},
            onType = {},
        )
    }
}

@Preview(name = "한도 도달 · 후보 있음(후보만)", widthDp = 360)
@Composable
private fun AnswerLimitPickPreview() {
    DotoriTheme {
        AnswerCandidates(
            prompt = AnswerPrompt("preview-limit", "어떤 앱을 도와드릴까요?", listOf("코레일톡", "배달의민족"), limitReached = true),
            onAnswer = {},
            onSpeak = {},
            onType = {},
        )
    }
}

@Preview(name = "한도 도달 · 후보 없음(잘 알아듣지 못했어요)", widthDp = 360)
@Composable
private fun AnswerLimitEndPreview() {
    DotoriTheme {
        AnswerCandidates(
            prompt = AnswerPrompt("preview-end", "어떤 앱을 도와드릴까요?", emptyList(), limitReached = true),
            onAnswer = {},
            onSpeak = {},
            onType = {},
        )
    }
}

@Preview(name = "후보 없는 질문(직접 말하기 · 글자로 쓰기)", widthDp = 360)
@Preview(name = "후보 없는 질문 폰 글자 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun AnswerNoOptionsPreview() {
    DotoriTheme {
        AnswerCandidates(
            prompt = AnswerPrompt("preview-none", "어떤 앱을 도와드릴까요?", emptyList()),
            onAnswer = {},
            onSpeak = {},
            onType = {},
        )
    }
}
