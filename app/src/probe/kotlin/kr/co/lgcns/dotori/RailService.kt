package kr.co.lgcns.dotori

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.*
import android.os.PowerManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.*
import java.lang.ref.WeakReference
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.interaction.overlay.HighlightGeometry
import kr.co.lgcns.dotori.ui.design.DotoriTokens

internal object RailLink {
    val connected = mutableStateOf(false)
    var service = WeakReference<RailService>(null)
}

class RailService : AccessibilityService() {
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private var generation = 0L
    private var monitoring = false
    private var contentChanged = false
    private var overlay: View? = null

    override fun onServiceConnected() {
        RailLink.service = WeakReference(this)
        RailLink.connected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!monitoring || event.packageName != RAIL) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) contentChanged = true
        if (event.eventType in listOf(AccessibilityEvent.TYPE_VIEW_SCROLLED,
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_VIEW_CLICKED)) {
            generation++
            hide()
        }
    }

    override fun onInterrupt() {
        generation++
        hide()
    }

    override fun onDestroy() {
        onInterrupt()
        if (RailLink.service.get() === this) {
            RailLink.service.clear()
            RailLink.connected.value = false
        }
        super.onDestroy()
    }

    private fun hide() {
        overlay?.let { wm.removeViewImmediate(it) }
        overlay = null
    }

    private fun activeRailRoot(): AccessibilityNodeInfo? {
        if (RailLink.service.get() !== this ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !getSystemService(PowerManager::class.java).isInteractive) return null
        return rootInActiveWindow?.takeIf { it.packageName == RAIL }
    }

    private fun readHome(): RailFrame? {
        val root = activeRailRoot() ?: return null
        val found = mutableMapOf<RailControl, List<Int>>()
        var remaining = 600
        fun visit(node: AccessibilityNodeInfo, button: List<Int>?, depth: Int): Boolean {
            if (--remaining < 0 || depth > 40 || node.packageName != RAIL) return false
            if (node.isEditable || node.isPassword) return false
            val box = when {
                !node.isVisibleToUser || !node.isEnabled -> null
                node.isClickable -> Rect().run {
                    node.getBoundsInScreen(this)
                    listOf(left,top,right,bottom)
                }
                else -> button
            }
            if (node.isVisibleToUser) {
                for (value in listOfNotNull(node.text, node.contentDescription)) {
                    val label = value.toString()
                    if (protectedLabel(label)) return false
                    val control = RailControl.match(label) ?: continue
                    if (box == null) continue
                    if (found.put(control, box)?.let { it != box } == true) return false
                }
            }
            for (i in 0 until node.childCount) {
                if (!visit(node.getChild(i) ?: return false, box, depth + 1)) return false
            }
            return true
        }
        if (!visit(root, null, 0)) return null
        val screen = wm.currentWindowMetrics.bounds
        return RailFrame(root.windowId, found).takeIf { it.valid(screen.width(),screen.height()) }
    }

    // One explicit launch permits a single snapshot and its WAIT polls. No background session.
    internal suspend fun guide(flow: GuideFlow, sid: String?, onSession: (Reply) -> Unit, speak: (String) -> Unit, report: (String) -> Unit) {
        check(!monitoring)
        monitoring = true
        try {
            val info = packageManager.getPackageInfo(RAIL, 0)
            val frame = withTimeoutOrNull(30000) {
                var previous: RailFrame? = null
                var stable: RailFrame? = null
                while (stable == null) {
                    delay(400)
                    val now = readHome()
                    if (now != null && now == previous) stable = now
                    previous = now
                }
                stable
            } ?: throw GuideFailure("전송하지 않음 · 코레일톡 예매 홈과 접근성 권한을 확인하세요.")
            val stamp = generation
            val watch = RailWatch(frame, ::readHome)
            contentChanged = false
            // A timer tick or WAIT alone must not traverse the tree again. Recheck the
            // foreground window every time, and verify the full frame before drawing.
            fun current(full: Boolean = false): Boolean {
                if (generation != stamp || activeRailRoot()?.windowId != frame.window) return false
                val changed = contentChanged
                contentChanged = false
                return watch.current(full, changed)
            }
            val payload = frame.payload(info.versionName.orEmpty(), info.longVersionCode)
            val audit = RailAudit(frame, info.versionName.orEmpty(), info.longVersionCode) { current() }
            val packet = if (sid == null) flow.startRailGoal(payload) else flow.next(sid, payload)
            val counts = screenCounts(packet)
            fun summary() = "실제 화면 · ${counts.summary()} · 요청 중 추가 수집 ${watch.reads}회"
            report("${summary()} · 요청 중")
            val result = coroutineScope {
                val task = async {
                    flow.run("next", packet, audit) {
                        onSession(it)
                        report("${summary()} · WAIT · ${it.message}")
                    }.also(onSession)
                }
                while (!task.isCompleted) {
                    delay(250)
                    if (!current()) {
                        task.cancel()
                        throw GuideFailure("화면이 변경되어 응답을 폐기했습니다.")
                    }
                }
                task.await()
            }
            val detail = summary()
            if (!current(full = true)) throw GuideFailure("대상이 변경되어 표시를 중단했습니다.")
            val target = frame.buttons.keys.singleOrNull { it.idx == result.highlight }
            if (target == null) {
                report("$detail · ${result.status}")
                speak(result.message)
                return
            }
            val box = frame.buttons.getValue(target)
            val hint = result.message.ifBlank { "${target.label} 버튼을 누르세요" }
            val view = RailMark(this, Rect(box[0],box[1],box[2],box[3]),hint)
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            wm.addView(view, WindowManager.LayoutParams(
                -1,-1,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,flags,PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; title = "DotoriRailP1" })
            overlay = view
            speak(hint)
            val status = "$detail · GUIDE · ${target.label} 강조"
            report(status)
            repeat(120) {
                delay(250)
                if (!current(full = true)) {
                    report("$status · 화면 변경으로 제거")
                    return
                }
            }
            report("$status · 표시 시간 종료")
        } finally {
            monitoring = false
            hide()
        }
    }
}

