package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

private val written = DotoriType.title.copy(fontWeight = FontWeight.Normal, letterSpacing = DotoriTokens.BODY_TRACKING_EM.em)

/** 화면 폭의 [ratio]배보다 커지지 않게 한 글자 크기. 폰 글자를 키워도 번호가 한 줄에 다 보인다. */
@Composable
private fun TextStyle.atMost(ratio: Float): TextStyle {
    val screen = LocalWindowInfo.current.containerSize.width
    return with(LocalDensity.current) { copy(fontSize = minOf(fontSize.toPx(), screen * ratio).toSp()) }
}

/**
 * 입력란 하나. 모습은 넷이다: 비어 있음(예시 글) · 쓰는 중(먹색 테두리와 커서) · 오류(빨간 테두리) · 쓸 수 없음(가는 선만).
 * 오류의 까닭은 입력란 위에 [ErrorLine]으로 보이고, TalkBack은 입력란을 읽을 때도 함께 읽는다. 오류여도 쓴 글은 지우지 않는다.
 *
 * @param name TalkBack이 읽을 이름. 지우기는 「휴대폰 번호 지우기」로 읽는다.
 * @param hint 비어 있을 때의 예시. 쓴 글이 아니므로 읽지 않는다.
 * @param onDone 키보드의 「완료」를 눌렀을 때. 주지 않으면 키보드가 닫힌다.
 * @param clean 쓰거나 붙여 넣은 글에서 남길 것만 고른다(휴대폰 번호의 숫자). [onValueChange]에는 고른 글이 온다.
 * @param look 보이는 모양만 바꿀 때 준다(휴대폰 번호의 줄).
 * @param contentType 폰이 저절로 채워 줄 수 있는 값이면 그 종류.
 */
@Composable
fun DotoriTextField(
    value: String,
    onValueChange: (String) -> Unit,
    name: String,
    modifier: Modifier = Modifier,
    hint: String = "",
    error: String? = null,
    enabled: Boolean = true,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    onDone: (() -> Unit)? = null,
    clean: (String) -> String = { it },
    look: VisualTransformation = VisualTransformation.None,
    contentType: ContentType? = null,
) {
    val colors = LocalDotoriColors.current
    val source = remember { MutableInteractionSource() }
    val writing by source.collectIsFocusedAsState()
    var typed by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    BasicTextField(
        // 쓰던 글과 다르면 바깥에서 온 글이다(저장해 둔 번호가 늦게 채워짐). 커서를 끝에 둬서 이어 쓰게 한다. 글만 넘기면 앞에 끼어든다.
        value = if (typed.text == value) typed else TextFieldValue(value, TextRange(value.length)),
        onValueChange = {
            val text = clean(it.text)
            // 고를 것이 없으면 그대로 둔다. 한글은 조합하는 중이라 다시 만들면 글자가 갈라진다.
            typed = if (text == it.text) it else TextFieldValue(text, TextRange(clean(it.text.take(it.selection.end)).length.coerceAtMost(text.length)))
            if (text != value) onValueChange(text)
        },
        modifier = modifier.fillMaxWidth().semantics {
            contentDescription = name
            if (error != null) error(error)
            if (contentType != null) this.contentType = contentType
        },
        enabled = enabled,
        textStyle = written.atMost(DotoriTokens.INPUT_MAX_TEXT_RATIO).copy(color = if (enabled) colors.ink else colors.sub),
        keyboardOptions = keyboard,
        keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions { onDone() },
        singleLine = true,
        visualTransformation = look,
        interactionSource = source,
        cursorBrush = SolidColor(colors.ink),
        decorationBox = { text ->
            val clearable = enabled && value.isNotEmpty()
            Row(
                modifier = Modifier
                    .inputEdge(writing, error != null, enabled, DotoriTokens.INPUT_CORNER_DP)
                    .heightIn(min = DotoriTokens.INPUT_HEIGHT_DP.dp)
                    .padding(start = DotoriTokens.INPUT_PADDING_DP.dp, end = (if (clearable) DotoriTokens.INPUT_CLEAR_INSET_DP else DotoriTokens.INPUT_PADDING_DP).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text(hint, Modifier.padding(start = DotoriTokens.INPUT_HINT_START_DP.dp).clearAndSetSemantics {}, colors.hint, style = DotoriType.body.atMost(DotoriTokens.INPUT_MAX_HINT_RATIO), maxLines = 1)
                    }
                    text()
                }
                if (clearable) ClearButton(stringResource(R.string.design_delete_item, name)) { onValueChange("") }
            }
        },
    )
}

/** 입력란의 테두리. 쓰는 중과 오류는 굵게, 쓸 수 없으면 가는 선만 남긴다. 인증번호 칸도 같은 규칙을 쓴다. */
@Composable
internal fun Modifier.inputEdge(writing: Boolean, bad: Boolean, enabled: Boolean, corner: Float): Modifier {
    val colors = LocalDotoriColors.current
    val (width, color) = when {
        !enabled -> DotoriTokens.INPUT_OFF_EDGE_DP to colors.edge
        bad -> DotoriTokens.INPUT_ACTIVE_EDGE_DP to colors.error
        writing -> DotoriTokens.INPUT_ACTIVE_EDGE_DP to colors.ink
        else -> DotoriTokens.INPUT_EDGE_DP to colors.faint
    }
    return border(width.dp, color, RoundedCornerShape(corner.dp))
}

/** 쓴 글을 모두 지운다. 보이는 동그라미는 30이고 누르는 자리는 56이다. */
@Composable
private fun ClearButton(name: String, onClick: () -> Unit) {
    val colors = LocalDotoriColors.current
    PressSurface(
        onClick = onClick, color = Color.Transparent, pressedColor = Color.Transparent, contentColor = colors.sub,
        modifier = Modifier.size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp).semantics { contentDescription = name },
        shape = CircleShape,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.size(DotoriTokens.INPUT_CLEAR_DP.dp).background(colors.softPressed, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = null, Modifier.size(DotoriTokens.INPUT_CLEAR_ICON_DP.dp))
            }
        }
    }
}

@Preview(name = "입력란", widthDp = 360)
@Preview(name = "입력란 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun TextFieldPreview() {
    DotoriTheme {
        Column(Modifier.background(LocalDotoriColors.current.background).padding(DotoriTokens.SCREEN_SIDE_DP.dp), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
            DotoriTextField("", {}, "부르는 이름", hint = "010-1234-5678")
            DotoriTextField("영희", {}, "부르는 이름")
            DotoriTextField("010-1234-56", {}, "휴대폰 번호", error = "번호를 다시 확인해 주세요")
            DotoriTextField("010-1234-5678", {}, "휴대폰 번호", enabled = false)
        }
    }
}
