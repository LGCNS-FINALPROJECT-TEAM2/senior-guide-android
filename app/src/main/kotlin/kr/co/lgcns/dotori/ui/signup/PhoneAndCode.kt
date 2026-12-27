package kr.co.lgcns.dotori.ui.signup

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.BackButton
import kr.co.lgcns.dotori.ui.component.ButtonState
import kr.co.lgcns.dotori.ui.component.DotoriEyes
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.DotoriSecondaryButton
import kr.co.lgcns.dotori.ui.component.DotoriTextField
import kr.co.lgcns.dotori.ui.component.ErrorLine
import kr.co.lgcns.dotori.ui.component.EyesMode
import kr.co.lgcns.dotori.ui.component.PressGap
import kr.co.lgcns.dotori.ui.component.ScreenTitle
import kr.co.lgcns.dotori.ui.component.dockPadding
import kr.co.lgcns.dotori.ui.component.ignoreEarlyPress
import kr.co.lgcns.dotori.ui.component.inputEdge
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/** 작은 폰에서 글자까지 크게 키웠는지. 키보드가 화면의 반을 가려 자리가 거의 없다. */
@Composable
private fun tight(): Boolean {
    val screen = LocalWindowInfo.current.containerSize.height
    return with(LocalDensity.current) { fontScale >= DotoriTokens.FORM_TIGHT_SCALE && screen.toDp() < DotoriTokens.FORM_TIGHT_HEIGHT_DP.dp }
}

/**
 * 입력 화면의 공통 레이아웃. 제목 → [note]나 안 된 까닭 → 입력란이고, [dock]은 키보드가 올라오면 그 바로 위에 붙어 늘 보인다.
 * 까닭은 입력란 위에 둔다. 아래에 두면 키보드에 가린다. 글자를 키워 자리가 모자라면 입력란 위의 간격을 줄이고,
 * 안 된 까닭까지 있어 그래도 모자라면 제목을 빼고 까닭과 입력란을 남긴다. 화면의 이름은 TalkBack에 그대로 남는다.
 */
@Composable
private fun FormScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier,
    error: String?,
    note: String? = null,
    dockGap: Float = DotoriTokens.DOCK_GAP_DP,
    dock: @Composable () -> Unit,
    field: @Composable () -> Unit,
) {
    val colors = LocalDotoriColors.current
    val tight = tight()
    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .ignoreEarlyPress()
            .semantics { isTraversalGroup = true; paneTitle = title },
    ) {
        BackButton(onBack)
        BoxWithConstraints(Modifier.weight(1f)) {
            val room = constraints.maxHeight
            val side = Modifier.padding(horizontal = DotoriTokens.SCREEN_SIDE_DP.dp)
            Layout(
                content = {
                    ScreenTitle(title)
                    Box(side) {
                        if (error != null) {
                            ErrorLine(error, Modifier.padding(top = if (tight) 0.dp else DotoriTokens.FORM_ERROR_TOP_DP.dp))
                        } else if (note != null) {
                            Text(note, Modifier.padding(top = DotoriTokens.FORM_NOTE_TOP_DP.dp), colors.sub, style = DotoriType.body)
                        }
                    }
                    Box(side) { field() }
                },
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) { measurables, constraints ->
                val (name, why, box) = measurables.map { it.measure(constraints) }
                val least = DotoriTokens.FORM_FIELD_TOP_TIGHT_DP.dp.roundToPx()
                val rest = room - why.height - box.height
                val top = if (error != null && name.height + least > rest) 0 else name.height
                val field = top + why.height + (rest - top).coerceIn(least, DotoriTokens.FORM_FIELD_TOP_DP.dp.roundToPx())
                layout(constraints.maxWidth, field + box.height) {
                    if (top > 0) name.placeRelative(0, 0)
                    why.placeRelative(0, top)
                    box.placeRelative(0, field)
                }
            }
        }
        Box(
            Modifier
                .padding(top = (if (tight) DotoriTokens.DOCK_GAP_TIGHT_DP else dockGap).dp)
                .dockPadding(if (tight) DotoriTokens.DOCK_BOTTOM_TIGHT_DP else DotoriTokens.DOCK_BOTTOM_DP),
        ) { dock() }
    }
}

