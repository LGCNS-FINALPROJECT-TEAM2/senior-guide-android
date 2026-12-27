package kr.co.lgcns.dotori.ui.signup

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.ButtonState
import kr.co.lgcns.dotori.ui.component.CloseButton
import kr.co.lgcns.dotori.ui.component.DotoriModal
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.ErrorLine
import kr.co.lgcns.dotori.ui.component.PressSurface
import kr.co.lgcns.dotori.ui.component.cardSurface
import kr.co.lgcns.dotori.ui.component.fadeEnd
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.component.rememberEnter
import kr.co.lgcns.dotori.ui.component.rise
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 동의 항목. 순서는 화면의 순서다. [detail]이 false면 전문이 없어 화살표를 두지 않는다. */
internal enum class Agreement(@param:StringRes val label: Int, val required: Boolean = true, val detail: Boolean = true) {
    TERMS(R.string.design_agree_terms),
    PRIVACY(R.string.design_agree_privacy),
    EXTERNAL_AI(R.string.design_privacy_ai),
    AGE(R.string.design_agree_age, detail = false),
    SCREEN_IMAGE(R.string.design_privacy_image, required = false),
}

/** [item]을 켜거나 끈 뒤에 체크된 항목. 화면 이미지는 외부 인공지능에 보내는 것이라, 이미지를 켜면 인공지능도 켜지고 인공지능을 끄면 이미지도 꺼진다. */
internal fun Set<Agreement>.changed(item: Agreement, on: Boolean): Set<Agreement> = when {
    on && item == Agreement.SCREEN_IMAGE -> this + item + Agreement.EXTERNAL_AI
    !on && item == Agreement.EXTERNAL_AI -> this - item - Agreement.SCREEN_IMAGE
    on -> this + item
    else -> this - item
}

/** 아직 동의하지 않은 필수 항목. 비어 있어야 가입할 수 있다. */
internal fun Set<Agreement>.missing(): Set<Agreement> = Agreement.entries.filter { it.required && it !in this }.toSet()

/**
 * 103 약관 동의. 로그인 화면 위에 카드처럼 떠 있다. 미리 체크해 두지 않는다. 체크한 것은 부르는 쪽이 들고 있다([changed]).
 * 「동의하고 계속하기」를 눌렀는데 필수가 빠졌으면 [onAgree]를 부르지 않는다. 빠진 줄마다 테두리와 까닭이 붙고 첫 번째 줄이 보이게 밀린다.
 * TalkBack은 체크박스를 읽을 때 그 까닭도 이어 읽는다.
 *
 * @param onCheckAll 「모두 동의하기」. 선택 항목까지 모두 켜거나 끈다.
 * @param onOpen 화살표. 그 항목의 전문([TermsScreen])을 연다.
 * @param onAgree 필수를 모두 고르고 눌렀을 때만 부른다.
 * @param asked 처음부터 빠진 줄을 표시하려면 true.
 * @param saving 저장하는 동안이면 true. 버튼이 그 자리에서 기다리고, 보낸 동의와 화면의 체크가 달라지지 않게 체크와 닫기를 받지 않는다.
 * @param failed 저장하지 못했으면 true. 체크는 남기고 버튼 위에 알린다.
 */
