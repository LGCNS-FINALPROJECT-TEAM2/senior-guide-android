package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutModifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptic
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptics
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriColors
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 카드에서 사용자가 고른 버튼. 주요는 오른쪽(세로로 놓이면 위), 보조는 왼쪽(세로면 아래)이다. */
enum class Choice { Primary, Secondary }

/** 주요 버튼이 지금 하는 일. */
enum class ButtonState {
    /** 누를 수 있음. */
    Ready,

    /** 누른 일이 끝나기를 기다림. 면 없이 두 눈과 하는 일의 이름만 보이고 눌리지 않는다. */
    Waiting,

    /** 듣는 중. WORKING 면에 두 눈이 보이고 눌리지 않는다. */
    Listening,
}

/** 버튼 면의 생김새: 그림자, 누르는 동안의 그림자, 둘레의 선(없으면 null). 어두운 화면에는 그림자를 두지 않는다. */
internal class SurfaceLook(val shades: List<Shade>, val pressed: List<Shade>, val line: ((DotoriColors) -> Color)? = null)

internal val PrimaryLook = SurfaceLook(
    shades = listOf(
        Shade(DotoriTokens.ACTION_SHADOW_Y_DP, DotoriTokens.ACTION_SHADOW_RADIUS_DP, DotoriTokens.ACTION_SHADOW_ARGB),
        Shade(DotoriTokens.ACTION_SHADOW_NEAR_Y_DP, DotoriTokens.ACTION_SHADOW_NEAR_RADIUS_DP, DotoriTokens.ACTION_SHADOW_NEAR_ARGB),
    ),
    pressed = listOf(Shade(DotoriTokens.ACTION_SHADOW_PRESSED_Y_DP, DotoriTokens.ACTION_SHADOW_PRESSED_RADIUS_DP, DotoriTokens.ACTION_SHADOW_PRESSED_ARGB)),
)

internal val SecondaryShades = listOf(Shade(DotoriTokens.ACTION_2_SHADOW_Y_DP, DotoriTokens.ACTION_2_SHADOW_RADIUS_DP, DotoriTokens.ACTION_2_SHADOW_ARGB))
internal val SecondaryLook = SurfaceLook(SecondaryShades, SecondaryShades) { it.action2Line }

/** 보이는 높이 52인 버튼의 누르는 자리를 56으로 넓히는 만큼(위아래 각각). */
internal val ButtonSpill = ((DotoriTokens.MIN_TOUCH_TARGET_DP - DotoriTokens.PRIMARY_BUTTON_HEIGHT_DP) / 2).dp

/**
 * 누를 수 있는 면. 누르면 면이 한 단계 바뀌고 누른 자리에서 리플이 퍼진다.
 * [look]을 준 버튼은 누르는 동안 2 내려가고 조금 작아지며 그림자가 줄어든다. 차지하는 자리는 그대로다.
 *
 * @param spill 보이는 면보다 누르는 자리가 넓은 만큼. 누르는 자리는 [modifier]의 크기이고 면은 그 안쪽에 그린다.
 */
@Composable
internal fun PressSurface(
    onClick: () -> Unit,
    color: Color,
    pressedColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp),
    look: SurfaceLook? = null,
    spill: PaddingValues = PaddingValues(),
    content: @Composable () -> Unit,
) {
    val colors = LocalDotoriColors.current
    val source = remember { MutableInteractionSource() }
    val touched by source.collectIsPressedAsState()
    val pressed = touched && enabled
    val fill by animateColorAsState(if (pressed) pressedColor else color, tween(DotoriTokens.LISTEN_MS), label = "fill")
    val down by animateFloatAsState(if (pressed && look != null) 1f else 0f, tween(DotoriTokens.PRESS_MS), label = "press")
    val shades = if (look == null || colors.dark) emptyList() else if (pressed) look.pressed else look.shades
    val line = look?.line?.invoke(colors)
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .graphicsLayer {
                    translationY = down * DotoriTokens.PRESS_DOWN_DP.dp.toPx()
                    val size = 1f - down * (1f - DotoriTokens.PRESS_SCALE)
                    scaleX = size
                    scaleY = size
                }
                .clickable(source, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
            propagateMinConstraints = true,
        ) {
            Box(
                Modifier
                    .matchParentSize()
                    .padding(spill)
                    .outerShadow(shape, shades)
                    .then(if (line == null) Modifier else Modifier.border(1.dp, line, shape))
                    .clip(shape)
                    .drawBehind { drawRect(fill) }
                    .indication(source, ripple()),
            )
            content()
        }
    }
}

