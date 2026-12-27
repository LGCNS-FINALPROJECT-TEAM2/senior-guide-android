package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriColors
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 말하기 버튼 그룹의 모습(109 · 202). 이름은 오른쪽 칸이 하는 일이다. */
internal enum class TalkMode {
    /** 말하기 전. 「말하기」. */
    Idle,

    /** 마이크를 여는 중. 두 눈과 「잠시만요」. 바로 보이지는 않는다([rememberTalkLook]). */
    Opening,

    /** 듣는 중. 오른쪽 칸만 알맹이 색이 되고 두 눈과 「듣고 있어요」. */
    Listening,

    /** 알아보는 중. 두 눈과 「잠시만요」가 가로로 하나. */
    Thinking,

    /** 못 들음. 「다시 말하기」. */
    Missed,

    /** 마이크를 거절함. 왼쪽이 「마이크 켜기」, 오른쪽이 「글자로 쓰기」. */
    MicOff,
}

/**
 * 말하기 버튼 그룹. 홈(109)과 다른 앱 위의 듣기(202)가 같은 것을 쓴다. 왼쪽 「글자로 쓰기」는 그대로 있고 오른쪽 칸만 [mode]에 따라 바뀐다.
 * 두 칸의 너비와 그룹의 높이는 모든 상태에서 같다. 폰 글자를 키워 한 줄에 안 들어가면 처음부터 위아래로 놓고 오른쪽 것이 위로 온다([TalkLayout.cells]).
 * TalkBack은 놓인 자리와 상관없이 오른쪽 칸을 먼저 읽는다. 「듣고 있어요」와 「잠시만요」는 그렇게 바뀔 때 한 번 알린다.
 *
 * @param onTalk 「말하기」와 「다시 말하기」.
 * @param quiet 화면에 주요 버튼이 따로 있으면(109.5 「다시 켜기」) true. 「말하기」가 옅은 면으로 물러난다.
 * @param level 듣는 중에 눈동자를 움직일 소리의 크기([DotoriEyes]).
 */
