package kr.co.lgcns.dotori.interaction.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.text.LineBreakConfig
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.DynamicDrawableSpan
import android.text.style.ImageSpan
import android.text.style.LineHeightSpan
import android.util.TypedValue
import androidx.annotation.FontRes
import androidx.core.graphics.withTranslation
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.component.shadowLayerRadius
import kr.co.lgcns.dotori.ui.component.withBackArrow
import kr.co.lgcns.dotori.ui.design.DotoriTokens

internal fun Context.isNight(): Boolean =
    resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

/** 토리의 말을 첫 문장(할 일)과 나머지(덧붙이는 말)로 나눈다. 줄이 바뀌므로 첫 문장의 마침표는 뺀다. 한 문장이면 그대로다. */
internal fun splitSay(message: String): Pair<String, String?> {
    val parts = message.trim().split(SentenceEnd, limit = 2)
    return parts[0] to parts.getOrNull(1)
}

private val SentenceEnd = Regex("\\.\\s+|(?<=[?!])\\s+|\\s*\\n\\s*")

/**
 * 토리가 하는 말의 모양: 흰 면에 먹색 글. 진한 면은 누를 것에만 쓴다. 어두운 화면에서도 같다. 첫 문장은 굵게, 나머지는 그 아래에 보통으로 둔다. 상태([status])는 보통 한 줄이다.
 * 다른 앱 위의 창은 View로 그려서, 글을 재고 그리는 일을 여기 모았다. [maxWidth]는 면의 최대 너비(px)다.
 *
 * @param direction 화면을 밀라는 말이면(305) 누를 곳이 있는 방향. 글 앞에 손가락을 움직일 방향의 화살표가 붙는다. 누를 곳이 아래면 위로 민다.
 */
