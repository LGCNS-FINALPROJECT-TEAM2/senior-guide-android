package kr.co.lgcns.dotori.ui.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.input.AnswerPrompt
import kr.co.lgcns.dotori.guide.input.AnswerView
import kr.co.lgcns.dotori.guide.input.GoalText
import kr.co.lgcns.dotori.guide.input.TextReason
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.ChoiceRow
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.component.SingleFire
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 202 말하기 화면의 상태(화면 명세 202: 기본 · 말하는 중 · 생각 중 · 못 알아들음). */
internal enum class VoiceState { READY, SPEAKING, THINKING, RETRY }

private val bodyStyle = DotoriType.body
private val buttonStyle = DotoriType.labelStrong

/**
 * 202 말하기. 「듣고 있어요」와 상태 한 줄, 「글자로 쓰기」 · 「그만하기」.
 * 말이 멈추면 저절로 끝난다(인식기가 결과를 준다). 상태 문장은 TalkBack이 바뀔 때마다 읽는다.
 */
@Composable
internal fun VoicePanel(state: VoiceState, onToText: () -> Unit, onStop: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp),
    ) {
        Text(
            text = stringResource(
                when (state) {
                    VoiceState.READY -> R.string.voice_ready
                    VoiceState.SPEAKING -> R.string.voice_listening
                    VoiceState.THINKING -> R.string.voice_thinking
                    VoiceState.RETRY -> R.string.voice_retry
                },
            ),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = bodyStyle,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(DotoriTokens.BUTTON_GAP_DP.dp)) {
            OutlinedButton(
                onClick = onStop,
                modifier = Modifier.heightIn(min = DotoriTokens.SECONDARY_BUTTON_HEIGHT_DP.dp),
            ) { Text(stringResource(R.string.voice_stop), style = buttonStyle) }
            Button(
                onClick = onToText,
                modifier = Modifier.heightIn(min = DotoriTokens.SECONDARY_BUTTON_HEIGHT_DP.dp),
            ) { Text(stringResource(R.string.voice_to_text), style = buttonStyle) }
        }
    }
}

/**
 * 203 글자 입력. 한 줄 입력란(높이 63dp, 세 줄까지 늘어남)과 보내기(화살표) · 말로 하기(마이크).
 * 두 버튼은 터치 영역 56dp, 아이콘 28dp다. 빈칸이면 보내지 않는다. 한 번 보내면 같은 요청에서 다시 보내지 않는다.
 * [reason]이 있으면 왜 글자로 바뀌었는지 한 줄 알린다. [canUseMic]이 false면 마이크 버튼을 두지 않는다.
 */
@Composable
internal fun TextInputBar(
    reason: TextReason?,
    canUseMic: Boolean,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
    enabled: Boolean = true,
) {
    var text by rememberSaveable(resetKey) { mutableStateOf("") }
    val gate = remember(resetKey) { SingleFire() }
    val send = { if (enabled && GoalText.clean(text) != null && gate.tryFire()) onSend(text) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        reasonText(reason)?.let {
            Text(
                text = stringResource(it),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = bodyStyle,
            )
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                enabled = enabled,
                value = text,
                onValueChange = { if (it.length <= GoalText.MAX_LENGTH) text = it },
                modifier = Modifier.weight(1f).heightIn(min = TEXT_BOX_MIN_HEIGHT_DP.dp),
                placeholder = { Text(stringResource(R.string.text_hint), style = bodyStyle) },
                textStyle = bodyStyle,
                maxLines = TEXT_BOX_MAX_LINES,
                shape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
            )
            if (canUseMic) {
                IconButton(onClick = onMic, enabled = enabled, modifier = Modifier.size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp)) {
                    Icon(
                        painter = painterResource(R.drawable.ic_mic),
                        contentDescription = stringResource(R.string.text_mic),
                        modifier = Modifier.size(ICON_DP.dp),
                    )
                }
            }
            IconButton(onClick = send, enabled = enabled, modifier = Modifier.size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_send),
                    contentDescription = stringResource(R.string.text_send),
                    modifier = Modifier.size(ICON_DP.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * 서버가 되물은 질문의 후보 버튼(07 앱 후보 · 08 할 일 후보 · 09 추가 답변).
 * 짐작해서 고르지 않는다. 사용자가 누른 후보 하나만 한 번 보낸다. 다음 질문([AnswerPrompt.key])이 오면 다시 고를 수 있다.
 * 후보가 없으면 「직접 말하기」와 「글자로 쓰기」를 둔다. 후보가 없는 질문은 사용자가 직접 답해야 해서,
 * 말이 어려운 분도 바로 글자 입력(203)으로 갈 수 있게 한다(12/22 실서버 06 오후 09-A: 후보 없이 직접 입력).
 * 되묻기 한도에 닿으면([AnswerPrompt.view], 12/22 안건 2-01) 후보가 있으면 후보 버튼만, 없으면 「잘 알아듣지 못했어요」만 보인다.
 * 그 뒤 안내를 끝내는 일은 부르는 쪽이 한다(서버 연결 #36 · #38과 함께).
 *
 * 204.3의 고르는 카드로 보인다. 후보는 화살표가 붙은 줄이라 무엇을 권하지 않고, [onClose]를 주면 오른쪽 위에 닫기가 생긴다.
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
        tori = if (view == AnswerView.END) ToriPose.Lost else ToriPose.Down,
        onClose = onClose?.let { close -> { if (closing.tryFire()) close() } },
        rows = if (view == AnswerView.END || !prompt.hasOptions) {
            null
        } else {
            {
                val icons = prompt.options.map { appIcon(it) }
                Column(Modifier.padding(top = DotoriTokens.APP_ROWS_TOP_GAP_DP.dp), Arrangement.spacedBy(DotoriTokens.APP_ROW_GAP_DP.dp)) {
                    prompt.options.forEachIndexed { i, option ->
                        ChoiceRow(option, { once { onAnswer(option) } }, appIcon = icons[i].takeIf { null !in icons })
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

private fun reasonText(reason: TextReason?): Int? = when (reason) {
    TextReason.MIC_DENIED -> R.string.text_reason_mic
    TextReason.NO_ON_DEVICE -> R.string.text_reason_device
    TextReason.VOICE_FAILED -> R.string.text_reason_voice
    TextReason.CHOSEN, null -> null
}

/** 화면 명세 공통 규칙: 한 줄 입력란 높이 63dp, 세 줄까지. 아이콘 28dp. */
private const val TEXT_BOX_MIN_HEIGHT_DP = 63f
private const val TEXT_BOX_MAX_LINES = 3
private const val ICON_DP = 28f

@Preview(name = "202 말하는 중", widthDp = 360)
@Preview(name = "202 폰 글자 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun VoicePanelPreview() {
    DotoriTheme { VoicePanel(VoiceState.SPEAKING, onToText = {}, onStop = {}) }
}

@Preview(name = "203 마이크 꺼짐", widthDp = 360)
@Preview(name = "203 폰 글자 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun TextInputBarPreview() {
    DotoriTheme { TextInputBar(reason = TextReason.MIC_DENIED, canUseMic = false, onSend = {}, onMic = {}) }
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
