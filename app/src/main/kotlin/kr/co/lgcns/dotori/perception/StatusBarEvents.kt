package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.PowerManager
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/** Only inspect window metadata. Never open System UI nodes or read clock text. */
internal class StatusBarEvents {
    private data class Tick(val bar: Int, val rail: Int, val time: Long)
    private var tick: Tick? = null

    fun clear() { tick = null }

    fun ignore(service: AccessibilityService, event: AccessibilityEvent?, rail: Int?): Boolean {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ||
            event.packageName?.toString() != "com.android.systemui" || rail == null ||
            rail < 0 || event.windowId < 0 || event.windowId == rail
        ) {
            clear()
            return false
        }
        val safe = try {
            isStatusBar(service, event.windowId, rail)
        } catch (_: SecurityException) {
            false
        }
        return matches(event.windowId, rail, event.eventTime, event.contentChangeTypes,
            event.className?.toString() == "android.widget.TextView", safe)
    }

    private fun isStatusBar(service: AccessibilityService, id: Int, rail: Int): Boolean {
        if (!service.getSystemService(PowerManager::class.java).isInteractive ||
            service.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        ) return false
        val windows = service.windows
        val active = windows.singleOrNull { it.isActive } ?: return false
        if (active.id != rail || active.type != AccessibilityWindowInfo.TYPE_APPLICATION) return false
        val bar = windows.singleOrNull { it.id == id } ?: return false
        if (bar.type != AccessibilityWindowInfo.TYPE_SYSTEM || bar.isActive || bar.isFocused) return false
        val metrics = service.getSystemService(WindowManager::class.java).currentWindowMetrics
        val top = metrics.windowInsets.getInsets(WindowInsets.Type.statusBars()).top
        val box = Rect().also(bar::getBoundsInScreen)
        return fitsBar(box.left, box.top, box.right, box.bottom, metrics.bounds.width(), top)
    }

    internal fun fitsBar(left: Int, top: Int, right: Int, bottom: Int, width: Int, inset: Int) =
        width > 0 && inset > 0 && left == 0 && top == 0 && right == width && bottom == inset

    internal fun matches(bar: Int, rail: Int, time: Long, changes: Int, textView: Boolean, safe: Boolean): Boolean {
        val prior = tick
        clear()
        if (!safe) return false
        if (textView && changes == AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT) {
            tick = Tick(bar, rail, time)
            return true
        }
        // The collapsed bar also refreshes icon descriptions independently of the clock.
        val description = AccessibilityEvent.CONTENT_CHANGE_TYPE_CONTENT_DESCRIPTION
        if (changes == description) return true
        // Allow a structural change only as the observed second half of a tick.
        if (changes != (description or AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE)) return false
        return prior != null && prior.bar == bar && prior.rail == rail && time - prior.time in 0L..250L
    }
}
