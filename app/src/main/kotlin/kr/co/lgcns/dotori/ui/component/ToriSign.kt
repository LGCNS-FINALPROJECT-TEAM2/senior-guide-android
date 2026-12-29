package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/**
 * 토리의 안내 표시. 알릴 것이 있을 때만 토리의 오른쪽 위에 하나 나온다. 흰 말풍선에 깍정이 색이고 크기와 자리는 늘 같다.
 * [path]는 가운데가 (0, 0)인 선이고, [dot]은 물음표와 느낌표의 점이 있는 높이다.
 */
enum class ToriSign(internal val path: String = "", internal val dot: Float? = null) {
    /** 인터넷이 끊김 */
    Offline,

    /** 화면을 모름 */
    Ask("M-42 -42C-42 -98 46 -98 46 -40C46 -4 0 -4 0 30", dot = 78f),

    /** 도와드릴 수 없음 */
    No("M-76 0A76 76 0 1 1 76 0A76 76 0 1 1 -76 0ZM-52 -52L52 52"),

    /** 앱에서 진행이 안 됨(품절 등) */
    Bang("M0 -80V20", dot = 76f),

    /** 기다림. 점 셋이 차례로 오른다 */
    Wait,

    /** 다 끝남 */
    Done("M-70 4L-20 54L74 -48"),
}

/** 카드의 토리 곁에 두는 [sign]. 뜻은 카드의 글이 말하므로 TalkBack은 읽지 않는다. */
@Composable
internal fun CardSign(sign: ToriSign, modifier: Modifier = Modifier) {
    val bubble = remember { PathParser().parsePathString(BUBBLE).toPath() }
    val mark = remember(sign) { sign.path.takeIf { it.isNotEmpty() }?.let { PathParser().parsePathString(it).toPath() } }
    val beat = if (sign == ToriSign.Wait && motionAllowed()) {
        rememberInfiniteTransition(label = "sign").animateFloat(0f, 1f, infiniteRepeatable(tween(BEAT_MS, easing = LinearEasing)), label = "beat")
    } else {
        null
    }
    Box(
        modifier.size(DotoriTokens.SIGN_WIDTH_DP.dp, DotoriTokens.SIGN_HEIGHT_DP.dp).drawBehind {
            val unit = size.width / WIDTH
            withTransform({ translate(size.width / 2, size.height / 2 - MIDDLE * unit); scale(unit, unit, Offset.Zero) }) {
                translate(top = 16f) { scale(1.05f, 1.05f, Offset.Zero) { drawPath(bubble, Color(DotoriTokens.INK_ARGB), alpha = .07f) } }
                translate(top = 7f) { scale(1.02f, 1.02f, Offset.Zero) { drawPath(bubble, Color(DotoriTokens.INK_ARGB), alpha = .10f) } }
                drawPath(bubble, Color(DotoriTokens.BUBBLE_ARGB))
                scale(.94f, .94f, Offset.Zero) {
                    mark?.let { drawPath(it, Ink, style = Stroke(LINE, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
                    sign.dot?.let { drawCircle(Ink, DOT / 2, Offset(0f, it)) }
                    if (sign == ToriSign.Wait) dots(beat?.value)
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        if (sign == ToriSign.Offline) {
            Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, Modifier.offset(y = (-2).dp).size(DotoriTokens.SIGN_ICON_DP.dp), Ink)
        }
    }
}

private fun DrawScope.dots(beat: Float?) = repeat(3) { i ->
    val up = if (beat == null) 1f else sin(beat * 2 * PI.toFloat() - i * .95f).coerceAtLeast(0f)
    drawCircle(Ink, 21f, Offset((i - 1) * 66f, if (beat == null) 0f else -26f * up), alpha = .55f + .45f * up)
}

private val Ink = Color(DotoriTokens.ICON_VALUE_ARGB)

/** 말풍선의 윤곽. 꼬리는 왼쪽 아래의 토리를 향한다. 너비 [WIDTH], 세로 가운데 [MIDDLE]. */
private const val BUBBLE = "M-144 -4C-144 -84 -84 -134 0 -134S144 -84 144 -4S84 124 0 124C-20 124 -38 121 -56 115C-78 140 -112 160 -152 164C-134 142 -122 116 -118 86C-134 62 -144 32 -144 -4Z"
private const val WIDTH = 296f
private const val MIDDLE = 15f
private const val LINE = 30f
private const val DOT = 36f
private const val BEAT_MS = 1120

@Preview(name = "안내 표시")
@Composable
private fun SignPreview() {
    DotoriTheme { Row { ToriSign.entries.forEach { CardSign(it) } } }
}
