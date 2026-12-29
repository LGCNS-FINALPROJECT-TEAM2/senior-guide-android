package kr.co.lgcns.dotori.ui.component

import android.graphics.Paint
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp

/** 그림자 한 겹. 값은 Design token의 Y와 radius(dp) 그대로다. */
internal data class Shade(val y: Float, val radius: Float, val argb: Long)

/**
 * Design token의 radius를 [Paint.setShadowLayer]의 radius로 바꾼다(둘 다 px).
 * 토큰의 radius는 번지는 폭이고 그 절반이 표준편차다. setShadowLayer는 표준편차를 radius x 0.57735 + 0.5로 셈한다.
 */
internal fun shadowLayerRadius(radius: Float): Float = ((radius / 2 - .5f) / .57735f).coerceAtLeast(.01f)

/** 면의 바깥에만 그림자를 그린다. 비치는 면(맑은 카드, 흰 버튼) 밑으로 그림자가 비치지 않는다. */
internal fun Modifier.outerShadow(shape: Shape, shades: List<Shade>): Modifier = if (shades.isEmpty()) this else drawWithCache {
    val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
    val paints = shades.map { shade ->
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            setShadowLayer(shadowLayerRadius(shade.radius.dp.toPx()), 0f, shade.y.dp.toPx(), Color(shade.argb).toArgb())
        }
    }
    onDrawBehind {
        clipPath(path, ClipOp.Difference) { paints.forEach { drawContext.canvas.nativeCanvas.drawPath(path.asAndroidPath(), it) } }
    }
}
