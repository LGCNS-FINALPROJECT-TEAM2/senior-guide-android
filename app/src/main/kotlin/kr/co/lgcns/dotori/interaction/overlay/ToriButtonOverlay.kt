package kr.co.lgcns.dotori.interaction.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptic
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptics
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kotlin.math.roundToInt

/**
 * 201 토리 버튼 창. 접근성 서비스가 다른 앱 위에 하나만 띄운다.
 *
 * - 창 크기는 토리의 그림(60 x 70)에 그림자 자리 4를 더한 것이고 FLAG_NOT_TOUCH_MODAL이라, 버튼 밖 터치는 대상 앱으로 그대로 간다.
 * - FLAG_NOT_FOCUSABLE이라 키보드 입력과 뒤로 가기를 가져가지 않는다.
 * - [show]를 두 번 불러도 창은 하나다([SingleOverlay]). [hide] 뒤에는 남는 창이 없다.
 *
 * - 창 추가가 실패해도(서비스 연결 직후 BadTokenException 등) 앱을 끄지 않는다. [hide] 전까지
 *   [RETRY_DELAY_MS] 간격으로 [MAX_RETRIES]번까지 다시 띄워 본다.
 *
 * - 강조와 겹치면 [avoid]로 잠시 비켜 준다(3.4.1.3, [ToriAvoidance]). 겹침이 풀리면 원래 자리로 돌아온다.
 *   숨길 때는 터치도 받지 않아(FLAG_NOT_TOUCHABLE) 그 자리의 대상 앱 버튼이 그대로 눌린다. 음성 · 진동은 내지 않는다.
 * - 카드가 떠 있는 동안에는 보이지 않는다([hideForCard]). 토리 옆의 말과 상태는 [say] · [status]로 띄운다.
 *
 * [context]는 TYPE_ACCESSIBILITY_OVERLAY를 띄울 수 있는 접근성 서비스여야 한다.
 */