@Composable
internal fun AgreementSheet(
    checked: Set<Agreement>,
    onCheck: (Agreement, Boolean) -> Unit,
    onCheckAll: (Boolean) -> Unit,
    onOpen: (Agreement) -> Unit,
    onAgree: () -> Unit,
    onClose: () -> Unit,
    asked: Boolean = false,
    saving: Boolean = false,
    failed: Boolean = false,
) = DotoriModal(onDismiss = onClose.takeIf { !saving }) {
    val colors = LocalDotoriColors.current
    val title = stringResource(R.string.design_agree_title)
    val side = Modifier.padding(horizontal = DotoriTokens.CARD_PADDING_DP.dp)
    // 눌렀을 때 빠져 있던 필수. 체크하면 표시가 사라지고, 다시 끄는 것만으로는 표시하지 않는다.
    var missing by rememberSaveable { mutableStateOf(if (asked) checked.missing() else emptySet()) }
    LaunchedEffect(checked) { missing = missing - checked }
    val first = Agreement.entries.firstOrNull { it in missing }
    // 누를 때마다 늘어난다. 빠진 줄이 그대로여도 다시 누르면 그 줄이 보이게 민다.
    var presses by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxWidth().rise(rememberEnter()).cardSurface(colors, dimmed = true).semantics { isTraversalGroup = true; paneTitle = title }) {
        Column {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fadeEnd(colors.card, DotoriTokens.SCREEN_FADE_DP.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(top = DotoriTokens.CARD_PADDING_TOP_DP.dp),
            ) {
                Text(
                    text = title.keepTogether(),
                    modifier = side.padding(end = DotoriTokens.CLOSE_TITLE_GAP_DP.dp).semantics { heading() },
                    color = colors.ink,
                    style = DotoriType.title,
                )
                AgreeAll(checked.size == Agreement.entries.size, onCheckAll, side.padding(top = DotoriTokens.AGREE_TOP_DP.dp), enabled = !saving)
                Agreement.entries.forEachIndexed { i, item ->
                    if (item in missing && i > 0 && Agreement.entries[i - 1] in missing) Spacer(Modifier.size(DotoriTokens.AGREE_MISSING_GAP_DP.dp))
                    AgreeRow(item, item in checked, item in missing, reveal = presses.takeIf { item == first }, { onCheck(item, it) }, { onOpen(item) }, side, enabled = !saving)
                }
                if (missing.isEmpty() && !failed) {
                    Text(
                        text = stringResource(R.string.design_agree_note).keepTogether(),
                        modifier = side.padding(top = DotoriTokens.AGREE_NOTE_TOP_DP.dp, bottom = DotoriTokens.AGREE_NOTE_BOTTOM_DP.dp),
                        color = colors.sub,
                        style = DotoriType.small,
                    )
                }
            }
            Column(side.padding(top = DotoriTokens.DOCK_GAP_DP.dp, bottom = DotoriTokens.CARD_PADDING_DP.dp)) {
                if (failed) ErrorLine(stringResource(R.string.design_agree_failed), Modifier.padding(bottom = DotoriTokens.CARD_ITEM_GAP_DP.dp))
                DotoriPrimaryButton(
                    label = stringResource(if (saving) R.string.design_wait_please else R.string.design_agree_next),
                    onClick = {
                        missing = checked.missing()
                        if (missing.isEmpty()) onAgree() else presses++
                    },
                    modifier = Modifier.fillMaxWidth(),
                    state = if (saving) ButtonState.Waiting else ButtonState.Ready,
                )
            }
        }
        CloseButton(onClose, Modifier.align(Alignment.TopEnd).semantics { traversalIndex = 1f }, enabled = !saving)
    }
}

/** 「모두 동의하기」. 한 번에 여러 개가 바뀌는 줄이라 다른 줄과 달리 면을 깐다. */
@Composable
private fun AgreeAll(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier, enabled: Boolean) = Row(
    modifier = modifier
        .fillMaxWidth()
        .clip(RowShape)
        .background(LocalDotoriColors.current.soft)
        .toggleable(checked, enabled, role = Role.Checkbox, onValueChange = onChange)
        .heightIn(min = DotoriTokens.SETTING_ROW_HEIGHT_DP.dp)
        .padding(horizontal = DotoriTokens.AGREE_PADDING_X_DP.dp, vertical = DotoriTokens.AGREE_PADDING_Y_DP.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    CheckMark(checked)
    Spacer(Modifier.width(DotoriTokens.AGREE_GAP_DP.dp))
    Text(stringResource(R.string.design_agree_all), color = LocalDotoriColors.current.ink, style = DotoriType.row.copy(fontWeight = FontWeight.Bold))
}

private val RowShape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp)