@Composable
internal fun TalkButtons(
    mode: TalkMode,
    onTalk: () -> Unit,
    onType: () -> Unit,
    modifier: Modifier = Modifier,
    onMicOn: () -> Unit = {},
    quiet: Boolean = false,
    level: () -> Float? = { null },
) {
    val type = stringResource(R.string.voice_to_text)
    val micOn = stringResource(R.string.design_mic_on)
    val talk = stringResource(R.string.design_talk)
    val again = stringResource(R.string.design_talk_again)
    val listening = stringResource(R.string.voice_listening)
    val wait = stringResource(R.string.design_wait)
    val leftNeed = widest(DotoriType.label, type, micOn) + px(DotoriTokens.SECONDARY_LEAST_PADDING_DP * 2)
    val rightNeed = maxOf(
        widest(DotoriType.labelStrong, listening, wait) +
            px(DotoriTokens.EYES_WIDTH_DP + DotoriTokens.TALK_CELL_GAP_DP + DotoriTokens.TALK_CELL_PADDING_DP * 2),
        widest(DotoriType.labelStrong, talk, again, type) +
            px(DotoriTokens.TALK_CELL_ICON_DP + DotoriTokens.TALK_CELL_GAP_DP + DotoriTokens.PRIMARY_LEAST_PADDING_DP * 2),
    )
    val micOff = mode == TalkMode.MicOff
    val icon = painterResource(if (micOff) R.drawable.ic_keyboard else R.drawable.ic_mic)
    Layout(
        contents = listOf(
            { GroupSlot(1f) { DotoriSecondaryButton(if (micOff) micOn else type, if (micOff) onMicOn else onType, plain = true) } },
            {
                GroupSlot(0f) {
                    if (quiet && mode == TalkMode.Idle) {
                        DotoriSecondaryButton(talk, onTalk, icon = icon, roomy = true)
                    } else {
                        DotoriPrimaryButton(
                            label = when (mode) {
                                TalkMode.Idle -> talk
                                TalkMode.Opening, TalkMode.Thinking -> wait
                                TalkMode.Listening -> listening
                                TalkMode.Missed -> again
                                TalkMode.MicOff -> type
                            },
                            onClick = if (micOff) onType else onTalk,
                            state = when (mode) {
                                TalkMode.Opening, TalkMode.Thinking -> ButtonState.Waiting
                                TalkMode.Listening -> ButtonState.Listening
                                else -> ButtonState.Ready
                            },
                            icon = icon,
                            level = level,
                            roomy = true,
                        )
                    }
                }
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .talkSurface(LocalDotoriColors.current)
            .padding(DotoriTokens.HOME_GROUP_PADDING_DP.dp)
            .semantics { isTraversalGroup = true },
    ) { (lefts, rights), constraints ->
        val full = constraints.maxWidth
        val gap = DotoriTokens.HOME_GROUP_PADDING_DP.dp.roundToPx()
        val cells = TalkLayout.cells(full, gap, leftNeed, rightNeed, rightWish = (full * DotoriTokens.TALK_RIGHT_RATIO).roundToInt())
        val left = lefts.first().measure(Constraints.fixedWidth(cells.left))
        // 알아보는 중에는 오른쪽 칸 하나가 그룹을 다 쓴다. 높이는 두 칸일 때와 같게 둬서 그 위의 토리가 움직이지 않는다.
        val alone = mode == TalkMode.Thinking
        val height = if (cells.stacked) left.height * 2 + gap else left.height
        val right = rights.first().measure(
            Constraints.fixedWidth(if (alone) full else cells.right).copy(minHeight = if (alone) height else left.height),
        )
        val below = if (cells.stacked) right.height + gap else 0
        layout(full, if (alone) right.height else maxOf(right.height, below + left.height)) {
            right.placeRelative(full - right.width, 0)
            if (!alone) left.placeRelative(0, below)
        }
    }
}

/** [texts] 가운데 가장 넓은 것이 한 줄로 차지하는 폭(px). 폰의 글자 크기를 따른다. */
@Composable
private fun widest(style: TextStyle, vararg texts: String): Int {
    val measurer = rememberTextMeasurer()
    return remember(measurer, style, texts.asList()) { texts.maxOf { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width } }
}

@Composable
private fun px(dp: Float): Int = with(LocalDensity.current) { dp.dp.roundToPx() }

private val TalkShape = RoundedCornerShape(DotoriTokens.HOME_GROUP_CORNER_DP.dp)

/** 말하기 버튼 그룹과 글자 입력란(203)의 면. 옅은 그림자, 1dp 선, 둥근 모서리. */
internal fun Modifier.talkSurface(colors: DotoriColors): Modifier = this
    .dropShadow(
        TalkShape,
        Shadow(
            radius = DotoriTokens.HOME_GROUP_SHADOW_RADIUS_DP.dp, color = Color(DotoriTokens.HOME_GROUP_SHADOW_ARGB),
            offset = DpOffset(0.dp, DotoriTokens.HOME_GROUP_SHADOW_Y_DP.dp),
        ),
    )
    .dropShadow(TalkShape, Shadow(radius = 0.dp, color = colors.homeGroupBorder, spread = DotoriTokens.READ_BOX_EDGE_DP.dp))
    .clip(TalkShape)
    .background(colors.card)

@Preview(name = "말하기 버튼 그룹", widthDp = 360)
@Preview(name = "말하기 버튼 그룹 200% (위아래)", widthDp = 360, fontScale = 2f)
@Composable
private fun TalkButtonsPreview() {
    DotoriTheme {
        Column(Modifier.padding(DotoriTokens.HOME_GROUP_MARGIN_DP.dp), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
            TalkMode.entries.forEach { TalkButtons(it, onTalk = {}, onType = {}) }
        }
    }
}