/** 104에서 지금 일어난 일. 화면의 글과 버튼이 이것으로 정해진다. */
internal enum class PhoneStep(@param:StringRes val error: Int?, val editable: Boolean = true) {
    WRITING(null),
    SENDING(null),

    /** 자릿수가 모자라거나 010으로 시작하지 않는다. 쓰는 동안에는 알리지 않고 버튼을 누른 뒤에 알린다. */
    INVALID(R.string.design_phone_invalid),
    SEND_FAILED(R.string.design_phone_send_failed),

    // 더 보낼 수 없을 때. 칸을 닫고 할 수 있는 일(「다른 방법으로」) 하나만 남긴다
    DAILY_LIMIT(R.string.design_phone_daily_limit, editable = false),
    LOCKED(R.string.design_try_later, editable = false),
}

/**
 * 104 휴대폰 번호. 화면이 뜨면 바로 숫자 키보드가 올라온다. [digits]는 숫자만이고 줄(-)은 화면에서 넣는다.
 * [onSend]는 형식이 맞는지와 상관없이 부른다. 확인과 문자 보내기는 부르는 쪽이 하고 [step]으로 알려 준다.
 * 보내는 동안에는 번호가 바뀌지 않아, 문자를 받는 번호와 다음 화면에 보일 번호가 같다.
 */
@Composable
internal fun PhoneScreen(
    digits: String,
    onDigitsChange: (String) -> Unit,
    step: PhoneStep,
    onSend: () -> Unit,
    onOther: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = remember { PressGap() }
    val send = { if (digits.isNotEmpty() && step != PhoneStep.SENDING && gap.tryPass()) onSend() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(step.editable) { if (step.editable) focus.requestFocus() }
    val error = step.error?.let { stringResource(it) }
    FormScreen(
        title = stringResource(R.string.design_phone_title),
        onBack = onBack,
        modifier = modifier,
        error = error,
        dock = {
            when {
                !step.editable -> DotoriPrimaryButton(stringResource(R.string.design_other_way), { if (gap.tryPass()) onOther() }, Modifier.fillMaxWidth())
                step == PhoneStep.SENDING -> DotoriPrimaryButton(stringResource(R.string.design_wait_please), {}, Modifier.fillMaxWidth(), state = ButtonState.Waiting)
                else -> DotoriPrimaryButton(stringResource(R.string.design_phone_send), send, Modifier.fillMaxWidth(), enabled = digits.isNotEmpty())
            }
        },
    ) {
        DotoriTextField(
            value = digits,
            onValueChange = { if (step != PhoneStep.SENDING) onDigitsChange(it) },
            name = stringResource(R.string.design_phone),
            modifier = Modifier.focusRequester(focus),
            hint = stringResource(R.string.design_phone_hint),
            error = error,
            enabled = step.editable,
            keyboard = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
            onDone = send,
            clean = PhoneNumber::clean,
            look = PhoneLook,
            contentType = ContentType.PhoneNumber,
        )
    }
}

/** 숫자 사이에 줄(-)을 넣어 보인다. */
private val PhoneLook = VisualTransformation { typed ->
    TransformedText(
        AnnotatedString(PhoneNumber.dashed(typed.text)),
        object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = PhoneNumber.toDashed(offset)
            override fun transformedToOriginal(offset: Int) = PhoneNumber.fromDashed(offset)
        },
    )
}

/** 105에서 지금 일어난 일. */
internal enum class CodeStep(@param:StringRes val error: Int?, val editable: Boolean = true) {
    WRITING(null),

    /** 쓴 번호가 다르다. 부르는 쪽이 칸을 비워 첫 자리부터 다시 쓰게 한다. */
    WRONG(R.string.design_code_wrong),
    CHECKING(null),

    /** 인터넷이나 서버 때문에 확인하지 못했다. 쓴 번호는 남긴다. */
    OFFLINE(R.string.design_code_offline),

