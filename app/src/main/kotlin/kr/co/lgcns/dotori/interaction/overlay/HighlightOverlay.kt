package kr.co.lgcns.dotori.interaction.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextUtils
import android.text.style.LineHeightSpan
import android.text.TextPaint
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.ui.design.DotoriTokens

/**
 * 302 · 303 · 305 강조 테두리와 말풍선을 다른 앱 위에 그린다(3.4.1.3).
 *
 * 무엇을 언제 보일지는 [kr.co.lgcns.dotori.guide.highlight.HighlightSession]이 정하고, 이 클래스는 받은 명령대로 그리기만 한다.
 * 창은 [SingleOverlay]로 하나만 둔다. 화면 터치는 막지 않는다(FLAG_NOT_TOUCHABLE): 사용자가 강조된 버튼을 직접 누른다.
 * 접근성 서비스와의 연결은 충돌 정리 뒤 석주님이 한다(12/23 안내). 지금은 [apply]만 열어 둔다.
 *
 * @param context 접근성 서비스(TYPE_ACCESSIBILITY_OVERLAY를 쓰려면 서비스 Context여야 한다).
 * @param onArea 강조가 차지한 곳(테두리 바깥 끝, 말풍선. 화면 기준 px)이 바뀔 때마다 부른다. 지우면 빈 목록.
 *   토리 버튼 창의 [ToriButtonOverlay.avoid]에 이으면 겹칠 때 토리 버튼이 비켜 준다.
 * @param allowOverlap 빈자리가 없으면 가장 적게 덮는 자리에 말풍선을 그린다. 터치는 아래 버튼으로 지나간다.
 *   폰의 내비게이션 바는 화면에서 직접 재어 피한다.
 */
class HighlightOverlay(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onArea: (List<Box>) -> Unit = {},
    private val allowInteriorGap: Boolean = false,
    private val allowOverlap: Boolean = false,
) : HighlightDisplay {
    private val overlay = SingleOverlay<HighlightView>(
        add = { windowManager.addView(it, params()) },
        remove = { windowManager.removeViewImmediate(it) },
    )

    val isShowing: Boolean get() = overlay.isShowing
    private var shownStep: String? = null

    /**
     * [command]를 그린다. Show를 띄우는 데 성공했을 때만 true를 돌려준다. 그때 [onShown]을 부른다
     * (부르는 쪽은 여기서 [HighlightSession.displayed]와 음성을 처리한다. 표시 성공 후에만 발화).
     *
     * @param neighbors 같은 화면의 다른 누를 곳들. 바깥 테두리가 이웃을 덮으면 안쪽 테두리로 그린다.
     * @param keepClear 말풍선이 덮으면 안 되는 곳(가는날 줄, 토리 버튼 등). [neighbors]도 함께 피한다.
     */
    fun apply(
        command: HighlightCommand,
        neighbors: List<Box> = emptyList(),
        keepClear: List<Box> = emptyList(),
        onShown: (HighlightCommand.Show) -> Unit = {},
    ): Boolean = when (command) {
        is HighlightCommand.Show -> {
            val shown = if (shownStep == command.step &&
                overlay.current?.updateTarget(command, neighbors, keepClear) == true) {
                true
            } else {
                overlay.hide()
                val view = HighlightView(context, command.target, command.message, neighbors, keepClear, onArea,
                    allowInteriorGap, command.choices, balanceStationHint = command.step == "e03d-scroll-station",
                    allowOverlap = allowOverlap, trainChoices = command.step == "e09-pick-train")
                // 말풍선만 그릴 때는 가리지 않고 배치할 자리가 있어야 한다.
                view.aloneFits(windowManager) && overlay.show { view }
            }
            shownStep = command.step.takeIf { shown }
            if (shown) onShown(command) else onArea(emptyList())
            shown
        }
        is HighlightCommand.Hide -> {
            hide()
            false
        }
        HighlightCommand.Keep -> false
    }

    override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean =
        apply(command, neighbors, keepClear)

    override fun hide() {
        shownStep = null
        overlay.hide()
        onArea(emptyList())
    }

    private fun params() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "DotoriHighlight"
    }
}

