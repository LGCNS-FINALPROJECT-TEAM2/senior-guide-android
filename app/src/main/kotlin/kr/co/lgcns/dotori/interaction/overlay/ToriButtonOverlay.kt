package kr.co.lgcns.dotori.interaction.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager

/**
 * 201 토리 버튼 창. 접근성 서비스가 다른 앱 위에 하나만 띄운다.
 *
 * - 창 크기는 버튼 크기(60dp)와 같고 FLAG_NOT_TOUCH_MODAL이라, 버튼 밖 터치는 대상 앱으로 그대로 간다.
 * - FLAG_NOT_FOCUSABLE이라 키보드 입력과 뒤로 가기를 가져가지 않는다.
 * - [show]를 두 번 불러도 창은 하나다([SingleOverlay]). [hide] 뒤에는 남는 창이 없다.
 *
 * [context]는 TYPE_ACCESSIBILITY_OVERLAY를 띄울 수 있는 접근성 서비스여야 한다.
 */
internal class ToriButtonOverlay(
    private val context: Context,
    private val onTap: () -> Unit,
) {
    private val wm: WindowManager = context.getSystemService(WindowManager::class.java)
    private val density: Float get() = context.resources.displayMetrics.density

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "DotoriToriButton"
    }

    private var origin = ToriSpot(0, 0)

    private val single = SingleOverlay<ToriButtonView>(
        add = { wm.addView(it, params) },
        remove = { wm.removeViewImmediate(it) },
    )

    val isShowing: Boolean get() = single.isShowing

    fun show(): Boolean = single.show {
        val bounds = wm.currentWindowMetrics.bounds
        val size = ToriButtonPlacement.sizePx(density)
        val spot = ToriButtonPlacement.start(bounds.width(), bounds.height(), density)
        params.width = size
        params.height = size
        params.x = spot.x
        params.y = spot.y
        ToriButtonView(
            context = context,
            onTap = onTap,
            onGrab = { origin = ToriSpot(params.x, params.y) },
            onMove = { dx, dy -> place(origin.x + dx, origin.y + dy, settle = false) },
            onDrop = { place(params.x, params.y, settle = true) },
        )
    }

    fun hide(): Boolean = single.hide()

    private fun place(x: Int, y: Int, settle: Boolean) {
        val view = single.current ?: return
        val bounds = wm.currentWindowMetrics.bounds
        val spot = if (settle) {
            ToriButtonPlacement.settle(x, y, bounds.width(), bounds.height(), density)
        } else {
            ToriButtonPlacement.follow(x, y, bounds.width(), bounds.height(), density)
        }
        params.x = spot.x
        params.y = spot.y
        wm.updateViewLayout(view, params)
    }
}