internal class ToriButtonOverlay(
    private val context: Context,
    private val onTap: () -> Unit,
) : ToriOnStage {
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
        fitInsetsTypes = 0
        title = "DotoriToriButton"
    }

    private var origin = ToriSpot(0, 0)

    /** 지금 자리. 창의 왼쪽 위가 아니라 그림의 왼쪽 위다. 창은 그림자 자리만큼 더 넓다. */
    private var spot = ToriSpot(0, 0)
        set(value) {
            field = value
            val space = (DotoriTokens.TORI_SHADOW_SPACE_DP * density).roundToInt()
            params.x = value.x - space
            params.y = value.y - space
        }

    /** 사용자가 둔(손을 뗀) 자리. 비켜 준 뒤 돌아올 곳이다. */
    private var home: ToriSpot? = null
    private var areas: List<Box> = emptyList()
    override var dragging = false
        private set

    /** 지금 자리 상태(디버그 · 시험용). */
    var move: ToriMove = ToriMove.Home
        private set

    private val single = SingleOverlay<ToriButtonView>(
        add = { wm.addView(it, params) },
        remove = { wm.removeViewImmediate(it) },
    )

    val isShowing: Boolean get() = single.isShowing

    private val beside by lazy { ToriSayOverlay(context, wm) }
    private var line: Line? = null
    private var hiddenForCard = false

    /** 토리 옆에 띄운 글. [status]면 「생각 중」처럼 지금 하는 일이다. */
    private class Line(val text: String, val status: Boolean, val waiting: Boolean = false)

    override val box: Box? get() = ToriPicture.box(spot, density).takeIf { single.isShowing && move != ToriMove.Hidden && !hiddenForCard }

    override var pose: ToriPose = ToriPose.Calm
        set(value) {
            field = value
            single.current?.pose = value
        }

    override fun boxWith(areas: List<Box>): Box? {
        val base = home?.takeIf { single.isShowing } ?: return null
        return when (val next = decide(base, areas)) {
            ToriMove.Home -> ToriPicture.box(base, density)
            is ToriMove.Aside -> ToriPicture.box(next.spot, density)
            ToriMove.Hidden -> null
        }
    }

    override fun hideForCard(open: Boolean) {
        hiddenForCard = open
        single.current?.hiddenForCard = open
        if (open) say(null)
        OverlayStage.toriMoved()
    }

    override fun say(text: String?, pose: ToriPose): Boolean {
        main.removeCallbacks(later)
        main.removeCallbacks(tooLong)
        next = null
        val shown = write(text?.let { Line(it, status = false) })
        // 못 띄웠으면 잊는다. 부르는 쪽이 다른 곳에 보인다.
        if (!shown) line = null
        this.pose = if (shown) pose else ToriPose.Calm
        return shown
    }

    /**
     * 지금 하는 일을 토리 옆에 띄운다(「생각 중」 「화면이 열리고 있어요」). null이면 지운다. 끄는 동안에는 숨고, 손을 떼면 다시 보인다.
     *
     * [afterMs]를 주면 그만큼 지난 뒤에 띄운다. 그 전에 다음 안내나 카드가 뜨거나 null로 부르면 띄우지 않는다.
     * 지우는 것을 놓쳐도 [DotoriTokens.STATUS_LONGEST_MS]가 지나면 사라진다.
     */
    fun status(text: String?, afterMs: Long = 0L) {
        main.removeCallbacks(later)
        main.removeCallbacks(tooLong)
        next = text
        if (text != null && afterMs > 0) {
            main.postDelayed(later, afterMs)
        } else {
            showStatus()
        }
    }

    private var next: String? = null
    private val later = Runnable { showStatus() }
    private val tooLong = Runnable { status(null) }

    private fun showStatus() {
        if (next == null && line?.status != true) return // 토리 옆의 다른 말은 건드리지 않는다
        pose = if (next == null) ToriPose.Calm else ToriPose.Think
        if (write(next?.let { Line(it, status = true, waiting = true) })) main.postDelayed(tooLong, DotoriTokens.STATUS_LONGEST_MS)
    }

    /** 다른 앱 위에서 주는 진동. 접근성 서비스에는 View가 없어 토리 버튼의 View로 울린다. */
    fun play(haptic: DotoriHaptic) {
        single.current?.let { DotoriHaptics(it).play(haptic) }
    }

    /** 도토리 앱이 앞에 있으면 true. 그동안 토리 버튼을 숨긴다(201 「도토리 앱 밖의 모든 화면」). 창은 그대로 둔다. */
    var inApp = false
        set(value) {
            if (field == value) return
            field = value
            arrange()
        }

    private fun write(next: Line?): Boolean {
        line = next
        val seat = box
        if (next == null || seat == null || dragging) {
            beside.hide()
            return false
        }
        return beside.show(next.text, next.status, next.waiting, seat)
    }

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
        OverlayStage.leave(this)
        say(null)
        areas = emptyList()
        move = ToriMove.Home
        retries.stop()
        main.removeCallbacks(retry)
        return single.hide()
    }

    private fun attempt(): Boolean {
        if (!retries.wanted) return false
        val shown = single.show(::create)
        if (shown) {
            OverlayStage.enter(this)
            arrange()
        }
        if (single.lastFailure != null && retries.next()) {
            main.postDelayed(retry, RETRY_DELAY_MS)
        }
        return shown
    }

    private fun create(): ToriButtonView {
        val bounds = wm.currentWindowMetrics.bounds
        val space = (DotoriTokens.TORI_SHADOW_SPACE_DP * density).roundToInt()
        params.width = ToriButtonPlacement.sizePx(density) + 2 * space
        params.height = ToriPicture.heightPx(density) + 2 * space
        spot = ToriButtonPlacement.start(bounds.width(), bounds.height(), density)
        home = spot
        move = ToriMove.Home
        return ToriButtonView(
            context = context,
            onTap = onTap,
            onGrab = {
                dragging = true
                origin = spot
                beside.hide()
            },
            onMove = { dx, dy -> place(origin.x + dx, origin.y + dy, settle = false) },
            onDrop = {
                place(spot.x, spot.y, settle = true)
                home = spot
                dragging = false
                arrange()
                write(line)
                OverlayStage.toriMoved()
            },
        ).also { it.pose = pose }
    }

    /**
     * 강조가 차지한 곳([areas], 화면 기준 px)을 받아 토리 버튼을 비켜 준다. 빈 목록이면 원래 자리로 돌아간다.
     * 끄는 중에는 손가락을 따르고, 손을 뗀 뒤 다시 따진다.
     */
    fun avoid(areas: List<Box>) {
        this.areas = areas
        if (!dragging) arrange()
    }

    private fun decide(base: ToriSpot, areas: List<Box>): ToriMove {
        val bounds = wm.currentWindowMetrics.bounds
        return ToriPicture.decide(base, bounds.width(), bounds.height(), density, areas)
    }

    private fun arrange() {
        val view = single.current ?: return
        val base = home ?: return
        val next = if (inApp) ToriMove.Hidden else decide(base, areas)
        if (next == move) return
        move = next
        when (next) {
            ToriMove.Home -> spot = base
            is ToriMove.Aside -> spot = next.spot
            ToriMove.Hidden -> Unit
        }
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
        line?.let(::write)
        OverlayStage.toriMoved()
    }

    private fun place(x: Int, y: Int, settle: Boolean) {
        val view = single.current ?: return
        val bounds = wm.currentWindowMetrics.bounds
        val bottom = bounds.height() - ToriPicture.extraPx(density)
        spot = if (settle) {
            ToriButtonPlacement.settle(x, y, bounds.width(), bottom, density)
        } else {
            ToriButtonPlacement.follow(x, y, bounds.width(), bottom, density)
        }
        try {
            wm.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // 끄는 중에 창이 먼저 사라진 경우. 다음 표시 때 새 자리로 띄운다.
        }
        OverlayStage.toriMoved()
    }

    companion object {
        const val MAX_RETRIES = 3
        const val RETRY_DELAY_MS = 500L
    }
}
