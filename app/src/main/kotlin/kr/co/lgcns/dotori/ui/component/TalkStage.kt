package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptic
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptics
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPainter
import kr.co.lgcns.dotori.ui.tori.ToriPose

/**
 * 홈(109)과 다른 앱 위의 듣기(202)가 함께 쓰는 자리. 위에서부터 상단 바, 빈 곳, 글, 토리, 버튼 그룹이다.
 * 버튼 그룹은 늘 아래에 붙어 있고 토리는 그 뒤에 앉는다. 좁으면 토리가 줄고, 빠지고, 그다음에 글만 스크롤된다([TalkLayout.stage]).
 *
 * @param tori 토리의 가장 큰 너비(dp).
 * @param wordsGap 글과 토리의 꼭지 사이(dp).
 * @param wordsModifier 글이 있는 상자에 더할 것.
 * @param overlap 버튼 그룹이 토리의 밑을 가리는 만큼(dp). 홈은 떨어져 있어 음수다.
 * @param bottom 버튼 그룹 아래의 여백(dp).
 * @param onTori 토리를 눌렀을 때. 「말하기」와 같은 일만 준다. 그 버튼이 따로 있으므로 TalkBack은 토리를 읽지 않는다.
 */
@Composable
internal fun TalkStage(
    pose: ToriPose,
    tori: Float,
    wordsGap: Float,
    top: @Composable () -> Unit,
    words: @Composable () -> Unit,
    buttons: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    wordsModifier: Modifier = Modifier,
    overlap: Float = DotoriTokens.TALK_TORI_OVERLAP_DP,
    bottom: Float = DotoriTokens.TALK_BOTTOM_DP,
    onTori: (() -> Unit)? = null,
) {
    val screen = LocalWindowInfo.current.containerSize.height
    Layout(
        contents = listOf(
            { Box { top() } },
            { Box(wordsModifier.verticalScroll(rememberScrollState()), propagateMinConstraints = true) { words() } },
            { TalkTori(pose, onTori) },
            { Box(Modifier.padding(horizontal = DotoriTokens.HOME_GROUP_MARGIN_DP.dp), propagateMinConstraints = true) { buttons() } },
        ),
        modifier = modifier,
    ) { (tops, texts, toris, groups), constraints ->
        val width = constraints.maxWidth
        val free = Constraints(minWidth = width, maxWidth = width)
        val bar = tops.first().measure(free)
        val group = groups.first().measure(free)
        val spaces = TalkLayout.Spaces(
            tori = tori.dp.roundToPx(), toriLeast = DotoriTokens.TALK_TORI_LEAST_DP.dp.roundToPx(), toriSeat = DotoriTokens.TALK_SEAT_RATIO,
            overlap = overlap.dp.roundToPx(), wordsGap = wordsGap.dp.roundToPx(),
            bottom = bottom.dp.roundToPx(), tightBottom = DotoriTokens.TALK_BOTTOM_TIGHT_DP.dp.roundToPx(),
        )
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else screen
        val text = texts.first().measure(free.copy(maxHeight = TalkLayout.wordsRoom(height, bar.height, group.height, spaces)))
        val stage = TalkLayout.stage(height, bar.height, text.height, group.height, spaces)
        val seat = (stage.tori * spaces.toriSeat).roundToInt()
        val body = if (stage.tori > 0) toris.first().measure(Constraints.fixed(stage.tori, seat)) else null
        layout(width, height) {
            // 토리가 작아지는 동안 잠깐 겹쳐도 글이 가려지지 않게 토리를 맨 아래에 깐다.
            body?.place((width - stage.tori) / 2, stage.groupTop + spaces.overlap - seat)
            text.place(0, stage.wordsTop)
            bar.place(0, 0)
            group.place(0, stage.groupTop)
        }
    }
}

/** 버튼 그룹 뒤에 앉은 토리. 누르면 눈을 한 번 깜빡인다. 글이 바뀌어 자리가 달라지면 바닥은 그대로 두고 크기가 이어서 바뀐다. */
@Composable
private fun TalkTori(pose: ToriPose, onTap: (() -> Unit)?) {
    val view = LocalView.current
    val tap by rememberUpdatedState(onTap)
    var taps by remember { mutableIntStateOf(0) }
    BoxWithConstraints(
        modifier = Modifier.pointerInput(view) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                // 큰 그림이라 화면을 쓸다가 지나가기 쉽다. 손가락이 거의 움직이지 않았을 때만 누른 것으로 본다.
                val moved = (up.position - down.position).getDistance()
                val act = tap?.takeIf { moved <= DotoriTokens.TALK_TORI_TAP_SLOP_DP.dp.toPx() } ?: return@awaitEachGesture
                taps++
                DotoriHaptics(view).play(DotoriHaptic.TALK)
                act()
            }
        },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val width by animateDpAsState(maxWidth, tween(DotoriTokens.TALK_TORI_RESIZE_MS), label = "tori")
        Tori(pose, width * ToriPainter.RATIO, Modifier.wrapContentSize(Alignment.BottomCenter, unbounded = true), blink = taps)
    }
}

/** 지금 보일 모습. [shown]은 버튼 그룹과 상단 바에, [said]는 글과 토리에 쓴다. */
internal data class TalkLook(val shown: TalkMode, val said: TalkMode)

/**
 * 마이크를 여는 중([TalkMode.Opening])을 다룬다. 대개는 금방 열리므로 [DotoriTokens.MIC_OPEN_WAIT_MS]까지는 방금 누른 모습을 그대로 두고,
 * 넘을 때만 버튼 그룹에 기다리는 모습을 보인다. 글과 토리는 열릴 때까지 누르기 전의 것이다.
 * 앞 모습이 없으면(202가 처음 뜰 때) 바로 기다리는 모습이다.
 */
@Composable
internal fun rememberTalkLook(mode: TalkMode): TalkLook {
    var before by remember { mutableStateOf<TalkMode?>(null) }
    var slow by remember(mode) { mutableStateOf(false) }
    LaunchedEffect(mode) {
        when (mode) {
            TalkMode.Opening -> {
                delay(DotoriTokens.MIC_OPEN_WAIT_MS)
                slow = true
            }
            // 듣지 않으면서 「듣고 있어요」를 남기지 않게 누를 수 있던 모습만 기억한다.
            TalkMode.Idle, TalkMode.Missed, TalkMode.MicOff -> before = mode
            TalkMode.Listening, TalkMode.Thinking -> Unit
        }
    }
    val last = before
    if (mode != TalkMode.Opening || last == null) return TalkLook(mode, mode)
    return TalkLook(shown = if (slow) mode else last, said = last)
}
