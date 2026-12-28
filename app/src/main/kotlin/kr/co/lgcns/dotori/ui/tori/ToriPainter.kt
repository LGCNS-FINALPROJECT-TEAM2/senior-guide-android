package kr.co.lgcns.dotori.ui.tori

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 토리를 그린다. Compose와 View가 같이 쓴다. 그림을 통째로 돌리지 않고 윤곽의 점마다 자리를 다시 셈해서 몸이 휘어 보인다:
 * 고개 돌리기 → 눌림 → 휨 → 꼭지 → 구르기 순서다. 점이 2,500개쯤이고, 움직일 때만 부른다.
 */
internal class ToriPainter {
    /** [depth]가 클수록 고개를 돌릴 때 많이 움직인다(입체로 보임). */
    private class Part(data: String, val color: Int, val depth: Float, val cap: Boolean, val clip: Int = NONE, val fine: Boolean = false) {
        val points: FloatArray
        /** 점마다 미리 셈해 둔 값: 가운데에서의 거리, 바닥에서의 높이, 높이 비율, 가장자리에서 줄어드는 정도, 꼭지 쪽 비율 둘. */
        val far: FloatArray; val high: FloatArray; val u: FloatArray; val edge: FloatArray; val tip: FloatArray; val tip2: FloatArray
        val path = Path()

        init {
            points = NUMBER.findAll(data).map { it.value.toFloat() }.toList().toFloatArray()
            val n = points.size / 2
            far = FloatArray(n) { points[it * 2] - CENTER }
            high = FloatArray(n) { points[it * 2 + 1] - GROUND }
            u = FloatArray(n) { -high[it] / HEIGHT }
            edge = FloatArray(n) { edgeOf(far[it]) }
            tip = FloatArray(n) { tipOf(u[it]).pow(1.6f) }
            tip2 = FloatArray(n) { tipOf(u[it]).let { z -> z * z } }
        }
    }

    private val body = Part(ToriPaths.BODY0, 0xFFE5852E.toInt(), 0f, false)
    private val cap = Part(ToriPaths.CAP0, 0xFFB4470F.toInt(), 0f, true)
    private val parts = listOf(
        body,
        Part(ToriPaths.BODY1, 0xFFFFB650.toInt(), 34f, false, BODY),
        cap,
        Part(ToriPaths.CAP1, 0xFFDA651F.toInt(), 26f, true, CAP),
        Part(ToriPaths.CUT, 0xFFF29145.toInt(), 10f, true, CAP),
    )

