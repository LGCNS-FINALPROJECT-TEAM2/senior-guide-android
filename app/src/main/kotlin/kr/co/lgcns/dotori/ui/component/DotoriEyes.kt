package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/** 두 눈이 하는 일. */
enum class EyesMode {
    /** 듣는 중. 소리가 크면 눈동자가 커진다. */
    Listening,

    /** 기다리는 중. 오른쪽 위를 보고 한 번 깜빡이기를 되풀이한다. */
    Waiting,
}

/**
 * 토리의 두 눈. 토리가 듣고 있거나 기다리게 하는 자리에만 쓰고 다른 뜻으로는 쓰지 않는다.
 * 장식이라 TalkBack은 읽지 않는다. 무엇을 하는지는 옆의 글이 말한다.
 *
 * @param scale 크기의 배율. 기다리는 버튼 안에서는 조금 작게 둔다([DotoriTokens.WAITING_EYES_SCALE]).
 * @param level 지금 소리의 크기(0 ~ 1). 폰이 주지 않으면 null이고, 그때는 눈동자의 크기가 그대로다. 그릴 때마다 읽는다.
 */
@Composable
fun DotoriEyes(mode: EyesMode, modifier: Modifier = Modifier, scale: Float = 1f, level: () -> Float? = { null }) {
    val looking = mode == EyesMode.Waiting && motionAllowed()
    val look = if (looking) waitingEyes() else null
    Canvas(modifier.size((DotoriTokens.EYES_WIDTH_DP * scale).dp, (DotoriTokens.EYES_HEIGHT_DP * scale).dp).clearAndSetSemantics {}) {
        val loud = level()?.coerceIn(0f, 1f)?.takeIf { mode == EyesMode.Listening }
        val pupil = if (loud == null) {
            DotoriTokens.EYE_PUPIL_DP
        } else {
            DotoriTokens.EYE_PUPIL_QUIET_DP + (DotoriTokens.EYE_PUPIL_LOUD_DP - DotoriTokens.EYE_PUPIL_QUIET_DP) * loud
        }
        val aside = (look?.aside?.value ?: 0f) * DotoriTokens.EYE_LOOK_DP.dp.toPx()
        scale(scale, scale * (look?.open?.value ?: 1f)) {
            for (side in listOf(-1, 1)) {
                val eye = center + Offset(side * DotoriTokens.EYE_DISTANCE_DP.dp.toPx() / 2, 0f)
                drawCircle(Color(DotoriTokens.EYE_PUPIL_ARGB), (DotoriTokens.EYE_RADIUS_DP + DotoriTokens.EYE_EDGE_DP).dp.toPx(), eye)
                drawCircle(Color(DotoriTokens.EYE_ARGB), DotoriTokens.EYE_RADIUS_DP.dp.toPx(), eye)
                drawCircle(Color(DotoriTokens.EYE_PUPIL_ARGB), pupil.dp.toPx(), eye + Offset(aside, -aside))
            }
        }
    }
}

/** [aside]는 옆을 보는 정도(0 ~ 1), [open]은 눈을 뜬 정도(1이면 다 뜸). */
private class EyesLook(val aside: State<Float>, val open: State<Float>)

private val Glance = CubicBezierEasing(.5f, 0f, .2f, 1f)

@Composable
private fun waitingEyes(): EyesLook {
    val turn = rememberInfiniteTransition(label = "eyes")
    val period = DotoriTokens.EYES_WAIT_MS
    val aside = turn.animateFloat(0f, 0f, infiniteRepeatable(keyframes {
        durationMillis = period
        0f at 0 using Glance
        1f at period / 4
        1f at period * 3 / 5 using Glance
    }), label = "aside")
    val open = turn.animateFloat(1f, 1f, infiniteRepeatable(keyframes {
        durationMillis = period
        1f at period * 90 / 100
        .1f at period * 94 / 100
    }), label = "open")
    return EyesLook(aside, open)
}

@Preview(widthDp = 120)
@Composable
private fun EyesPreview() {
    DotoriTheme {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(12.dp)) {
            DotoriEyes(EyesMode.Waiting)
            DotoriEyes(EyesMode.Listening, level = { 1f })
        }
    }
}