private class RailMark(service: RailService, private val rect: Rect, private val message: String) : View(service) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 17 * dp
        isFakeBoldText = true
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS }

    override fun onDraw(canvas: Canvas) {
        val origin = IntArray(2)
        getLocationOnScreen(origin)
        val target = RectF(rect).apply { offset(-origin[0].toFloat(), -origin[1].toFloat()) }
        // 대상보다 사방 10dp 바깥에 6dp 선과 바깥 흰 줄 1dp. 색과 모서리는 임시값(DotoriTokens).
        val shape = HighlightGeometry.shape(
            Box(target.left, target.top, target.right, target.bottom), dp, width.toFloat(), height.toFloat())
        val corner = DotoriTokens.HIGHLIGHT_CORNER_DP * dp
        paint.style = Paint.Style.STROKE
        paint.color = DotoriTokens.HIGHLIGHT_OUTER_ARGB.toInt()
        paint.strokeWidth = shape.outerWidth
        canvas.drawRoundRect(shape.outer.toRectF(), corner + shape.strokeWidth, corner + shape.strokeWidth, paint)
        paint.color = DotoriTokens.HIGHLIGHT_ARGB.toInt()
        paint.strokeWidth = shape.strokeWidth
        canvas.drawRoundRect(shape.stroke.toRectF(), corner, corner, paint)
        // 말풍선은 테두리 바깥 기준으로 놓아 테두리와 겹치지 않게 한다.
        val box = shape.outer.toRectF()
        val pad = 12 * dp
        val w = minOf(width - 4 * pad, 290 * dp).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(message, 0, message.length, type, w)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3).build()
        val h = layout.height + 2 * pad
        val x = (box.centerX() - w/2 - pad).coerceIn(pad, maxOf(pad,width-w-3*pad))
        val y = if (box.bottom + h + 2*pad < height) box.bottom + pad else box.top-h-pad
        paint.style = Paint.Style.FILL
        paint.color = 0xFF123C40.toInt()
        canvas.drawRoundRect(x,y,x+w+2*pad,y+h,pad,pad,paint)
        canvas.translate(x+pad,y+pad)
        layout.draw(canvas)
    }
}

private fun Box.toRectF() = RectF(left, top, right, bottom)
