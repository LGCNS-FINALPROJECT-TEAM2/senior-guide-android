package kr.co.lgcns.dotori.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptic
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptics
import kr.co.lgcns.dotori.ui.component.ButtonSpill
import kr.co.lgcns.dotori.ui.component.DotoriSecondaryButton
import kr.co.lgcns.dotori.ui.component.PressSurface
import kr.co.lgcns.dotori.ui.component.SecondaryLook
import kr.co.lgcns.dotori.ui.component.TalkMode
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.motionAllowed
import kotlin.math.PI
import kotlin.math.sin

/**
 * 홈의 말하기(109). 가운데의 원과 그 이름, 그 아래에 흰 버튼이다. 듣는 동안에는 같은 자리에서 마이크가 막대로 바뀌고 고리가 생기며
 * 「글자로 쓰기」 옆에 「그만하기」가 온다. 높이는 모든 상태에서 같아 토리가 움직이지 않는다.
 * 폰 글자를 키워 흰 버튼 둘이 위아래로 놓일 때만 그 한 줄만큼 높아진다.
 *
 * @param quiet 화면에 진한 버튼이 따로 있으면(109.5 「다시 켜기」) true. 원이 흰 면으로 물러난다.
 * @param level 소리의 크기(0 ~ 1). 막대의 길이와 고리의 크기가 따라간다. 인식기가 주지 않으면 null이다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeTalk(
    mode: TalkMode,
    onTalk: () -> Unit,
    onType: () -> Unit,
    onStop: () -> Unit,
    onMicOn: () -> Unit,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
    level: () -> Float? = { null },
) {
    val micOff = mode == TalkMode.MicOff
    val type = stringResource(R.string.voice_to_text)
    val name = when (mode) {
        TalkMode.Idle -> stringResource(R.string.design_talk)
        TalkMode.Opening, TalkMode.Thinking -> stringResource(R.string.design_wait)
        TalkMode.Listening -> stringResource(R.string.voice_listening)
        TalkMode.Missed -> stringResource(R.string.design_talk_again)
        TalkMode.MicOff -> type
    }
    // 알아보는 동안의 말은 위의 글(「알아보고 있어요」)이 한다. 같은 뜻을 두 번 보이지 않고 자리만 둔다.
    val shown = if (mode == TalkMode.Thinking) " " else name
    Column(modifier.fillMaxWidth().semantics { isTraversalGroup = true }, horizontalAlignment = Alignment.CenterHorizontally) {
        TalkCircle(mode, name, if (micOff) onType else onTalk, quiet && mode == TalkMode.Idle, level)
        Spacer(Modifier.height(DotoriTokens.TALK_NAME_GAP_DP.dp))
        Text(shown, Modifier.clearAndSetSemantics {}, LocalDotoriColors.current.ink, style = DotoriType.labelStrong) // 이름은 원이 읽는다
        Spacer(Modifier.height(DotoriTokens.TALK_BUTTONS_GAP_DP.dp - ButtonSpill))
        FlowRow(
            modifier = Modifier.heightIn(min = DotoriTokens.SECONDARY_BUTTON_HEIGHT_DP.dp + ButtonSpill * 2),
            horizontalArrangement = Arrangement.spacedBy(DotoriTokens.BUTTON_GAP_DP.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(DotoriTokens.STACKED_BUTTON_GAP_DP.dp - ButtonSpill * 2),
        ) {
            if (micOff) {
                DotoriSecondaryButton(stringResource(R.string.design_mic_on), onMicOn, icon = painterResource(R.drawable.ic_mic))
            } else if (mode != TalkMode.Thinking) {
                DotoriSecondaryButton(type, onType, icon = painterResource(R.drawable.ic_keyboard))
            }
            if (mode != TalkMode.Idle && !micOff) {
                DotoriSecondaryButton(stringResource(R.string.voice_stop), onStop, icon = painterResource(R.drawable.ic_close))
            }
        }
    }
}

@Composable
private fun TalkCircle(mode: TalkMode, name: String, onClick: () -> Unit, quiet: Boolean, level: () -> Float?) {
    val colors = LocalDotoriColors.current
    val view = LocalView.current
    val haptics = remember(view) { DotoriHaptics(view) }
    val ready = mode == TalkMode.Idle || mode == TalkMode.Missed || mode == TalkMode.MicOff
    val beat = beat(mode)
    val listening = mode == TalkMode.Listening
    val ring by animateFloatAsState(if (listening) 1f else 0f, tween(DotoriTokens.LISTEN_MS), label = "ring")
    val loud by animateFloatAsState(if (listening) (level() ?: 0f).coerceIn(0f, 1f) else 0f, tween(DotoriTokens.PRESS_MS), label = "loud")
    PressSurface(
        onClick = {
            haptics.play(DotoriHaptic.TALK)
            onClick()
        },
        color = if (quiet) colors.action2 else colors.ink,
        pressedColor = if (quiet) colors.action2Pressed else colors.inkPressed,
        contentColor = if (quiet) colors.ink else colors.onInk,
        modifier = Modifier
            .then(
                if (ready) {
                    Modifier.semantics { contentDescription = name; traversalIndex = -1f }
                } else {
                    // 듣거나 기다리는 동안에는 누를 것이 아니라 상태다. 하는 일의 이름만 한 번 읽는다.
                    Modifier.clearAndSetSemantics {
                        contentDescription = name
                        traversalIndex = -1f
                        liveRegion = LiveRegionMode.Polite
                    }
                },
            )
            .size(DotoriTokens.TALK_CIRCLE_DP.dp)
            .drawBehind {
                if (ring == 0f) return@drawBehind
                val grow = DotoriTokens.TALK_RING_LEAST + (DotoriTokens.TALK_RING_MOST - DotoriTokens.TALK_RING_LEAST) * loud
                drawCircle(colors.working.copy(alpha = DotoriTokens.LISTENING_ALPHA * ring), size.minDimension / 2 * (1f + (grow - 1f) * ring))
            },
        enabled = ready,
        shape = CircleShape,
        look = SecondaryLook.takeIf { quiet },
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (mode) {
                TalkMode.Listening -> Bars(beat, colors.onInk) { loud }
                TalkMode.Opening, TalkMode.Thinking -> Dots(beat, colors.onInk)
                else -> Icon(
                    painterResource(if (mode == TalkMode.MicOff) R.drawable.ic_keyboard else R.drawable.ic_mic), contentDescription = null,
                    Modifier.size(DotoriTokens.TALK_CIRCLE_ICON_DP.dp),
                )
            }
        }
    }
}

/** 듣거나 기다리는 동안 0에서 1로 되풀이한다. 그 밖에는 null이고, 폰에서 애니메이션을 껐으면 늘 null이다. */
@Composable
private fun beat(mode: TalkMode): State<Float>? {
    val busy = mode == TalkMode.Listening || mode == TalkMode.Opening || mode == TalkMode.Thinking
    if (!busy || !motionAllowed()) return null
    return rememberInfiniteTransition(label = "talk")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(DotoriTokens.TALK_BEAT_MS, easing = LinearEasing)), label = "beat")
}