/**
 * 버튼의 좌우 안쪽 여백. [wish]만큼 두되 자리가 모자라면 [least]까지 줄여 글이 접히지 않게 한다.
 * 버튼 그룹은 이 두 폭을 물어(max · minIntrinsicWidth) 버튼 둘을 놓는 법을 정한다.
 */
private data class SidePadding(private val wish: Dp, private val least: Dp) : LayoutModifier {
    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val content = measurable.measure(constraints.offset(horizontal = -2 * least.roundToPx()).copy(minWidth = 0))
        val width = (content.width + 2 * wish.roundToPx()).coerceIn(constraints.minWidth, constraints.maxWidth)
        return layout(width, content.height) { content.place((width - content.width) / 2, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) =
        measurable.maxIntrinsicWidth(height) + 2 * least.roundToPx()

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) =
        measurable.maxIntrinsicWidth(height) + 2 * wish.roundToPx()
}

/** 버튼 안의 아이콘(또는 두 눈)과 글. 가운데에 모은다. */
@Composable
private fun ButtonContent(
    label: String,
    strong: Boolean,
    padding: Float,
    leastPadding: Float,
    gap: Float = DotoriTokens.BUTTON_ICON_GAP_DP,
    icon: (@Composable () -> Unit)?,
) {
    Row(
        modifier = Modifier.then(SidePadding(padding.dp, leastPadding.dp)).padding(vertical = DotoriTokens.BUTTON_PADDING_Y_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(gap.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.invoke()
        SnugText(label, if (strong) DotoriType.labelStrong else DotoriType.label)
    }
}

@Composable
private fun ButtonIcon(painter: Painter, roomy: Boolean) =
    Icon(painter, contentDescription = null, Modifier.size((if (roomy) DotoriTokens.TALK_CELL_ICON_DP else DotoriTokens.BUTTON_ICON_DP).dp))

/**
 * 주요 버튼. 이 화면이 묻는 일 하나에만 쓴다. 누르면 짧은 진동을 함께 준다.
 * 너비는 정하지 않는다. 버튼 그룹([DotoriButtonGroup]) 안에서는 남는 폭을 채우고, 혼자 쓸 때는 `Modifier.fillMaxWidth()`를 준다.
 *
 * 채운 면은 누를 수 있다는 표시라, 쓸 수 없거나([enabled] false) 기다리는 동안에는 면이 없다. 자리와 높이는 그대로다.
 *
 * @param state [ButtonState.Waiting] · [ButtonState.Listening]이면 [label]에 하는 일의 이름을 준다.
 * @param level 듣는 중에 눈동자를 움직일 소리의 크기([DotoriEyes]).
 * @param roomy 말하기 버튼 그룹([TalkButtons])의 칸이면 true. 아이콘이나 두 눈과 글 사이를 벌리고, 기다리는 두 눈도 줄이지 않는다.
 */
@Composable
fun DotoriPrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    state: ButtonState = ButtonState.Ready,
    icon: Painter? = null,
    level: () -> Float? = { null },
    roomy: Boolean = false,
) {
    val colors = LocalDotoriColors.current
    val view = LocalView.current
    val haptics = remember(view) { DotoriHaptics(view) }
    val ready = enabled && state == ButtonState.Ready
    PressSurface(
        onClick = {
            haptics.play(DotoriHaptic.PRIMARY)
            onClick()
        },
        // 면이 없는 상태는 카드 색에서 투명도만 뺀 것이다. 검정 투명으로 두면 듣는 색이 사라지는 동안 회색이 비친다.
        color = if (state == ButtonState.Listening) colors.working else if (ready) colors.ink else colors.card.copy(alpha = 0f),
        pressedColor = colors.inkPressed,
        contentColor = when {
            state == ButtonState.Listening -> colors.onWorking
            state == ButtonState.Waiting -> colors.ink
            enabled -> colors.onInk
            else -> colors.sub
        },
        modifier = modifier
            .heightIn(min = DotoriTokens.PRIMARY_BUTTON_HEIGHT_DP.dp + ButtonSpill * 2)
            // 듣거나 기다리는 동안에는 누를 것이 아니라 상태다. 「버튼, 사용할 수 없음」 없이 하는 일의 이름만 한 번 읽는다.
            .then(
                if (state == ButtonState.Ready) {
                    Modifier
                } else {
                    Modifier.clearAndSetSemantics {
                        contentDescription = label
                        liveRegion = LiveRegionMode.Polite
                    }
                },
            ),
        enabled = ready,
        shape = CircleShape,
        look = PrimaryLook.takeIf { ready },
        spill = PaddingValues(vertical = ButtonSpill),
    ) {
        val eyesGap = if (roomy) DotoriTokens.TALK_CELL_GAP_DP else DotoriTokens.WAITING_EYES_GAP_DP
        when (state) {
            ButtonState.Ready -> ButtonContent(
                label, strong = enabled, DotoriTokens.BUTTON_PADDING_DP, DotoriTokens.PRIMARY_LEAST_PADDING_DP,
                gap = if (roomy) DotoriTokens.TALK_CELL_GAP_DP else DotoriTokens.BUTTON_ICON_GAP_DP,
                icon = icon?.let { { ButtonIcon(it, roomy) } },
            )
            ButtonState.Waiting -> ButtonContent(label, strong = false, padding = 0f, leastPadding = 0f, eyesGap) {
                DotoriEyes(EyesMode.Waiting, scale = if (roomy) 1f else DotoriTokens.WAITING_EYES_SCALE)
            }
            ButtonState.Listening -> ButtonContent(label, strong = true, padding = 0f, leastPadding = 0f, eyesGap) {
                DotoriEyes(EyesMode.Listening, level = level)
            }
        }
    }
}

/**
 * 보조 버튼. 다른 길이나 그대로 두기에 쓴다. 높이와 글자 크기는 주요 버튼과 같고 색만 물러난다.
 *
 * @param danger 되돌릴 수 없는 일(114 탈퇴하기 등)이면 true. 글이 빨간색이 된다.
 * @param plain 이미 면이 있는 그룹 안의 버튼([TalkButtons]의 「글자로 쓰기」)이면 true. 면은 누르는 동안에만 보인다.
 * @param roomy [DotoriPrimaryButton]과 같다.
 */
@Composable
fun DotoriSecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    icon: Painter? = null,
    plain: Boolean = false,
    roomy: Boolean = false,
) {
    val colors = LocalDotoriColors.current
    PressSurface(
        onClick = onClick,
        color = if (plain) colors.soft.copy(alpha = 0f) else if (enabled) colors.action2 else Color.Transparent,
        pressedColor = if (plain) colors.softPressed else colors.action2Pressed,
        contentColor = if (!enabled) colors.sub else if (danger) colors.error else colors.ink,
        modifier = modifier.heightIn(min = DotoriTokens.SECONDARY_BUTTON_HEIGHT_DP.dp + ButtonSpill * 2),
        enabled = enabled,
        shape = CircleShape,
        look = SecondaryLook.takeIf { enabled && !plain },
        spill = PaddingValues(vertical = ButtonSpill),
    ) {
        ButtonContent(
            label, strong = false, DotoriTokens.BUTTON_PADDING_DP, DotoriTokens.SECONDARY_LEAST_PADDING_DP,
            gap = if (roomy) DotoriTokens.TALK_CELL_GAP_DP else DotoriTokens.BUTTON_ICON_GAP_DP,
            icon = icon?.let { { ButtonIcon(it, roomy) } },
        )
    }
}

