package kr.co.lgcns.dotori

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import kr.co.lgcns.dotori.guide.wait.ConnectionLossFlow
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.interaction.overlay.SingleOverlay
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.roundToInt

/** The embedded guide has no progress bar, so place the notice below the status bar. */
internal class OfflineGuideBanner(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val minimumHeight = (48 * service.resources.displayMetrics.density).roundToInt()
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        title = "DotoriConnectionBanner"
        fitInsetsTypes = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
    }
    private val overlay = SingleOverlay<TextView>(
        add = { windows.addView(it, params) },
        remove = { windows.removeViewImmediate(it) },
    )

    /** Returns true only when a new window is shown. */
    fun show(guideAreas: List<Box>): Boolean {
        val metrics = windows.currentWindowMetrics
        val top = metrics.bounds.top + metrics.windowInsets.getInsets(params.fitInsetsTypes).top
        val currentHeight = overlay.current?.height?.coerceAtLeast(minimumHeight) ?: minimumHeight
        val gravity = if (guideAreas.any { it.top < top + currentHeight && it.bottom > top }) {
            Gravity.BOTTOM
        } else {
            Gravity.TOP
        }
        if (params.gravity != gravity) {
            params.gravity = gravity
            overlay.current?.let { windows.updateViewLayout(it, params) }
        }
        return overlay.show {
            TextView(service).apply {
                text = ConnectionLossFlow.BANNER
                textSize = DotoriTokens.BODY_SP
                minHeight = minimumHeight
                this.gravity = Gravity.CENTER
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
                setTextColor(Color.WHITE)
                setBackgroundColor(DotoriTokens.TORI_RING_ARGB.toInt())
            }
        }
    }

    fun hide() = overlay.hide()
}