    // 더 쓸 수 없을 때. 칸을 닫고 할 수 있는 일 하나만 남긴다
    EXPIRED(R.string.design_code_expired, editable = false),
    LOCKED(R.string.design_try_later, editable = false),
}

/**
 * 105 인증번호. 여섯 자리가 차면 버튼 없이 확인하므로, 부르는 쪽이 [onCodeChange]에서 여섯 자리가 된 때를 본다. 같은 번호로는 한 번만 부른다.
 * 확인하는 동안에는 번호가 바뀌지 않는다. 버튼은 빠르게 두 번 눌러도 한 번만 부르고, 안 됐으면 다시 누를 수 있다.
 * 남은 시간은 입력란보다 작고 옅다. 줄어드는 숫자가 크면 서두르게 된다. TalkBack은 1초마다 읽지 않는다.
 *
 * @param phone 104에서 쓴 번호(숫자만).
 * @param secondsLeft 번호를 쓸 수 있는 남은 시간(초).
 * @param resendIn 다시 보낼 수 있을 때까지 남은 초. 0이면 바로 누를 수 있다.
 */
@Composable
internal fun CodeScreen(
    phone: String,
    code: String,
    onCodeChange: (String) -> Unit,
    step: CodeStep,
    secondsLeft: Int,
    onResend: () -> Unit,
    onRetry: () -> Unit,
    onOther: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    resendIn: Int = 0,
) {
    val error = step.error?.let { stringResource(it) }
    val gap = remember { PressGap() }
    val resend = { if (gap.tryPass()) onResend() }
    FormScreen(
        title = stringResource(R.string.design_code_title),
        onBack = onBack,
        modifier = modifier,
        error = error,
        note = PhoneNumber.dashed(phone),
        dockGap = if (step == CodeStep.WRITING || step == CodeStep.WRONG) DotoriTokens.TIME_ROW_TOP_DP else DotoriTokens.DOCK_GAP_DP,
        dock = {
            when (step) {
                CodeStep.EXPIRED -> DotoriPrimaryButton(stringResource(R.string.design_code_resend), resend, Modifier.fillMaxWidth())
                CodeStep.LOCKED -> DotoriPrimaryButton(stringResource(R.string.design_other_way), { if (gap.tryPass()) onOther() }, Modifier.fillMaxWidth())
                CodeStep.OFFLINE -> DotoriPrimaryButton(stringResource(R.string.design_retry), { if (gap.tryPass()) onRetry() }, Modifier.fillMaxWidth())
                CodeStep.CHECKING -> Checking()
                CodeStep.WRITING, CodeStep.WRONG -> TimeRow(secondsLeft, resendIn, resend)
            }
        },
    ) { CodeField(code, onCodeChange, error, step.editable, locked = step == CodeStep.CHECKING) }
}

/** 남은 시간과 「다시 보내기」. 글자를 키워 한 줄에 안 들어가면 위아래로 놓고, 그럴 자리도 없는 폰에서는 「다시 보내기」만 둔다. */
@Composable
private fun TimeRow(secondsLeft: Int, resendIn: Int, onResend: () -> Unit) {
    val resend = @Composable { modifier: Modifier ->
        DotoriSecondaryButton(
            label = if (resendIn > 0) stringResource(R.string.design_code_resend_in, resendIn) else stringResource(R.string.design_code_resend),
            onClick = onResend,
            modifier = modifier,
            enabled = resendIn <= 0,
        )
    }
    if (tight()) return resend(Modifier.fillMaxWidth())
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.TIME_GAP_DP.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.design_code_left, timeLeft(secondsLeft)), color = LocalDotoriColors.current.sub, style = DotoriType.small)
        resend(Modifier)
    }
}