/** 동의 한 줄. 줄 어디를 눌러도 체크되고, 오른쪽 끝의 화살표만 전문을 연다. [reveal]은 이 줄이 보이게 밀 때 주고, 값이 바뀔 때마다 민다. */
@Composable
private fun AgreeRow(
    item: Agreement,
    checked: Boolean,
    missing: Boolean,
    reveal: Int?,
    onCheck: (Boolean) -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
) {
    val colors = LocalDotoriColors.current
    val label = stringResource(item.label)
    val why = stringResource(R.string.design_agree_missing)
    val view = remember { BringIntoViewRequester() }
    val source = remember { MutableInteractionSource() }
    LaunchedEffect(reveal) { if (reveal != null) view.bringIntoView() }
    Box(
        modifier
            .bringIntoViewRequester(view)
            .toggleable(checked, source, indication = null, enabled, role = Role.Checkbox, onValueChange = onCheck)
            .semantics {
                if (missing) {
                    error(why)
                    liveRegion = LiveRegionMode.Polite
                }
            },
    ) {
        // 누른 자국만 둥글게 자른다. 줄을 통째로 자르면 줄 밖으로 나간 화살표의 누르는 자리까지 잘린다.
        Spacer(Modifier.matchParentSize().clip(RowShape).indication(source, ripple()))
        Column(if (missing) Modifier.border(DotoriTokens.AGREE_MISSING_EDGE_DP.dp, colors.error, RowShape) else Modifier) {
            Row(
                modifier = Modifier.heightIn(min = DotoriTokens.MIN_TOUCH_TARGET_DP.dp).padding(start = DotoriTokens.AGREE_PADDING_X_DP.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CheckMark(checked)
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(colors.sub, DotoriType.small.fontSize)) { append(stringResource(if (item.required) R.string.design_agree_required else R.string.design_agree_optional) + " ") }
                        append(label)
                    },
                    modifier = Modifier.weight(1f).padding(start = DotoriTokens.AGREE_GAP_DP.dp).padding(vertical = DotoriTokens.AGREE_ROW_PADDING_Y_DP.dp),
                    color = colors.ink,
                    style = DotoriType.row,
                )
                if (item.detail) OpenButton(stringResource(R.string.design_agree_open, label), onOpen, enabled)
            }
            if (missing) {
                Text(
                    text = why.keepTogether(),
                    modifier = Modifier
                        .padding(start = (DotoriTokens.AGREE_PADDING_X_DP + DotoriTokens.CHECKBOX_DP + DotoriTokens.AGREE_GAP_DP).dp)
                        .padding(end = DotoriTokens.AGREE_GAP_DP.dp, bottom = DotoriTokens.AGREE_ERROR_BOTTOM_DP.dp)
                        .clearAndSetSemantics {},
                    color = colors.error,
                    style = DotoriType.note.copy(fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

/** 체크박스의 그림(26). 고른 것은 먹색이다. */
@Composable
private fun CheckMark(checked: Boolean) {
    val colors = LocalDotoriColors.current
    val shape = RoundedCornerShape(DotoriTokens.CHECKBOX_CORNER_DP.dp)
    val face = if (checked) Modifier.background(colors.ink, shape) else Modifier.border(DotoriTokens.CHECKBOX_EDGE_DP.dp, colors.faint, shape)
    Box(Modifier.size(DotoriTokens.CHECKBOX_DP.dp).then(face), contentAlignment = Alignment.Center) {
        if (checked) Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(DotoriTokens.CHECKBOX_ICON_DP.dp), colors.onInk)
    }
}

/** 전문을 여는 화살표. 누르는 자리 56이 시트의 안쪽 여백까지 나가서 이름이 그만큼 넓게 쓴다. */
@Composable
private fun OpenButton(name: String, onClick: () -> Unit, enabled: Boolean) = Box(
    Modifier.width((DotoriTokens.MIN_TOUCH_TARGET_DP - DotoriTokens.AGREE_ARROW_OUT_DP).dp).wrapContentWidth(Alignment.Start, unbounded = true),
) {
    PressSurface(
        onClick = onClick, color = Color.Transparent, pressedColor = Color.Transparent, contentColor = LocalDotoriColors.current.faint,
        modifier = Modifier.size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp).semantics { contentDescription = name },
        enabled = enabled,
        shape = CircleShape,
    ) {
        Box(contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_go), contentDescription = null, Modifier.size(DotoriTokens.ROW_ARROW_DP.dp)) }
    }
}

@Preview(name = "103.3 필수가 빠짐", widthDp = 360, heightDp = 780)
@Preview(name = "103.3 필수가 빠짐 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun AgreementPreview() {
    val checked = setOf(Agreement.TERMS, Agreement.AGE)
    DotoriTheme { AgreementSheet(checked, onCheck = { _, _ -> }, onCheckAll = {}, onOpen = {}, onAgree = {}, onClose = {}, asked = true) }
}
