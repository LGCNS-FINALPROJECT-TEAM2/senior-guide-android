package kr.co.lgcns.dotori.ui.tori

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.os.SystemClock
import kr.co.lgcns.dotori.ui.design.DotoriTokens

/** 다른 앱 위(View)에서 쓰는 토리. 움직이는 동안에만 다음 장면을 부르고 멈추면 더 그리지 않는다. */
internal class ToriDrawable(private val density: Float, private val shadow: Boolean = true) : Drawable() {
    private val painter = ToriPainter()
    private val motion = ToriMotion()
    private var last = 0L
    private val next = Runnable { invalidateSelf() }

    var pose: ToriPose = ToriPose.Calm
        set(value) {
            if (field == value) return
            field = value
            aim()
        }

    var offline: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            aim()
        }

    private fun aim() {
        motion.aim(pose, offline)
        if (!ValueAnimator.areAnimatorsEnabled()) motion.snap()
        last = 0L
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        if (!motion.atRest) {
            val now = SystemClock.uptimeMillis()
            motion.step(if (last == 0L) 1f / 60f else (now - last) / 1000f)
            last = now
            scheduleSelf(next, now + FRAME_MS)
        }
        val b = bounds
        val width = minOf(b.width().toFloat(), b.height() / ToriPainter.RATIO)
        painter.draw(
            canvas, motion, b.exactCenterX(), b.bottom.toFloat(), width, width / density,
            DotoriTokens.TORI_DETAIL_MIN_WIDTH_DP, if (shadow) DotoriTokens.TORI_SHADOW_ARGB else 0,
        )
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        const val FRAME_MS = 16L
    }
}