/**
 * 버튼 그룹. 왼쪽은 보조(늘 같은 폭 [DotoriTokens.PAIR_LEFT_WIDTH_DP]), 오른쪽은 주요(남는 폭)다. 하나만 주면 가로로 꽉 찬다.
 * 글이 한 줄에 안 들어가면 반씩 나누고, 그래도 안 들어가면(폰 글자를 키운 경우 등) 위아래로 놓고 오른쪽 것이 위로 온다.
 * TalkBack은 놓인 자리와 상관없이 주요를 먼저 읽는다. 무게가 같은 두 버튼은 그대로 두는 왼쪽을 먼저 읽는다.
 *
 * @param equalWidth 무게가 같은 두 버튼(되돌릴 수 없는 일을 묻는 다이얼로그 등)이면 true. 처음부터 반씩 나눈다.
 * @param danger 되돌릴 수 없는 버튼이 들어 있으면 true. 위아래로 놓일 때 사이를 넓혀 잘못 누르지 않게 한다.
 */
@Composable
fun DotoriButtonGroup(
    modifier: Modifier = Modifier,
    equalWidth: Boolean = false,
    danger: Boolean = false,
    secondary: (@Composable () -> Unit)? = null,
    primary: (@Composable () -> Unit)? = null,
) {
    Layout(
        contents = listOf({ GroupSlot(if (equalWidth) 0f else 1f, secondary) }, { GroupSlot(if (equalWidth) 1f else 0f, primary) }),
        modifier = modifier.fillMaxWidth().semantics { isTraversalGroup = true },
    ) { (left, right), constraints ->
        val width = constraints.maxWidth
        val sub = left.firstOrNull()
        val main = right.firstOrNull()
        val gap = DotoriTokens.BUTTON_GAP_DP.dp.roundToPx()
        val fixed = DotoriTokens.PAIR_LEFT_WIDTH_DP.dp.roundToPx()
        val pair = if (sub == null || main == null) {
            ButtonPair.STACKED
        } else {
            CardLayout.pair(
                left = sub.minIntrinsicWidth(Constraints.Infinity),
                right = main.maxIntrinsicWidth(Constraints.Infinity),
                rightLeast = main.minIntrinsicWidth(Constraints.Infinity),
                fixed = fixed, gap = gap, width = width, equal = equalWidth,
            )
        }
        val leftWidth = when (pair) {
            ButtonPair.FIXED -> fixed
            ButtonPair.HALF -> (width - gap) / 2
            ButtonPair.STACKED -> width
        }
        val rightWidth = if (pair == ButtonPair.STACKED) width else width - gap - leftWidth
        val a = sub?.measure(Constraints.fixedWidth(leftWidth))
        val b = main?.measure(Constraints.fixedWidth(rightWidth))
        val stackedGap = (if (danger) DotoriTokens.STACKED_DANGER_GAP_DP else DotoriTokens.STACKED_BUTTON_GAP_DP).dp.roundToPx() - (ButtonSpill * 2).roundToPx()
        val below = if (pair == ButtonPair.STACKED && a != null && b != null) b.height + stackedGap else 0
        layout(width, maxOf(below + (a?.height ?: 0), b?.height ?: 0)) {
            b?.placeRelative(width - rightWidth, 0)
            a?.placeRelative(0, below)
        }
    }
}

