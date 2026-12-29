package kr.co.lgcns.dotori.interaction.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.ceil
import kotlin.math.floor

/**
 * 토리 버튼 옆에 뜨는 말(310 처음 · 315)과 상태(201.3 「생각 중」). 말풍선만 한 창이고 터치를 받지 않는다.
 * 창은 [SingleOverlay]로 하나만 둔다. 자리와 지우는 때는 [ToriButtonOverlay]가 정한다.
 */
internal class ToriSayOverlay(private val context: Context, private val wm: WindowManager) {
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        fitInsetsTypes = 0
        title = "DotoriBubble"
    }
    private val window = SingleOverlay<View>(add = { wm.addView(it, params) }, remove = { wm.removeViewImmediate(it) })

    /** [tori] 옆에 [text]를 띄운다. 놓을 자리가 없으면 띄우지 않고 false. */
    fun show(text: String, status: Boolean, waiting: Boolean, tori: Box): Boolean {
        window.hide()
        val metrics = wm.currentWindowMetrics
        val bars = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
        val dp = context.resources.displayMetrics.density
        val screen = metrics.bounds.width().toFloat()
        val bubble = SayBubble(context, text, SayBubble.widthBeside(context, tori, screen), status, waiting)
        val spot = BubblePlacement.besideTori(
            tori, bubble.width, bubble.height, screen, metrics.bounds.height().toFloat(),
            margin = DotoriTokens.OVERLAY_SCREEN_MARGIN_DP * dp,
            gap = DotoriTokens.BUBBLE_TORI_GAP_DP * dp,
            tailWidth = DotoriTokens.BUBBLE_TAIL_WIDTH_DP * dp,
            tailHeight = DotoriTokens.BUBBLE_TAIL_HEIGHT_DP * dp,
            safeTop = bars.top.toFloat(), safeBottom = bars.bottom.toFloat(),
        )
        if (!spot.clear) return false
        val tail = requireNotNull(spot.tailArea)
        val space = DotoriTokens.STATUS_SHADOW_SPACE_DP * dp
        params.x = floor(minOf(spot.box.left, tail.left) - space).toInt()
        params.y = floor(spot.box.top - space).toInt()
        params.width = ceil(maxOf(spot.box.right, tail.right) + space).toInt() - params.x
        params.height = ceil(spot.box.bottom + space).toInt() - params.y
        return window.show {
            ToriSayView(context, text, moving = waiting) { canvas, seconds ->
                canvas.translate(-params.x.toFloat(), -params.y.toFloat())
                bubble.draw(canvas, spot.box, tail, seconds = seconds)
            }
        }
    }

    fun hide() {
        window.hide()
    }
}

/**
 * 창이 떴다는 접근성 이벤트를 내지 않는다. 터치를 받지 않는 창은 창 목록에 없어서 화면을 읽는 쪽이 우리 창인 줄 모르고,
 * 대상 앱의 화면이 바뀐 것으로 보아 기다리던 읽기를 취소한다. TalkBack에는 한 번 알리는 것으로 대신한다.
 */
@SuppressLint("ViewConstructor")
private class ToriSayView(
    context: Context, private val text: String, moving: Boolean, private val paint: (Canvas, Float?) -> Unit,
) : View(context) {
    // 기다리는 점만 움직인다. 폰에서 애니메이션을 껐으면 멈춘 모습이다.
    private val moving = moving && ValueAnimator.areAnimatorsEnabled()
    private val start = SystemClock.uptimeMillis()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        fadeIn()
        @Suppress("DEPRECATION") // 포커스를 받지 못하는 창이라 다른 알림 방법이 닿지 않는다.
        announceForAccessibility(text)
    }

    override fun onDraw(canvas: Canvas) {
        paint(canvas, if (moving) (SystemClock.uptimeMillis() - start) / 1000f else null)
        if (moving) postInvalidateOnAnimation()
    }
}

/** 다른 앱 위에 뜨는 것은 제자리에서 투명도만으로 나타난다. 폰에서 애니메이션을 껐으면 바로 보인다. */
internal fun View.fadeIn() {
    alpha = 0f
    animate().alpha(1f).setDuration(DotoriTokens.HIGHLIGHT_FADE_MS.toLong()).start()
}
