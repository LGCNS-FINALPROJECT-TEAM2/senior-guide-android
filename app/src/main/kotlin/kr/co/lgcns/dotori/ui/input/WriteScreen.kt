package kr.co.lgcns.dotori.ui.input

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.input.GoalText
import kr.co.lgcns.dotori.guide.input.TextReason
import kr.co.lgcns.dotori.ui.component.BackButton
import kr.co.lgcns.dotori.ui.component.PressSurface
import kr.co.lgcns.dotori.ui.component.SingleFire
import kr.co.lgcns.dotori.ui.component.ignoreEarlyPress
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.component.talkSurface
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 203 글자로 쓰기. 어디서 불러도 도토리 앱 안의 화면이다(다른 앱 위에는 키보드를 띄우지 않는다). 열리면 바로 쓸 수 있게 키보드가 올라온다.
 * 위에서부터 뒤로, 제목, 글자로 바뀐 까닭([reason]), 예시이고 입력란([TextInputBar])은 키보드 바로 위에 있다.
 * 자리가 모자라면 입력란이 먼저 높이를 갖고 그 위의 글이 스크롤된다([BarFirst]).
 * 토리와 잎은 두지 않는다. 키보드가 올라오면 글을 읽을 자리밖에 남지 않는다.
 *
 * @param example 말할 거리. 빈 글이면 두지 않는다.
 */