private fun turn(at: Float) = sin(at * 2 * PI.toFloat())

/** 듣는 중의 막대 다섯. 소리가 커지면 길어진다. 조용해도 조금씩 움직여 켜져 있음을 알린다. */
@Composable
private fun Bars(beat: State<Float>?, color: Color, loud: () -> Float) = Canvas(Modifier.size(DotoriTokens.TALK_CIRCLE_ICON_DP.dp)) {
    val wide = BAR_WIDTH.dp.toPx()
    BAR_SHARES.forEachIndexed { i, share ->
        val wave = .72f + .28f * turn((beat?.value ?: REST) * WAVES + i * .3f)
        val high = (BAR_LEAST + share * (BAR_QUIET + (BAR_IDLE + BAR_LOUD * loud()) * wave)).dp.toPx()
        drawRoundRect(color, Offset(center.x + (i - 2) * wide * 2 - wide / 2, center.y - high / 2), Size(wide, high), CornerRadius(wide / 2))
    }
}

/** 기다리는 점 셋. 차례로 진해진다. */
@Composable
private fun Dots(beat: State<Float>?, color: Color) = Canvas(Modifier.size(DotoriTokens.TALK_CIRCLE_ICON_DP.dp)) {
    repeat(DOTS) { i ->
        val bright = if (beat == null) 1f else .35f + .65f * turn(beat.value * WAVES - i * .16f).coerceAtLeast(0f)
        drawCircle(color.copy(alpha = bright), DOT.dp.toPx() / 2, Offset(center.x + (i - 1) * DOT_STEP.dp.toPx(), center.y))
    }
}

private const val REST = .4f
private const val WAVES = 2f

// 막대와 점의 크기(dp). 막대의 길이 = 가장 짧은 길이 + 자리마다의 비율 x (조용할 때 + 흔들림 + 소리)
private const val BAR_WIDTH = 4f
private const val BAR_LEAST = 7f
private const val BAR_QUIET = 9f
private const val BAR_IDLE = 3f
private const val BAR_LOUD = 25f
private val BAR_SHARES = listOf(.42f, .72f, 1f, .72f, .42f)
private const val DOTS = 3
private const val DOT = 8f
private const val DOT_STEP = 15f

@Preview(name = "홈의 말하기", widthDp = 360)
@Preview(name = "홈의 말하기 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun HomeTalkPreview() {
    DotoriTheme { Column { TalkMode.entries.forEach { HomeTalk(it, {}, {}, {}, {}) } } }
}
