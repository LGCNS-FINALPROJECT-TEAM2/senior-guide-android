package kr.co.lgcns.dotori.ui.tori

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 폰에서 애니메이션을 껐거나(동작 줄이기) 미리보기면 false. */
@Composable
internal fun motionAllowed(): Boolean = !LocalInspectionMode.current && ValueAnimator.areAnimatorsEnabled()

/**
 * 토리. [pose]를 바꾸면 그 자세로 이어서 움직이고, 다 움직이면 더 그리지 않는다. 저절로 움직이거나 깜빡이지 않는다.
 *
 * @param height 바닥부터 꼭지 끝까지. 너비는 [ToriPainter.RATIO]로 정해진다.
 * @param offline 인터넷이 끊겼을 때. 색이 빠지고 오른쪽 아래에 와이파이 끊김 표시가 붙는다.
 * @param shake 값이 바뀔 때마다 고개를 한 번 젓는다(다시 시도가 안 됐을 때).
 * @param blink 값이 바뀔 때마다 눈을 한 번 깜빡인다(버튼을 눌렀을 때).
 *
 * 장식이라 TalkBack은 읽지 않는다. 뜻은 늘 옆의 글이 전한다.
 */
@Composable
fun Tori(
    pose: ToriPose,
    height: Dp,
    modifier: Modifier = Modifier,
    offline: Boolean = false,
    shake: Int = 0,
    blink: Int = 0,
) {
    val moving = motionAllowed()
    val painter = remember { ToriPainter() }
    val motion = remember { ToriMotion(pose, offline) }
    val seen = remember { intArrayOf(shake, blink) }
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(pose, offline, shake, blink, moving) {
        motion.aim(pose, offline)
        if (shake != seen[0]) motion.shake()
        if (blink != seen[1]) motion.blink()
        seen[0] = shake; seen[1] = blink
        if (!moving) {
            motion.snap()
            frame++
            return@LaunchedEffect
        }
        var last = 0L
        while (!motion.atRest) {
            withFrameNanos { now ->
                motion.step(if (last == 0L) FIRST_FRAME else (now - last) / 1e9f)
                last = now
                frame = now
            }
        }
    }
    Box(modifier.size(height * 1.5f, height).clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) {
            @Suppress("UNUSED_EXPRESSION") frame // 이 값이 바뀔 때만 다시 그린다.
            val width = size.height / ToriPainter.RATIO
            drawIntoCanvas {
                painter.draw(it.nativeCanvas, motion, size.width / 2, size.height, width, width / density, DotoriTokens.TORI_DETAIL_MIN_WIDTH_DP)
            }
        }
        if (offline) {
            val colors = LocalDotoriColors.current
            Box(
                Modifier
                    .align(Alignment.Center)
                    .offset(x = height * .27f + BADGE / 2, y = height / 2 - BADGE_UP + BADGE / 2)
                    .size(BADGE + BADGE_RING * 2)
                    .border(BADGE_RING, colors.card, CircleShape)
                    .background(colors.card, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(BADGE).background(colors.ink, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, tint = colors.card)
                }
            }
        }
    }
}

private const val FIRST_FRAME = 1f / 60f
private val BADGE = 27.dp
private val BADGE_RING = 3.dp
private val BADGE_UP = 22.dp

@Preview(widthDp = 160)
@Composable
private fun ToriPreview() {
    DotoriTheme { Tori(ToriPose.Lost, DotoriTokens.CARD_TORI_DP.dp, offline = true) }
}