@Composable
internal fun WriteScreen(
    reason: TextReason?,
    canUseMic: Boolean,
    onSend: (String) -> Unit,
    onMic: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
    enabled: Boolean = true,
    example: String = stringResource(R.string.design_example),
) {
    val colors = LocalDotoriColors.current
    val focus = remember { FocusRequester() }
    // 앱이 막 열리는 중이면(토리 버튼에서 왔는데 마이크가 꺼져 있음) 창이 준비된 뒤에 커서를 둬야 키보드가 올라온다.
    val ready = enabled && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(resetKey, ready) { if (ready) focus.requestFocus() }
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val below = WindowInsets.ime.add(WindowInsets(bottom = DotoriTokens.WRITE_KEYBOARD_GAP_DP.dp))
        .union(WindowInsets.navigationBars.add(WindowInsets(bottom = DotoriTokens.TALK_BOTTOM_DP.dp)))
    Surface(modifier.fillMaxSize()) {
        BarFirst(
            Modifier.windowInsetsPadding(bars.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).ignoreEarlyPress(),
            back = { BackButton(onBack) },
            bar = {
                TextInputBar(
                    reason = null, canUseMic, onSend, onMic,
                    Modifier.windowInsetsPadding(below.only(WindowInsetsSides.Bottom)).padding(horizontal = DotoriTokens.HOME_GROUP_MARGIN_DP.dp),
                    resetKey, enabled, focus,
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = DotoriTokens.HOME_WORDS_PADDING_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DotoriTokens.HOME_EXAMPLE_GAP_DP.dp),
            ) {
                Text(
                    stringResource(R.string.design_write_title).keepTogether(), Modifier.semantics { heading() },
                    color = colors.ink, style = DotoriType.titleLarge, textAlign = TextAlign.Center,
                )
                Reason(reason)
                if (example.isNotBlank()) {
                    val spoken = stringResource(R.string.design_example_spoken, example)
                    Text(
                        stringResource(R.string.design_example_line, example), Modifier.clearAndSetSemantics { contentDescription = spoken },
                        color = colors.sub, style = DotoriType.body, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 맨 아래의 [bar]가 먼저 높이를 갖고, 남는 자리에 [back]과 글을 둔다. 남는 자리가 [back]보다도 낮으면(키보드가 올라온 가로 화면)
 * 쓴 글이 잘리지 않게 [bar]만 둔다. 키보드를 닫으면 모두 돌아온다.
 */
@Composable
private fun BarFirst(modifier: Modifier, back: @Composable () -> Unit, bar: @Composable () -> Unit, words: @Composable () -> Unit) =
    Layout(listOf(back, words, bar), modifier) { (backs, texts, bars), constraints ->
        val height = constraints.maxHeight
        val input = bars.first().measure(constraints.copy(minHeight = 0))
        val top = backs.first().measure(Constraints())
        val left = height - input.height - top.height
        val text = if (left < 0) null else texts.first().measure(constraints.copy(minHeight = 0, maxHeight = left))
        layout(constraints.maxWidth, height) {
            if (text != null) {
                top.placeRelative(0, 0)
                text.placeRelative(0, top.height)
            }
            input.placeRelative(0, height - input.height)
        }
    }

/**
 * 203 글자 입력란. 왼쪽에 「말로 하기」, 오른쪽에 「보내기」가 있다. 글이 길어지면 세 줄까지 위로 늘어나고 그 뒤는 안에서 밀린다.
 * 지금 쓰는 줄은 늘 보이고, 두 버튼은 아래 줄에 맞춰 있다.
 *
 * 쓴 글이 없으면 「보내기」가 면 없이 옅은 화살표만 남고 눌리지 않는다. 한 번 보내면 같은 요청에서 다시 보내지 않는다.
 * [reason]이 있으면 왜 글자로 바뀌었는지 한 줄 알린다. [canUseMic]이 false면 마이크 버튼을 두지 않는다.
 *
 * @param focus 주면 부르는 쪽이 커서를 둘 수 있다.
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
    focus: FocusRequester? = null,
) {
    val colors = LocalDotoriColors.current
    var text by rememberSaveable(resetKey) { mutableStateOf("") }
    val gate = remember(resetKey) { SingleFire() }
    val ready = enabled && GoalText.clean(text) != null
    val send = { if (ready && gate.tryFire()) onSend(text) }
    val name = stringResource(R.string.design_write_field)

    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
        Reason(reason)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .talkSurface(colors)
                .padding(DotoriTokens.HOME_GROUP_PADDING_DP.dp)
                .semantics { isTraversalGroup = true },
            horizontalArrangement = Arrangement.spacedBy(DotoriTokens.WRITE_GAP_DP.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (canUseMic) {
                IconCell(
                    painterResource(R.drawable.ic_mic), stringResource(R.string.text_mic), onMic,
                    Modifier.semantics { traversalIndex = 2f }, enabled, size = DotoriTokens.WRITE_ICON_DP,
                )
            } else {
                Spacer(Modifier.width(DotoriTokens.WRITE_NO_MIC_DP.dp))
            }
            BasicTextField(
                value = text,
                onValueChange = { if (it.length <= GoalText.MAX_LENGTH) text = it },
                modifier = Modifier
                    .weight(1f)
                    .then(if (focus == null) Modifier else Modifier.focusRequester(focus))
                    // 비어 있을 때만 이름을 읽는다. 쓴 글이 있으면 그 글을 읽어야 한다.
                    .semantics { if (text.isEmpty()) contentDescription = name },
                enabled = enabled,
                textStyle = DotoriType.body.copy(color = if (enabled) colors.ink else colors.sub),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                maxLines = DotoriTokens.WRITE_MAX_LINES,
                cursorBrush = SolidColor(colors.ink),
            ) { field ->
                Box(
                    Modifier
                        .heightIn(min = DotoriTokens.MIN_TOUCH_TARGET_DP.dp)
                        .padding(horizontal = DotoriTokens.WRITE_TEXT_PADDING_X_DP.dp, vertical = DotoriTokens.WRITE_TEXT_PADDING_Y_DP.dp),
                    contentAlignment = Alignment.CenterStart,
                ) { field() }
            }
            IconCell(
                painterResource(R.drawable.ic_send), stringResource(R.string.text_send), send,
                Modifier.semantics { traversalIndex = 1f }, ready, size = DotoriTokens.WRITE_SEND_ICON_DP,
                color = if (ready) colors.ink else colors.ink.copy(alpha = 0f), pressedColor = colors.inkPressed, tint = if (ready) colors.onInk else colors.faint,
            )
        }
    }
}

/** 왜 글자로 바뀌었는지 한 줄. 스스로 고른 것이면 두지 않는다. */
@Composable
private fun Reason(reason: TextReason?) {
    val text = reasonText(reason) ?: return
    Text(
        text = stringResource(text).keepTogether(),
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = LocalDotoriColors.current.sub,
        style = DotoriType.body,
        textAlign = TextAlign.Center,
    )
}

/** 아이콘 하나뿐인 버튼. 누르는 자리와 면이 같고([DotoriTokens.MIN_TOUCH_TARGET_DP]) [name]은 TalkBack이 읽는다. */
@Composable
private fun IconCell(
    icon: Painter,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Float,
    color: Color = LocalDotoriColors.current.soft.copy(alpha = 0f),
    pressedColor: Color = LocalDotoriColors.current.softPressed,
    tint: Color = LocalDotoriColors.current.let { if (enabled) it.ink else it.faint },
) {
    PressSurface(
        onClick, color, pressedColor, tint,
        modifier.size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp).semantics { contentDescription = name }, enabled,
    ) { Box(contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, Modifier.size(size.dp)) } }
}

private fun reasonText(reason: TextReason?): Int? = when (reason) {
    TextReason.MIC_DENIED -> R.string.text_reason_mic
    TextReason.NO_ON_DEVICE -> R.string.text_reason_device
    TextReason.VOICE_FAILED -> R.string.text_reason_voice
    TextReason.CHOSEN, null -> null
}

@Preview(name = "203 기본", widthDp = 360, heightDp = 500)
@Preview(name = "203 폰 글자 200%", widthDp = 360, heightDp = 500, fontScale = 2f)
@Composable
private fun WriteScreenPreview() {
    DotoriTheme { WriteScreen(reason = null, canUseMic = true, onSend = {}, onMic = {}, onBack = {}) }
}

@Preview(name = "203 마이크 꺼짐", widthDp = 360)
@Preview(name = "203 마이크 꺼짐 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun TextInputBarPreview() {
    DotoriTheme { TextInputBar(reason = TextReason.MIC_DENIED, canUseMic = false, onSend = {}, onMic = {}) }
}