@Composable
private fun Checking() = Row(
    modifier = Modifier.heightIn(min = DotoriTokens.MIN_TOUCH_TARGET_DP.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(DotoriTokens.TIME_GAP_DP.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    DotoriEyes(EyesMode.Waiting)
    Text(stringResource(R.string.design_code_checking), color = LocalDotoriColors.current.ink, style = DotoriType.body)
}

/**
 * 인증번호 여섯 칸. 칸은 그림이고 실제 입력란은 하나라서, 문자로 받은 번호를 붙여 넣거나 폰이 저절로 채울 수 있다.
 * TalkBack은 「인증번호 6자리, 3자리 씀」으로 이어 읽는다. 쓸 수 있는 동안에는 화면이 뜨자마자 키보드가 올라온다.
 *
 * @param locked 키보드는 그대로 두고 글만 바뀌지 않게 할 때(확인하는 중) true.
 */
@Composable
private fun CodeField(code: String, onCodeChange: (String) -> Unit, error: String?, enabled: Boolean, locked: Boolean) {
    val typing = remember(code) { CodeTyping(code) }
    val source = remember { MutableInteractionSource() }
    val writing by source.collectIsFocusedAsState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(enabled) { if (enabled) focus.requestFocus() }
    val name = stringResource(R.string.design_code)
    val state = stringResource(R.string.design_code_written, code.length)
    CompositionLocalProvider(LocalTextSelectionColors provides TextSelectionColors(Color.Transparent, Color.Transparent)) {
        BasicTextField(
            // 커서가 보이지 않으므로 늘 끝에서 이어 쓰게 한다. 글만 넘기면 이미 쓴 번호 앞에 끼어들 수 있다.
            value = TextFieldValue(code, TextRange(code.length)),
            onValueChange = { if (!locked) typing.next(it.text)?.let(onCodeChange) },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics {
                contentDescription = name
                stateDescription = state
                contentType = ContentType.SmsOtpCode
                if (error != null) error(error)
            },
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            singleLine = true,
            interactionSource = source,
            cursorBrush = SolidColor(Color.Transparent),
            decorationBox = { text ->
                Box {
                    Cells(code, writing, enabled)
                    Box(Modifier.matchParentSize().alpha(0f)) { text() }
                }
            },
        )
    }
}

@Composable
private fun Cells(code: String, writing: Boolean, enabled: Boolean) = Row(
    modifier = Modifier.clearAndSetSemantics {},
    horizontalArrangement = Arrangement.spacedBy(DotoriTokens.CODE_CELL_GAP_DP.dp),
) {
    SmsCode.cells(code).forEachIndexed { i, digit ->
        val current = enabled && writing && i == SmsCode.current(code)
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .widthIn(max = DotoriTokens.CODE_CELL_MAX_WIDTH_DP.dp)
                .fillMaxWidth()
                .inputEdge(current, bad = false, enabled, DotoriTokens.CODE_CELL_CORNER_DP)
                .height(DotoriTokens.CODE_CELL_HEIGHT_DP.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (current) Caret() else Text(digit, color = LocalDotoriColors.current.ink, style = DotoriType.title)
        }
    }
}

/** 지금 쓸 칸의 커서. 폰에서 애니메이션을 끄면 깜빡이지 않는다. */
@Composable
private fun Caret() {
    val ink = LocalDotoriColors.current.ink
    val blinking = motionAllowed()
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(blinking) {
        while (blinking) {
            delay(DotoriTokens.CARET_BLINK_MS)
            shown = !shown
        }
    }
    val height = with(LocalDensity.current) { DotoriTokens.TITLE_SP.sp.toDp() } * DotoriTokens.CARET_HEIGHT_EM
    Spacer(Modifier.size(DotoriTokens.CARET_WIDTH_DP.dp, height).drawBehind { if (shown) drawRect(ink) })
}

@Preview(name = "104.3 번호가 이상함", widthDp = 360, heightDp = 780)
@Preview(name = "104.3 번호가 이상함 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun PhonePreview() {
    DotoriTheme { PhoneScreen("010123456", {}, PhoneStep.INVALID, onSend = {}, onOther = {}, onBack = {}) }
}

@Preview(name = "105.8 다시 보내기를 기다림", widthDp = 360, heightDp = 780)
@Preview(name = "105.8 다시 보내기를 기다림 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun CodePreview() {
    DotoriTheme { CodeScreen("01012345678", "482", {}, CodeStep.WRITING, 581, onResend = {}, onRetry = {}, onOther = {}, onBack = {}, resendIn = 41) }
}