/** 버튼 하나의 자리. [order]가 작은 것을 TalkBack이 먼저 읽는다. */
@Composable
internal fun GroupSlot(order: Float, button: (@Composable () -> Unit)?) {
    if (button == null) return
    Box(Modifier.semantics { isTraversalGroup = true; traversalIndex = order }, propagateMinConstraints = true) { button() }
}

/**
 * 두 가지 선택 버튼(예: 「수정하기」 · 「네, 맞아요」). 놓는 법은 [DotoriButtonGroup]을 따른다.
 * 빠르게 여러 번 눌러도 [onChoice]는 한 번만 부른다. 다음 질문으로 바뀌면 [resetKey]를 바꾼다.
 *
 * 주요 버튼을 쓸 수 없으면([primaryEnabled] false) 버튼의 면을 빼고 [disabledReason]을 버튼 바로 위에 보인다(TalkBack도 읽음).
 * 이때 주요 버튼은 눌리지 않는다. 다시 쓸 수 있게 되면 이유를 지우고, 한 번 누르면 한 번만 부른다(12/23 석주님 리뷰 ③).
 * 두 버튼이 같은 무게면 [emphasizePrimary]를 false로 둬 둘 다 보조 버튼의 모습으로 반씩 나눈다.
 *
 * @param waitingLabel 기다리는 동안 보일 하는 일의 이름(「연결하고 있어요」). 주면 오른쪽이 기다리는 버튼이 되고,
 *   왼쪽(나가는 버튼)은 그대로 눌린다. 끝나면 null로 되돌린다. 그러면 오른쪽을 다시 누를 수 있다.
 * @param danger 주요 쪽이 되돌릴 수 없는 일이면 true. [emphasizePrimary]가 false일 때만 글이 빨간색이 된다.
 * @param check 주요 버튼이 묻는 말의 답이면 true(「네, 맞아요」 「확인했어요」). 앞에 체크가 붙는다. 「코레일+ 열기」처럼 하는 일이면 두지 않는다.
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
    waitingLabel: String? = null,
    danger: Boolean = false,
    check: Boolean = false,
) {
    val gate = remember(resetKey, waitingLabel == null) { SingleFire() }
    val choose = { choice: Choice -> if (gate.tryFire()) onChoice(choice) }
    Column(modifier.fillMaxWidth(), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
        val reason = disabledReason?.takeIf { !primaryEnabled && it.isNotBlank() }
        if (reason != null) DisabledReason(reason)
        DotoriButtonGroup(
            equalWidth = !emphasizePrimary && waitingLabel == null,
            danger = danger,
            secondary = { DotoriSecondaryButton(secondaryLabel, { choose(Choice.Secondary) }) },
            primary = {
                when {
                    waitingLabel != null -> DotoriPrimaryButton(waitingLabel, {}, state = ButtonState.Waiting)
                    emphasizePrimary -> DotoriPrimaryButton(
                        primaryLabel, { choose(Choice.Primary) }, enabled = primaryEnabled,
                        icon = if (check && primaryEnabled) painterResource(R.drawable.ic_check) else null,
                    )
                    else -> DotoriSecondaryButton(primaryLabel, { choose(Choice.Primary) }, enabled = primaryEnabled, danger = danger)
                }
            },
        )
    }
}

/**
 * 기다리는 카드의 버튼(307.3 · 313.2 · 402.3). 왼쪽은 나가는 버튼이라 기다리는 동안에도 눌리고, 오른쪽은 하는 일의 이름만 보인다.
 * 누른 버튼이 그 자리에서 기다리게 할 때는 [ChoiceButtons]의 waitingLabel을 쓴다(406.2에서 406.3으로).
 */
