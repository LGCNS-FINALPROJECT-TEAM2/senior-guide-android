package kr.co.lgcns.dotori.interaction.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * 201 토리 버튼 창. 접근성 서비스가 다른 앱 위에 하나만 띄운다.
 *
 * - 창 크기는 버튼 크기(60dp)와 같고 FLAG_NOT_TOUCH_MODAL이라, 버튼 밖 터치는 대상 앱으로 그대로 간다.
 * - FLAG_NOT_FOCUSABLE이라 키보드 입력과 뒤로 가기를 가져가지 않는다.
 * - [show]를 두 번 불러도 창은 하나다([SingleOverlay]). [hide] 뒤에는 남는 창이 없다.
 *
 * - 창 추가가 실패해도(서비스 연결 직후 BadTokenException 등) 앱을 끄지 않는다. [hide] 전까지
 *   [RETRY_DELAY_MS] 간격으로 [MAX_RETRIES]번까지 다시 띄워 본다.
 *
 * - 강조와 겹치면 [avoid]로 잠시 비켜 준다(3.4.1.3, [ToriAvoidance]). 겹침이 풀리면 원래 자리로 돌아온다.
 *   숨길 때는 터치도 받지 않아(FLAG_NOT_TOUCHABLE) 그 자리의 대상 앱 버튼이 그대로 눌린다. 음성 · 진동은 내지 않는다.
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

    /** 사용자가 둔(손을 뗀) 자리. 비켜 준 뒤 돌아올 곳이다. */
    private var home: ToriSpot? = null
    private var areas: List<Box> = emptyList()
    private var dragging = false

    /** 지금 자리 상태(디버그 · 시험용). */
    var move: ToriMove = ToriMove.Home
        private set

    private val single = SingleOverlay<ToriButtonView>(
        add = { wm.addView(it, params) },
        remove = { wm.removeViewImmediate(it) },
    )

    val isShowing: Boolean get() = single.isShowing

    // Read the live view each time. Reattaching the overlay can change its window ID.
    fun currentWindowId(): Int? {
        val view = single.current?.takeIf { it.isAttachedToWindow } ?: return null
        val node = view.createAccessibilityNodeInfo() ?: return null
        return try {
            node.windowId.takeIf { it >= 0 }
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) node.recycle()
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val retry = Runnable { attempt() }
    private val retries = OverlayRetry(MAX_RETRIES)

    /** 버튼을 띄운다. 바로 실패하면 false를 돌려주고 뒤에서 다시 시도한다. */
    fun show(): Boolean {
        retries.start()
        return attempt()
    }

    fun hide(): Boolean {
        areas = emptyList()
        move = ToriMove.Home
        retries.stop()
        main.removeCallbacks(retry)
        return single.hide()
    }

    private fun attempt(): Boolean {
        if (!retries.wanted) return false
        val shown = single.show(::create)
        if (single.lastFailure != null && retries.next()) {
            main.postDelayed(retry, RETRY_DELAY_MS)
        }
        return shown
    }

    private fun create(): ToriButtonView {
        val bounds = wm.currentWindowMetrics.bounds
        val size = ToriButtonPlacement.sizePx(density)
        val spot = ToriButtonPlacement.start(bounds.width(), bounds.height(), density)
        params.width = size
        params.height = size
        params.x = spot.x
        params.y = spot.y
        home = spot
        move = ToriMove.Home
        return ToriButtonView(
            context = context,
            onTap = onTap,
            onGrab = {
                dragging = true
                origin = ToriSpot(params.x, params.y)
            },
            onMove = { dx, dy -> place(origin.x + dx, origin.y + dy, settle = false) },
            onDrop = {
                place(params.x, params.y, settle = true)
                home = ToriSpot(params.x, params.y)
                dragging = false
                arrange()
            },
        )
    }

    /**
     * 강조가 차지한 곳([areas], 화면 기준 px)을 받아 토리 버튼을 비켜 준다. 빈 목록이면 원래 자리로 돌아간다.
     * 끄는 중에는 손가락을 따르고, 손을 뗀 뒤 다시 따진다.
     */
    fun avoid(areas: List<Box>) {
        this.areas = areas
        if (!dragging) arrange()
    }

    private fun arrange() {
        val view = single.current ?: return
        val base = home ?: return
        val bounds = wm.currentWindowMetrics.bounds
        val next = ToriAvoidance.decide(base, bounds.width(), bounds.height(), density, areas)
        if (next == move) return
        move = next
        val spot = when (next) {
            ToriMove.Home -> base
            is ToriMove.Aside -> next.spot
            ToriMove.Hidden -> ToriSpot(params.x, params.y)
        }
        params.x = spot.x
        params.y = spot.y
        params.flags = if (next == ToriMove.Hidden) {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        }
        view.visibility = if (next == ToriMove.Hidden) View.INVISIBLE else View.VISIBLE
        try {
            wm.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // 창이 먼저 사라진 경우. 다음 표시 때 원래 자리로 띄운다.
        }
    }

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
        try {
            wm.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // 끄는 중에 창이 먼저 사라진 경우. 다음 표시 때 새 자리로 띄운다.
        }
    }

    companion object {
        const val MAX_RETRIES = 3
        const val RETRY_DELAY_MS = 500L
    }
}
