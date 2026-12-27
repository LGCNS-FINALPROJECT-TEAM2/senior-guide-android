package kr.co.lgcns.dotori.interaction.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import kr.co.lgcns.dotori.ui.design.DotoriTokens

/**
 * 다른 앱 위의 카드 뒤에 까는 딤. 카드보다 먼저 띄워야 카드 아래에 온다.
 *
 * 시스템의 딤(FLAG_DIM_BEHIND)은 쓰지 않는다. 그것이 깔리면 안드로이드가 아래 앱으로 가는 터치를 모두 버린다. 무언가에 가린 화면을 모르고
 * 누르는 일을 막는 규칙인데, 접근성 창은 거기서 빠진다. 그래서 터치를 받지 않는 접근성 창에 직접 그린다. 카드 밖을 누르면 대상 앱이 눌린다.
 *
 * 창의 이름과 자리는 강조와 같다([highlightWindow]). 카드가 떠 있는 동안에는 강조 창을 띄우지 않으므로 창은 셋을 넘지 않는다(딤 · 토리 버튼 · 카드).
 * 그동안의 강조는 이 딤이 대신 그린다([OverlayStage.behindCard]). 카드도 누를 곳도 밝다.
 */
internal class CardDim(private val context: Context) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val window = SingleOverlay<DimView>(add = { wm.addView(it, highlightWindow()) }, remove = { wm.removeViewImmediate(it) })
    private val refresh = { window.current?.scene = OverlayStage.behindCard }

    fun show() {
        window.show { DimView(context).apply { alpha = 0f } }
        val view = window.current ?: return
        OverlayStage.onBehindCard = refresh
        refresh()
        view.animate().cancel() // 사라지던 중이었으면 그만두고 되돌린다
        view.animate().alpha(1f).setDuration(DotoriTokens.DIM_MS.toLong()).start()
    }

    /** 바로 지우지 않고 옅어진 뒤에 지운다. 카드가 다른 카드로 바뀔 때 뒤가 한 번 번쩍이지 않는다. */
    fun hide() {
        if (OverlayStage.onBehindCard === refresh) OverlayStage.onBehindCard = null
        window.current?.animate()?.alpha(0f)?.setDuration(DotoriTokens.CARD_EXIT_MS.toLong())?.withEndAction { window.hide() }?.start()
    }
}

@SuppressLint("ViewConstructor")
private class DimView(context: Context) : View(context) {
    private val dp = resources.displayMetrics.density
    private val band = Paint()
    private var bandTop = 0f
    private var bandBottom = 0f
    private var sheet: DimSheet? = null

    /** 카드 뒤에서 밝힐 곳. 말풍선은 그리지 않는다. 지금은 카드가 말하고 있다. */
    var scene: HighlightScene? = null
        set(value) {
            if (field == value) return
            field = value
            sheet = null
            invalidate()
        }

    init {
        // 창이 떴다는 이벤트를 내지 않는다. 화면을 읽는 쪽이 대상 앱의 화면이 바뀐 것으로 본다.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        sheet = null
        val bars = context.getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
        bandBottom = (height - bars.bottom).toFloat()
        bandTop = bandBottom - DotoriTokens.DIM_LOW_HEIGHT_DP * dp
        val color = DotoriTokens.DIM_LOW_ARGB.toInt()
        band.shader = LinearGradient(
            0f, bandTop, 0f, bandBottom,
            intArrayOf(color and 0xFFFFFF, color, color), floatArrayOf(0f, DotoriTokens.DIM_LOW_STOP, 1f), Shader.TileMode.CLAMP,
        )
    }

    private fun arrange(): DimSheet {
        val origin = IntArray(2).also(::getLocationOnScreen)
        fun Box.local() = moved(-origin[0].toFloat(), -origin[1].toFloat())
        val (w, h) = width.toFloat() to height.toFloat()
        val scene = scene ?: return DimSheet(context, w, h)
        val side = scene.side(dp)
        val brights = scene.aims.map { HighlightLook.of(it.local(), side, scene.aims.size > 1, dp, w, h) }
        return DimSheet(context, w, h, brights, scene.look.map { it.local() })
    }

    override fun onDraw(canvas: Canvas) {
        (sheet ?: arrange().also { sheet = it }).draw(canvas)
        canvas.drawRect(0f, bandTop, width.toFloat(), bandBottom, band)
    }
}