internal class SayBubble(
    private val context: Context,
    message: String,
    maxWidth: Float,
    private val status: Boolean = false,
    /** 상태 가운데 기다리는 것이면 true. 글 앞에 토리의 안내 표시와 같은 점 셋이 붙는다. */
    private val waiting: Boolean = false,
    private val direction: ScrollDirection? = null,
    /** 버튼 사이의 좁은 틈에 놓을 때. 글자는 그대로 두고 위아래 여백만 줄인다. */
    compact: Boolean = false,
) {
    private val dp = context.resources.displayMetrics.density
    private val padX = DotoriTokens.BUBBLE_PADDING_X_DP * dp
    private val padY = dp * when {
        compact -> COMPACT_PADDING_Y_DP
        status -> DotoriTokens.STATUS_PADDING_Y_DP
        context.isLargeText() -> DotoriTokens.BUBBLE_LARGE_PADDING_Y_DP
        else -> DotoriTokens.BUBBLE_PADDING_Y_DP
    }
    private val gap = DotoriTokens.BUBBLE_DETAIL_GAP_DP * dp
    private val arrowSpace = dp * when {
        waiting -> DotoriTokens.STATUS_DOTS_WIDTH_DP + DotoriTokens.STATUS_DOTS_GAP_DP
        direction != null -> DotoriTokens.BUBBLE_ARROW_DP + DotoriTokens.BUBBLE_ARROW_GAP_DP
        else -> 0f
    }
    private val lines: List<StaticLayout>
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DotoriTokens.BUBBLE_ARGB.toInt()
        // 상태는 딤 없이 뜬다. 그림자를 낮춰 버튼처럼 떠 보이지 않게 하고, 흰 화면에서도 가장자리가 보이게 옅은 선을 두른다.
        if (status) {
            setShadowLayer(shadowLayerRadius(DotoriTokens.STATUS_SHADOW_RADIUS_DP * dp), 0f, DotoriTokens.STATUS_SHADOW_Y_DP * dp, DotoriTokens.STATUS_SHADOW_ARGB.toInt())
        } else {
            setShadowLayer(shadowLayerRadius(DotoriTokens.BUBBLE_SHADOW_RADIUS_DP * dp), 0f, DotoriTokens.BUBBLE_SHADOW_Y_DP * dp, DotoriTokens.BUBBLE_SHADOW_ARGB.toInt())
        }
    }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DotoriTokens.STATUS_EDGE_ARGB.toInt()
        style = Paint.Style.STROKE
        strokeWidth = dp
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val face = Path()

    val width: Float
    val height: Float

    init {
        val room = (maxWidth - 2 * padX - arrowSpace).toInt().coerceAtLeast(1)
        lines = if (status) {
            listOf(layout(message, R.font.kakao_big_sans_regular, DotoriTokens.SMALL_SP, DotoriTokens.ROW_LINE_EM, 0f, room))
        } else {
            val (first, rest) = splitSay(message)
            listOfNotNull(
                layout(first, R.font.kakao_big_sans_bold, DotoriTokens.BODY_SP, DotoriTokens.ROW_LINE_EM, DotoriTokens.KEY_MANY_TRACKING_EM, room),
                rest?.let { layout(it, R.font.kakao_big_sans_regular, DotoriTokens.SMALL_SP, DotoriTokens.BUBBLE_DETAIL_LINE_EM, 0f, room) },
            )
        }
        // 접힌 글은 상자를 가장 긴 줄에 맞춘다. 그대로 두면 오른쪽에 빈칸이 남는다.
        width = lines.maxOf { l -> ceil((0 until l.lineCount).maxOf(l::getLineWidth)) } + 2 * padX + arrowSpace
        height = lines.sumOf { it.height } + gap * (lines.size - 1) + 2 * padY
    }

    private fun layout(text: String, @FontRes font: Int, size: Float, line: Float, tracking: Float, room: Int): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = DotoriTokens.ON_BUBBLE_ARGB.toInt()
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, context.resources.displayMetrics)
            typeface = context.resources.getFont(font)
            letterSpacing = tracking
            textLocale = Locale.KOREAN // 폰의 언어가 한국어가 아니어도 낱말 단위로 줄을 바꾸게 한다
        }
        val shown = SpannableString(withBackArrow(text.keepTogether()).text)
        shown.setSpan(EvenLine((paint.textSize * line).roundToInt()), 0, shown.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        shown.indices.filter { shown[it] == ARROW_MARK }.forEach { at ->
            shown.setSpan(ImageSpan(backArrow(paint), DynamicDrawableSpan.ALIGN_CENTER), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val builder = StaticLayout.Builder.obtain(shown, 0, shown.length, paint, room)
            .setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED).setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE).setIncludePad(false)
        // 낱말 가운데에서 끊지 않는 설정. 앱 안의 글(LineBreak.Heading)과 같다. 한국어는 안드로이드 15에서 확인했고, 13에서는 끊긴다.
        if (Build.VERSION.SDK_INT >= 33) {
            builder.setLineBreakConfig(
                LineBreakConfig.Builder().setLineBreakStyle(LineBreakConfig.LINE_BREAK_STYLE_LOOSE)
                    .setLineBreakWordStyle(LineBreakConfig.LINE_BREAK_WORD_STYLE_PHRASE).build(),
            )
        }
        return builder.build()
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    private fun backArrow(paint: TextPaint) = context.getDrawable(R.drawable.ic_back)!!.mutate().apply {
        val side = (paint.textSize * ARROW_EM).roundToInt()
        setBounds(0, 0, side, side)
        setTint(paint.color)
    }

    /**
     * [box]에 그린다. [tail]은 토리 옆에 둘 때 토리를 향하는 옆면의 꼬리다. 누를 곳 곁이면 [point]에 꼬리 끝의 가로 자리를 주고,
     * [pointUp]이면 위쪽(누를 곳이 말풍선 위), 아니면 아래쪽에서 나온다. [seconds]는 기다리는 점이 움직인 시간이고 null이면 멈춘 모습이다.
     */
    fun draw(canvas: Canvas, box: Box, tail: Box? = null, point: Float? = null, pointUp: Boolean = false, seconds: Float? = null) {
        val round = minOf(DotoriTokens.BUBBLE_CORNER_DP * dp, box.height / 2)
        face.rewind()
        face.addRoundRect(box.toRectF(), round, round, Path.Direction.CW)
        val arm = Path()
        if (tail != null) {
            val toRight = tail.left >= box.right
            val root = if (toRight) tail.left - 1f else tail.right + 1f // 면과 1px 겹쳐 이음매가 보이지 않게
            arm.moveTo(root, tail.top)
            arm.lineTo(if (toRight) tail.right else tail.left, (tail.top + tail.bottom) / 2)
            arm.lineTo(root, tail.bottom)
        } else if (point != null) {
            val half = DotoriTokens.BUBBLE_POINT_WIDTH_DP * dp / 2
            val x = point.coerceIn(box.left + round + half, maxOf(box.left + round + half, box.right - round - half))
            val high = DotoriTokens.BUBBLE_POINT_HEIGHT_DP * dp
            val root = if (pointUp) box.top + 1f else box.bottom - 1f
            arm.moveTo(x - half, root)
            arm.lineTo(x, if (pointUp) box.top - high else box.bottom + high)
            arm.lineTo(x + half, root)
        }
        if (!arm.isEmpty) {
            arm.close()
            face.op(arm, Path.Op.UNION)
        }
        canvas.drawPath(face, fill)
        if (status) canvas.drawPath(face, edge)
        if (waiting) drawDots(canvas, box, seconds)
        if (direction != null && !waiting) drawArrow(canvas, box, up = direction == ScrollDirection.DOWN)
        canvas.withTranslation(box.left + padX + arrowSpace, box.top + padY) {
            lines.forEach {
                it.draw(this)
                translate(0f, it.height + gap)
            }
        }
    }

    /** 점 셋이 차례로 오른다. 토리의 안내 표시(기다림)와 같은 색과 차례다. */
    private fun drawDots(canvas: Canvas, box: Box, seconds: Float?) {
        val radius = DotoriTokens.STATUS_DOT_DP * dp / 2
        val step = (DotoriTokens.STATUS_DOTS_WIDTH_DP - DotoriTokens.STATUS_DOT_DP) * dp / 2
        repeat(3) { i ->
            val up = if (seconds == null) 1f else sin(seconds * DOT_SPEED - i * DOT_LAG).coerceAtLeast(0f)
            dot.color = DotoriTokens.ICON_VALUE_ARGB.toInt()
            dot.alpha = (255 * (DOT_REST + (1 - DOT_REST) * up)).roundToInt()
            val lift = if (seconds == null) 0f else up * DotoriTokens.STATUS_DOT_LIFT_DP * dp
            canvas.drawCircle(box.left + padX + radius + i * step, (box.top + box.bottom) / 2 - lift, radius, dot)
        }
    }

    private fun drawArrow(canvas: Canvas, box: Box, up: Boolean) {
        val x = box.left + padX + DotoriTokens.BUBBLE_ARROW_DP * dp / 2
        val y = (box.top + box.bottom) / 2
        val half = DotoriTokens.BUBBLE_ARROW_DP * dp * ARROW_HALF * if (up) -1 else 1
        val wing = DotoriTokens.BUBBLE_ARROW_DP * dp * ARROW_WING
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = DotoriTokens.ON_BUBBLE_ARGB.toInt()
            style = Paint.Style.STROKE
            strokeWidth = DotoriTokens.BUBBLE_ARROW_LINE_DP * dp
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        face.rewind()
        face.moveTo(x, y - half)
        face.lineTo(x, y + half)
        face.moveTo(x - wing, y + half - wing * if (up) -1 else 1)
        face.lineTo(x, y + half)
        face.lineTo(x + wing, y + half - wing * if (up) -1 else 1)
        canvas.drawPath(face, line)
    }

    /** 줄 높이를 글자 위아래에 똑같이 나눈다. */
    private class EvenLine(private val height: Int) : LineHeightSpan {
        override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanTop: Int, lineTop: Int, metrics: Paint.FontMetricsInt) {
            val extra = height - (metrics.descent - metrics.ascent)
            metrics.descent += extra / 2
            metrics.ascent = metrics.descent - height
            metrics.top = metrics.ascent
            metrics.bottom = metrics.descent
        }
    }

    companion object {
        private const val ARROW_MARK = '\uFFFD'
        private const val ARROW_EM = 0.8f
        private const val COMPACT_PADDING_Y_DP = 2f
        private const val DOT_SPEED = 5.6f
        private const val DOT_LAG = .95f
        private const val DOT_REST = .5f

        /** 화살표의 자루 절반과 날개. 화살표의 크기에 곱한다. */
        private const val ARROW_HALF = 0.3f
        private const val ARROW_WING = 0.26f

        private fun Context.isLargeText() = resources.configuration.fontScale >= DotoriTokens.BUBBLE_LARGE_SCALE

        /** 누를 곳 곁이나 화면 맨 위아래에 둘 때의 최대 너비(px). 폰 글자를 키우면 화면 끝 여백까지 쓴다. */
        fun widthNear(context: Context, screenWidth: Float): Float {
            val dp = context.resources.displayMetrics.density
            val room = screenWidth - 2 * DotoriTokens.OVERLAY_SCREEN_MARGIN_DP * dp
            return if (context.isLargeText()) room else minOf(DotoriTokens.BUBBLE_MAX_WIDTH_DP * dp, room)
        }

        /** 토리 옆에 둘 때의 최대 너비(px). 화살표가 붙으면([arrow]) 화면 끝 여백까지 쓴다. */
        fun widthBeside(context: Context, tori: Box, screenWidth: Float, arrow: Boolean = false): Float {
            val dp = context.resources.displayMetrics.density
            val side = if (tori.left + tori.right > screenWidth) tori.left else screenWidth - tori.right
            val room = side - (DotoriTokens.BUBBLE_TORI_GAP_DP + (if (arrow) 1 else 2) * DotoriTokens.OVERLAY_SCREEN_MARGIN_DP) * dp
            return minOf((if (arrow) DotoriTokens.BUBBLE_ARROW_MAX_WIDTH_DP else DotoriTokens.BUBBLE_TORI_MAX_WIDTH_DP) * dp, room)
        }
    }
}

internal fun Box.toRectF() = RectF(left, top, right, bottom)