@Composable
fun WaitingButtons(leaveLabel: String, waitingLabel: String, onLeave: () -> Unit, modifier: Modifier = Modifier, resetKey: Any? = null) =
    ChoiceButtons(leaveLabel, waitingLabel, { onLeave() }, modifier, resetKey, waitingLabel = waitingLabel)

/** 주요 버튼을 쓸 수 없는 이유 한 줄. 그 버튼 바로 위에 두고, 바뀌면 TalkBack도 읽는다. */
@Composable
private fun DisabledReason(text: String) = BodyText(text, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite })

/**
 * 버튼이 하나뿐인 카드의 버튼. 할 일이면 카드 폭을 채우고, 나가는 것뿐이면 가운데의 흰 버튼이다.
 * 빠르게 여러 번 눌러도 [onClick]은 한 번만 부른다.
 *
 * @param primary 이 카드에서 할 일이면 true(기본), 그만두는 길뿐이면 false다(306 「끝내기」, 402.4 「끝내기」).
 */
@Composable
fun SingleButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = null,
    primary: Boolean = true,
) {
    val gate = remember(resetKey) { SingleFire() }
    val once = { if (gate.tryFire()) onClick() }
    if (primary) {
        DotoriPrimaryButton(label, once, modifier.fillMaxWidth())
    } else {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            DotoriSecondaryButton(label, once, Modifier.widthIn(min = DotoriTokens.LEAVE_WIDTH_DP.dp))
        }
    }
}

@Preview(name = "버튼 그룹 100%", widthDp = 344)
@Preview(name = "버튼 그룹 200% (위아래)", widthDp = 344, fontScale = 2f)
@Composable
private fun ButtonsPreview() {
    DotoriTheme {
        Column(Modifier.padding(DotoriTokens.CARD_PADDING_DP.dp), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
            ChoiceButtons("수정하기", "네, 맞아요", onChoice = {})
            ChoiceButtons("끝내기", "다시 해 보기", onChoice = {}, waitingLabel = "연결하고 있어요")
            ChoiceButtons("수정하기", "코레일+ 열기", onChoice = {}, primaryEnabled = false, disabledReason = "지금은 코레일+를 열 수 없어요")
            ChoiceButtons("계속하기", "안내 끝내기", onChoice = {}, emphasizePrimary = false)
            ChoiceButtons("계속 쓰기", "탈퇴하기", onChoice = {}, emphasizePrimary = false, danger = true)
            SingleButton("끝내기", onClick = {}, primary = false)
        }
    }
}
