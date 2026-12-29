package kr.co.lgcns.dotori

import android.accessibilityservice.AccessibilityService
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.mutableStateOf
import com.google.gson.JsonObject
import kotlinx.coroutines.*
import java.lang.ref.WeakReference
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.interaction.overlay.HighlightGeometry
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.privacy.homeFrame
import kr.co.lgcns.dotori.perception.resolver.RailTargets

internal object RailLink {
    val connected = mutableStateOf(false)
    var service = WeakReference<RailService>(null)
}

internal suspend fun <T> awaitRailResponse(
    task: Deferred<T>, current: () -> Boolean, hideWait: () -> Unit,
): T = try {
    while (!task.isCompleted) {
        delay(250)
        if (!current()) {
            task.cancel()
            throw GuideFailure("화면이 변경되어 응답을 폐기했습니다.")
        }
    }
    task.await()
} finally {
    // Remove the button before coroutineScope waits for a slow cancelled request.
    hideWait()
}

internal suspend fun requestRailGuide(
    flow: GuideFlow, packet: JsonObject, audit: RailAudit?, diagnostics: ProbeDiagnostics,
    current: (Boolean) -> Boolean, onSession: (Reply) -> Unit,
    showWait: (Reply) -> Unit, hideWait: () -> Unit,
): Reply {
    // A direct next uses a lookup ID until the server assigns a real session.
    // Keep only the validated ID for closing, even if the window watcher wins
    // the race with await(). No stale guidance reaches the overlay or speech.
    var needsSession = packet.has("goal")
    fun rememberSession(reply: Reply) {
        if (needsSession) {
            onSession(Reply(session = reply.session))
            needsSession = false
        }
    }
    val result = coroutineScope {
        val task = async {
            flow.run("next", packet, audit, diagnostics) {
                rememberSession(it)
                if (!current(false)) throw GuideFailure("화면 변경 · 대기 중단")
                onSession(it)
                showWait(it)
            }.also(::rememberSession)
        }
        awaitRailResponse(task, { current(false) }, hideWait)
    }
    currentCoroutineContext().ensureActive()
    if (!current(true)) throw GuideFailure("대상이 변경되어 표시를 중단했습니다.")
    onSession(result)
    return result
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

    private val reader = SafeRailReader(this) { RailLink.service.get() === this }

    // Only this small button takes touch input. It never opens another Activity.
    private fun showWaitCancel(cancel: () -> Unit) {
        if (overlay != null) return
        val button = android.widget.Button(this).apply {
            text = getString(R.string.cancel_rail_wait)
            setOnClickListener {
                isEnabled = false
                cancel()
            }
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM or Gravity.END }
        wm.addView(button, params)
        overlay = button
    }

    // One explicit launch permits a single snapshot and its WAIT polls. No background session.
    internal suspend fun guide(
        flow: GuideFlow, sid: String?, diagnostics: ProbeDiagnostics, cancel: () -> Unit,
        onSession: (Reply) -> Unit, speak: (String) -> Unit, report: (String) -> Unit,
    ) {
        check(!monitoring)
        monitoring = true
        try {
            val info = packageManager.getPackageInfo(RAIL, 0)
            val frame = withTimeoutOrNull(30000) {
                var previous: RailFrame? = null
                var stable: RailFrame? = null
                var entered = false
                while (stable == null) {
                    delay(400)
                    if (reader.currentWindow() != null) entered = true
                    else if (entered) throw GuideFailure("접근 권한 또는 화면 변경 · 수집 중단")
                    val now = reader.readHome()
                    if (now != null && now == previous) stable = now
                    previous = now
                }
                stable
            } ?: throw GuideFailure("전송하지 않음 · 코레일톡 예매 홈과 접근성 권한을 확인하세요.")
            val stamp = generation
            // Resolve against the same tree checked immediately before drawing.
            var checked: RailTargets? = null
            val watch = RailWatch(frame) {
                checked = reader.readTargets()
                checked?.homeFrame()
            }
            contentChanged = false
            // A timer tick or WAIT alone must not traverse the tree again. Recheck the
            // foreground window every time, and verify the full frame before drawing.
            fun current(full: Boolean = false): Boolean {
                if (generation != stamp || reader.currentWindow() != frame.window) return false
                val changed = contentChanged
                contentChanged = false
                return watch.current(full, changed)
            }
            val payload = frame.payload(info.versionName.orEmpty(), info.longVersionCode)
            val audit = RailAudit(frame, info.versionName.orEmpty(), info.longVersionCode) { current() }
            diagnostics.rail = audit.evidence
            val packet = if (sid == null) flow.startRailGoal(payload) else flow.next(sid, payload)
            fun summary() = "실제 화면 · 부모 연결 ${frame.childBounds.size}건 · 요청 중 추가 수집 ${watch.reads}회"
            report("${summary()} · 요청 중")
            val result = requestRailGuide(flow, packet, audit, diagnostics, ::current, onSession,
                showWait = {
                    showWaitCancel(cancel)
                    report("${summary()} · WAIT · ${it.message}")
                }, hideWait = ::hide)
            val detail = summary()
            val target = frame.buttons.keys.singleOrNull { it.idx == result.highlight }
            if (target == null) {
                report("$detail · ${result.status}")
                speak(result.message)
                return
            }
            val position = checked?.probePosition(frame, target.idx) ?: Position.Hold.STALE
            if (position !is Position.Highlight) {
                val reason = when (position) {
                    Position.Direction.ABOVE -> "위에 있어요. 화면을 밀어 주세요."
                    Position.Direction.BELOW -> "아래에 있어요. 화면을 밀어 주세요."
                    else -> "위치를 확인할 수 없어 강조를 보류했습니다."
                }
                report("$detail · $reason")
                speak(reason)
                return
            }
            val box = position.bounds
            val hint = result.message.ifBlank { "${target.label} 버튼을 누르세요" }
            val view = RailMark(this, Rect(box.left, box.top, box.right, box.bottom),hint) {
                audit.evidence.onDrawn(target)
            }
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

private class RailMark(
    service: RailService, private val rect: Rect, private val message: String,
    private val firstDraw: () -> Unit,
) : View(service) {
    private var reported = false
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
        // 대상보다 사방 10dp 바깥에 6dp 선과 바깥 흰 줄 1dp. 색과 모서리는 이 시험 앱에서만 쓴다.
        val shape = HighlightGeometry.shape(
            Box(target.left, target.top, target.right, target.bottom), dp, width.toFloat(), height.toFloat())
        val corner = CORNER_DP * dp
        paint.style = Paint.Style.STROKE
        paint.color = OUTER_ARGB.toInt()
        paint.strokeWidth = shape.outerWidth
        canvas.drawRoundRect(shape.outer.toRectF(), corner + shape.strokeWidth, corner + shape.strokeWidth, paint)
        paint.color = STROKE_ARGB.toInt()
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
        if (!reported) {
            reported = true
            firstDraw()
        }
    }
}

private fun Box.toRectF() = RectF(left, top, right, bottom)

private const val CORNER_DP = 12f
private const val STROKE_ARGB = 0xFFE8590C
private const val OUTER_ARGB = 0xFFFFFFFF