/** 강조 한 벌(테두리 + 말풍선 + 꼬리). 좌표는 화면 기준 px로 받아 창 위치만큼 옮겨 그린다. */
@SuppressLint("ViewConstructor")
internal class HighlightView(
    context: Context,
    /** null이면 강조 없이 말풍선만 그린다. */
    private var target: Box?,
    private val message: String,
    private var neighbors: List<Box>,
    private var keepClear: List<Box>,
    private val onArea: (List<Box>) -> Unit = {},
    private val allowInteriorGap: Boolean = false,
    private val choices: List<Box> = emptyList(),
    private val balanceStationHint: Boolean = false,
    private val allowOverlap: Boolean = false,
    private val trainChoices: Boolean = false,
) : View(context) {
    private var lastArea: List<Box>? = null
    private data class ScrollBubble(val layout: StaticLayout, val screenBox: Box, val textOffsetY: Float)
    private var scrollBubble: ScrollBubble? = null

    /** 같은 안내의 좌표가 확정되면 기존 창에서 다음 프레임만 다시 그린다. */
    fun updateTarget(command: HighlightCommand.Show, adjacent: List<Box>, avoid: List<Box>): Boolean {
        if (!isAttachedToWindow || target == null || command.target == null ||
            message != command.message || choices != command.choices) return false
        target = command.target
        neighbors = adjacent
        keepClear = avoid
        invalidate()
        return true
    }

    /** 그린 곳을 화면 기준으로 알린다. 같은 값이면 다시 부르지 않는다. */
    private fun report(area: List<Box>) {
        if (area == lastArea) return
        lastArea = area
        onArea(area)
    }

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, BUBBLE_TEXT_SP, resources.displayMetrics)
        isFakeBoldText = true
    }
    private val tail = Path()

    init {
        // 테두리 · 말풍선은 TalkBack이 읽지 않는다. 안내 문장은 음성으로 따로 읽는다.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    /**
     * 강조 없이 말풍선만 그릴 때, 이 화면에서 비켜야 할 곳을 덮지 않고 놓을 자리가 있는지. 창을 띄우기 전에 본다.
     * 강조 대상이 있으면 강조선은 보이므로 늘 true다(말풍선만 생략하는 기존 동작).
     */
    fun aloneFits(windowManager: WindowManager): Boolean {
        if (target != null || choices.isNotEmpty()) return true
        if (message.isBlank()) return false
        val metrics = windowManager.currentWindowMetrics
        val bars = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
        val screenWidth = metrics.bounds.width()
        val pad = BUBBLE_PADDING_DP * dp
        val margin = DotoriTokens.OVERLAY_SCREEN_MARGIN_DP * dp
        val textWidth = bubbleTextWidth(screenWidth, pad, margin)
        val bounds = metrics.bounds
        val avoid = keepClear + neighbors
        val blockers = if (allowInteriorGap) avoid.map {
            Box(it.left - bounds.left, it.top - bounds.top, it.right - bounds.left, it.bottom - bounds.top)
        } else avoid
        fun place(height: Float) = BubblePlacement.alone(
            bubbleWidth = textWidth + 2 * pad,
            bubbleHeight = height,
            screenWidth = screenWidth.toFloat(),
            screenHeight = bounds.height().toFloat(),
            margin = margin,
            keepClear = blockers,
            safeTop = bars.top.toFloat(),
            safeBottom = bars.bottom.toFloat(),
            allowInteriorGap = allowInteriorGap,
            allowOverlap = allowOverlap,
        )
        var layout = bubbleLayout(textWidth)
        var textOffsetY = pad
        var spot = place(layout.height + 2 * pad)
        if (allowInteriorGap && !spot.clear && layout.lineCount == 1) {
            // A short direction can drop unused font space without shrinking the glyphs.
            val ink = Rect()
            type.getTextBounds(message, 0, message.length, ink)
            if (!ink.isEmpty) {
                val compactLayout = bubbleLayout(textWidth, compact = true)
                if (compactLayout.lineCount == 1 && compactLayout.getEllipsisCount(0) == 0) {
                    val compactPad = SCROLL_COMPACT_PADDING_DP * dp
                    layout = compactLayout
                    textOffsetY = compactPad - (layout.getLineBaseline(0) + ink.top)
                    spot = place(ink.height() + 2 * compactPad)
                }
            }
        }
        if (allowInteriorGap && spot.clear) {
            val box = if (balanceStationHint) BubblePlacement.balanceStationHint(
                spot.box, screenWidth.toFloat(), bars.top + margin, resources.configuration.fontScale, blockers,
            ) else spot.box
            // The overlay can receive different insets and a different screen origin after attachment.
            // Draw the very same screen rectangle that passed the system bar and button checks.
            scrollBubble = ScrollBubble(layout,
                Box(box.left + bounds.left, box.top + bounds.top, box.right + bounds.left, box.bottom + bounds.top),
                textOffsetY)
        }
        return spot.clear
    }

    /** 확정본 4 · 5쪽: 폭은 화면의 90%까지, 글자 20sp · 줄 높이 30, 한 줄 54dp · 두 줄 84dp(위아래 여백 12dp). */
    private fun bubbleTextWidth(screenWidth: Int, pad: Float, margin: Float): Int {
        val maximum = (minOf(screenWidth - 2 * margin, screenWidth * BUBBLE_MAX_WIDTH_RATIO) - 2 * pad)
            .toInt().coerceAtLeast(1)
        if (!allowInteriorGap || target != null) return maximum
        return kotlin.math.ceil(type.measureText(message)).toInt().coerceIn(1, maximum)
    }

    private fun bubbleLayout(textWidth: Int, compact: Boolean = false): StaticLayout {
        val text = if (compact) message else SpannableString(message).apply {
            val lineHeight = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, BUBBLE_LINE_SP, resources.displayMetrics)
            setSpan(LineHeightSpan.Standard(lineHeight.toInt()), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, type, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(BUBBLE_MAX_LINES)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
    }

    override fun onDraw(canvas: Canvas) {
        val origin = IntArray(2)
        getLocationOnScreen(origin)
        val dx = -origin[0].toFloat()
        val dy = -origin[1].toFloat()
        fun Box.local() = Box(left + dx, top + dy, right + dx, bottom + dy)
        scrollBubble?.let { bubble ->
            val local = bubble.screenBox.local()
            if (local.left < 0f || local.top < 0f || local.right > width || local.bottom > height) {
                return report(emptyList())
            }
            drawBubbleBody(canvas, local, bubble.layout, bubble.textOffsetY)
            return report(listOf(bubble.screenBox))
        }
        val aim = target
        val side = aim?.let { HighlightFit.side(it, neighbors, dp) }
        fun outline(shape: HighlightShape) {
            val corner = DotoriTokens.HIGHLIGHT_CORNER_DP * dp
            paint.style = Paint.Style.STROKE
            paint.color = DotoriTokens.HIGHLIGHT_OUTER_ARGB.toInt()
            paint.strokeWidth = shape.outerWidth
            canvas.drawRoundRect(shape.outer.toRectF(), corner + shape.strokeWidth, corner + shape.strokeWidth, paint)
            paint.color = DotoriTokens.HIGHLIGHT_ARGB.toInt()
            paint.strokeWidth = shape.strokeWidth
            canvas.drawRoundRect(shape.stroke.toRectF(), corner, corner, paint)
        }

        if (aim != null) {
            val local = aim.local()
            outline(if (side == HighlightSide.INSIDE) HighlightFit.inside(local, dp)
                else HighlightGeometry.shape(local, dp, width.toFloat(), height.toFloat()))
        }
        if (trainChoices) {
            val saved = canvas.save()
            for (card in neighbors + choices) canvas.clipOutRect(card.local().toRectF())
            for (choice in choices) {
                outline(HighlightGeometry.shape(choice.local(), dp, width.toFloat(), height.toFloat(), insetDp = 0f))
            }
            canvas.restoreToCount(saved)
        } else {
            for (choice in choices) outline(HighlightFit.inside(choice.local(), dp))
        }

        val drawn = aim?.let { if (side == HighlightSide.INSIDE) it else HighlightFit.outsideReach(it, dp) }
        val outlines = listOfNotNull(drawn) + choices
        if (message.isBlank()) return report(outlines)
        // 말풍선: 테두리 바깥에, 비켜야 할 곳을 덮지 않는 쪽으로(BubblePlacement).
        val pad = BUBBLE_PADDING_DP * dp
        val margin = DotoriTokens.OVERLAY_SCREEN_MARGIN_DP * dp
        // 확정본 4 · 5쪽: 폭은 화면의 90%까지, 글자 20sp · 줄 높이 30, 한 줄 54dp · 두 줄 84dp(위아래 여백 12dp).
        val textWidth = bubbleTextWidth(width, pad, margin)
        val layout = bubbleLayout(textWidth)
        // 시스템 바 높이. 창이 시스템 바 위까지 덮으므로 말풍선이 시계 · 배터리 · 내비게이션 바를 가리지 않게 뺀다.
        val bars = rootWindowInsets?.getInsets(WindowInsets.Type.systemBars())
        val safeBottom = (bars?.bottom?.toFloat() ?: 0f).let { inset ->
            if (!allowOverlap) inset
            else BubblePlacement.safeBottom(inset, (origin[1] + height).toFloat(), navigationBarTop())
        }
        // 같은 화면의 다른 선택지도 덮지 않는다(305 역 목록, 303 열차 목록).
        val avoid = (keepClear + choices + neighbors.filter { it != aim }).map { it.local() }
        val spot = if (aim == null) BubblePlacement.alone(
            bubbleWidth = textWidth + 2 * pad,
            bubbleHeight = layout.height + 2 * pad,
            screenWidth = width.toFloat(),
            screenHeight = height.toFloat(),
            margin = margin,
            keepClear = avoid,
            safeTop = bars?.top?.toFloat() ?: 0f,
            safeBottom = safeBottom,
            allowInteriorGap = allowInteriorGap,
            allowOverlap = allowOverlap,
        ) else BubblePlacement.place(
            highlight = drawn!!.local(),
            bubbleWidth = textWidth + 2 * pad,
            bubbleHeight = layout.height + 2 * pad,
            screenWidth = width.toFloat(),
            screenHeight = height.toFloat(),
            margin = margin,
            gap = BUBBLE_GAP_DP * dp,
            tailHeight = BUBBLE_TAIL_DP * dp,
            tailHalfWidth = BUBBLE_TAIL_DP * dp,
            corner = BUBBLE_CORNER_DP * dp,
            keepClear = avoid,
            safeTop = bars?.top?.toFloat() ?: 0f,
            safeBottom = safeBottom,
            allowOverlap = allowOverlap,
        )
        // 놓을 자리가 없으면(가는날 · 역 교환 아이콘 등을 덮게 되면) 말풍선은 보류하고 강조만 남긴다. 안내는 음성으로 간다.
        if (!spot.clear) return report(outlines)
        val box = spot.box
        val tailSize = BUBBLE_TAIL_DP * dp
        paint.style = Paint.Style.FILL
        paint.color = BUBBLE_ARGB.toInt()
        canvas.drawRoundRect(box.toRectF(), BUBBLE_CORNER_DP * dp, BUBBLE_CORNER_DP * dp, paint)
        tail.reset()
        when (spot.tail) {
            TailDirection.UP -> {
                tail.moveTo(spot.tailX - tailSize, box.top)
                tail.lineTo(spot.tailX, box.top - tailSize)
                tail.lineTo(spot.tailX + tailSize, box.top)
            }
            TailDirection.DOWN -> {
                tail.moveTo(spot.tailX - tailSize, box.bottom)
                tail.lineTo(spot.tailX, box.bottom + tailSize)
                tail.lineTo(spot.tailX + tailSize, box.bottom)
            }
            TailDirection.NONE -> Unit
        }
        if (!tail.isEmpty) {
            tail.close()
            canvas.drawPath(tail, paint)
        }
        drawBubbleText(canvas, box, layout)
        val tailArea = spot.tailArea?.let { Box(it.left - dx, it.top - dy, it.right - dx, it.bottom - dy) }
        report(outlines + listOfNotNull(Box(box.left - dx, box.top - dy, box.right - dx, box.bottom - dy), tailArea))
    }

    private fun navigationBarTop(): Float {
        val metrics = context.getSystemService(WindowManager::class.java).currentWindowMetrics
        val bar = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars()).bottom
        return (metrics.bounds.bottom - bar).toFloat()
    }

    private fun Box.toRectF() = RectF(left, top, right, bottom)

    private fun drawBubbleBody(canvas: Canvas, box: Box, layout: StaticLayout, verticalPad: Float) {
        paint.style = Paint.Style.FILL
        paint.color = BUBBLE_ARGB.toInt()
        canvas.drawRoundRect(box.toRectF(), BUBBLE_CORNER_DP * dp, BUBBLE_CORNER_DP * dp, paint)
        drawBubbleText(canvas, box, layout, verticalPad)
    }

    private fun drawBubbleText(canvas: Canvas, box: Box, layout: StaticLayout, verticalPad: Float = BUBBLE_PADDING_DP * dp) {
        val pad = BUBBLE_PADDING_DP * dp
        canvas.save()
        canvas.translate(box.left + pad, box.top + verticalPad)
        layout.draw(canvas)
        canvas.restore()
    }

    private companion object {
        // 크기는 화면 명세 확정본 4 · 5쪽 값(12/23 해원님). 색 · 모서리 · 좌우 여백은 12/28 Design token이 오면 DotoriTokens로 옮긴다.
        const val BUBBLE_TEXT_SP = 20f
        const val BUBBLE_LINE_SP = 30f
        const val BUBBLE_PADDING_DP = 12f
        const val SCROLL_COMPACT_PADDING_DP = 2f
        const val BUBBLE_MAX_WIDTH_RATIO = 0.9f
        const val BUBBLE_MAX_LINES = 2
        const val BUBBLE_GAP_DP = 8f
        const val BUBBLE_TAIL_DP = 10f
        const val BUBBLE_CORNER_DP = 12f
        const val BUBBLE_ARGB = 0xFF123C40
    }
}