    // 빛과 그늘. 단색 면 위에 투명한 그라데이션만 얹는다. 좌표는 바닥 가운데가 (0, 0)인 그림의 단위다.
    private val bodyLight = light(RadialGradient(-190f, -300f, 430f, 0x9EFFF3CF.toInt(), 0x00FFF3CF, Shader.TileMode.CLAMP))
    private val bodyShade = light(LinearGradient(-60f, -420f, 330f, 10f, intArrayOf(0x00C2560E, 0x66B84A08), floatArrayOf(.45f, 1f), Shader.TileMode.CLAMP))
    private val capLight = light(RadialGradient(-210f, -600f, 400f, 0x99FFC27A.toInt(), 0x00FFC27A, Shader.TileMode.CLAMP))
    private val capShade = light(LinearGradient(-40f, -760f, 400f, -380f, intArrayOf(0x007A2A02, 0x6B7A2A02), floatArrayOf(.4f, 1f), Shader.TileMode.CLAMP))
    private val underCap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x38B4470F }

    private fun light(shader: Shader) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }

    /** 몸을 그린 뒤, 깍정이를 그리기 전: 몸의 빛과 그늘, 깍정이가 몸에 드리운 그늘. */
    private fun lightBody(canvas: Canvas) {
        val saved = canvas.save()
        canvas.clipPath(body.path)
        canvas.drawRect(-480f, -560f, 480f, 40f, bodyLight)
        canvas.drawRect(-480f, -560f, 480f, 40f, bodyShade)
        canvas.translate(6f, 26f)
        canvas.drawPath(cap.path, underCap)
        canvas.restoreToCount(saved)
    }

    private fun lightCap(canvas: Canvas) {
        val saved = canvas.save()
        canvas.clipPath(cap.path)
        canvas.drawRect(-480f, -920f, 480f, -280f, capLight)
        canvas.drawRect(-480f, -920f, 480f, -280f, capShade)
        canvas.restoreToCount(saved)
    }

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val curve = Path()

    // 이번에 그릴 자세에서 한 번만 셈하는 값.
    private var turn = 0f; private var pitch = 0f; private var squash = 1f; private var widen = 1f; private var bend = 0f
    private var stem = 0f; private var stemY = 0f; private var roll = 0f; private var cosR = 1f; private var sinR = 0f
    private var outX = 0f; private var outY = 0f

    private fun ready(m: ToriMotion) {
        turn = m[Joint.Turn]; pitch = m[Joint.Pitch]; squash = m[Joint.Squash]; bend = m[Joint.Bend]; roll = m[Joint.Roll]
        widen = 1f / sqrt(squash); stem = .62f * tanh(m[Joint.Stem] / .62f); stemY = .7f * tanh(m[Joint.StemY] / .7f)
        cosR = cos(roll); sinR = sin(roll)
    }

    private fun place(far: Float, high: Float, u: Float, edge: Float, tip: Float, tip2: Float, depth: Float, liftCap: Float) {
        var x = far * (1f - .045f * abs(turn)) + turn * depth * edge * 2f
        var y = high + pitch * depth * edge * 1.3f + liftCap
        x *= widen + (1f - squash) * .35f * (1f - u)
        y *= squash
        x += bend * HEIGHT * .2f * u * u + stem * 175f * tip
        y += stemY * 70f * tip2 + abs(stem) * 30f * tip2
        val yy = y + ROUND
        outX = x * cosR - yy * sinR + ROUND * roll
        outY = x * sinR + yy * cosR - ROUND
    }

    private fun placeAt(x: Float, y: Float, depth: Float) {
        val far = x - CENTER; val high = y - GROUND; val u = -high / HEIGHT; val z = tipOf(u)
        place(far, high, u, edgeOf(far), z.pow(1.6f), z * z, depth, 0f)
    }

    private val six = FloatArray(6)

    private fun shape(part: Part, lift: Float) {
        val p = part.path
        p.rewind()
        fun at(i: Int) = place(part.far[i], part.high[i], part.u[i], part.edge[i], part.tip[i], part.tip2[i], part.depth, if (part.cap) lift else 0f)
        at(0)
        p.moveTo(outX, outY)
        var i = 1
        while (i + 2 < part.far.size) {
            for (k in 0..2) { at(i + k); six[k * 2] = outX; six[k * 2 + 1] = outY }
            p.cubicTo(six[0], six[1], six[2], six[3], six[4], six[5])
            i += 3
        }
        p.close()
    }

    /**
     * 바닥 가운데가 ([x], [bottom])이고 너비가 [width]px인 토리를 그린다. [widthDp]가 작으면 무늬를 빼고 눈과 입을 조금 키운다.
     * [shadow]가 0이 아니면 그 색으로 윤곽 아래에 옅은 그림자를 둔다(다른 앱 위의 토리 버튼).
     */
    fun draw(canvas: Canvas, motion: ToriMotion, x: Float, bottom: Float, width: Float, widthDp: Float, detailFromDp: Float, shadow: Int = 0) {
        ready(motion)
        val scale = width / WIDTH
        val lift = motion[Joint.StemY] * 10f
        val detail = widthDp >= detailFromDp
        val fade = motion[Joint.Fade].coerceIn(0f, 1f)
        val saved = canvas.save()
        canvas.translate(x, bottom)
        canvas.scale(scale, scale)
        for (part in parts) if (detail || !part.fine) shape(part, lift)
        if (shadow != 0) {
            fill.color = body.color
            fill.setShadowLayer(3f / scale * width / widthDp, 0f, 1.5f / scale * width / widthDp, shadow)
            curve.rewind()
            curve.op(body.path, cap.path, Path.Op.UNION)
            canvas.drawPath(curve, fill)
            fill.clearShadowLayer()
        }
        for (part in parts) {
            if (part.fine && !detail) continue
            if (part === cap && fade <= 0f) lightBody(canvas)
            fill.color = muted(part.color, fade)
            if (part.clip == NONE) {
                canvas.drawPath(part.path, fill)
            } else {
                val inner = canvas.save()
                canvas.clipPath(if (part.clip == BODY) body.path else cap.path)
                canvas.drawPath(part.path, fill)
                canvas.restoreToCount(inner)
            }
        }
        if (fade <= 0f) lightCap(canvas)
        face(canvas, motion, widthDp)
        canvas.restoreToCount(saved)
    }

    private fun face(canvas: Canvas, m: ToriMotion, widthDp: Float) {
        val few = ((150f - widthDp) / 90f).coerceIn(0f, 1f)
        val tilt = roll * DEGREES + bend * 13f
        val joy = m[Joint.Joy].coerceIn(0f, 1f)
        val wide = m[Joint.Wide]
        val grow = (1f + wide * .1f) * (1f + few * .2f)
        val nap = m[Joint.Nap] > .6f || m.lid > .62f
        val open = joy < .5f && !nap
        val lid = max(.05f, 1f - m.lid)
        for (i in 0..1) {
            placeAt(if (i == 0) 447f else 778f, if (i == 0) 780.5f else 762.5f, 62f)
            val far = max(0f, (if (i == 0) -1f else 1f) * turn)
            val r = 74f * grow
            val saved = canvas.save()
            canvas.translate(outX, outY)
            canvas.rotate(tilt)
            if (open) {
                fill.color = WHITE
                val rx = r * (1f - far * .2f); val ry = r * lid
                canvas.drawOval(-rx, -ry, rx, ry, fill)
                fill.color = INK
                val p = 47f * (1f + wide * .06f) * (1f + few * .2f)
                val px = p * (1f - far * .2f); val py = p * max(.12f, lid)
                val cx = r * (m[Joint.LookX] * .34f + if (i == 0) .07f else -.07f); val cy = r * m[Joint.LookY] * .34f * lid
                canvas.drawOval(cx - px, cy - py, cx + px, cy + py, fill)
            } else {
                line.color = INK
                line.strokeWidth = 22f + few * 8f
                curve.rewind()
                if (nap && joy < .5f) {
                    curve.moveTo(-r * .66f, r * .02f); curve.quadTo(0f, r * .6f, r * .66f, r * .02f)
                } else {
                    curve.moveTo(-r * .72f, r * .26f); curve.quadTo(0f, -r * .86f, r * .72f, r * .26f)
                }
                canvas.drawPath(curve, line)
            }
            canvas.restoreToCount(saved)
        }
        placeAt(616f, 802f, 66f)
        val flat = m[Joint.Flat].coerceIn(0f, 1f)
        val w = 46f + joy * 18f - flat * 12f
        val a = 30f + joy * 10f - flat * 42f
        val b = 38f + joy * 62f - flat * 46f
        val saved = canvas.save()
        canvas.translate(outX, outY)
        canvas.rotate(tilt - 5f)
        val s = 1f + few * (.32f - .3f * joy)
        canvas.scale(s, s)
        curve.rewind()
        curve.moveTo(-w, 0f)
        curve.cubicTo(-w * .5f, a, w * .5f, a, w, 0f)
        curve.cubicTo(w * .55f, b, -w * .55f, b, -w, 0f)
        curve.close()
        fill.color = INK
        canvas.drawPath(curve, fill)
        line.color = INK
        line.strokeWidth = 15f
        canvas.drawPath(curve, line)
        canvas.restoreToCount(saved)
    }

    companion object {
        /** 원본 그림에서의 너비와 높이(꼭지 끝까지). */
        private const val WIDTH = 775f
        private const val CENTER = 618f
        private const val GROUND = 1065f
        private const val HEIGHT = 884f
        private const val ROUND = 430f
        private const val DEGREES = 57.3f
        private const val NONE = 0
        private const val BODY = 1
        private const val CAP = 2
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val INK = 0xFF17130F.toInt()
        private val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

        /** 높이를 너비로 나눈 값. 자리를 잡을 때 쓴다. */
        const val RATIO = 1.16f

        private fun edgeOf(far: Float) = 1f - min(1f, (far / 400f) * (far / 400f))
        private fun tipOf(u: Float) = max(0f, (u - .6f) / .4f)

        /** 색을 뺀다: 채도를 0.3배로 줄이고 1.12배 밝힌다. 그림 전체에 필터를 씌우지 않고 색마다 미리 섞는다. */
        internal fun muted(color: Int, fade: Float): Int {
            if (fade <= 0f) return color
            val r = color shr 16 and 255; val g = color shr 8 and 255; val b = color and 255
            val gray = .213f * r + .715f * g + .072f * b
            fun mix(c: Int): Int {
                val pale = ((gray + (c - gray) * .3f) * 1.12f).coerceAtMost(255f)
                return (c + (pale - c) * fade).toInt()
            }
            return (255 shl 24) or (mix(r) shl 16) or (mix(g) shl 8) or mix(b)
        }
    }
}
