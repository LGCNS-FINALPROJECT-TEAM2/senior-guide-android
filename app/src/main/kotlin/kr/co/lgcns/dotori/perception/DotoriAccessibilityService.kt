package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import kr.co.lgcns.dotori.DotoriApplication
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader

/** No screen reads outside an explicit guide session. */
internal class DotoriAccessibilityService : AccessibilityService() {
    private val app get() = application as DotoriApplication

    private val reader = SafeRailReader(this) { app.connected && app.activeSource != null }
    private val refresh = Handler(Looper.getMainLooper())
    private val overlays = GuideOverlayEvents()

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.serviceChanged(reader, RetryTimer { delay, action ->
            val task = Runnable { action() }
            refresh.postDelayed(task, delay)
            Cancelable { refresh.removeCallbacks(task) }
        })
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (app.activeSource == null) {
            overlays.clear()
            return
        }
        // An overlay redraw must not cancel a pending read of the underlying screen.
        if (event != null && isGuideOverlayEvent(event)) return
        if (event != null && app.routeScrollEvent(
                event.packageName, event.windowId,
                scrolled = event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED,
                content = event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            )) return
        // Never retain the event or inspect its text/source. Other packages only invalidate.
        val update = if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED && event.packageName == null) {
            val changes = event.windowChanges
            app.windowChanged(
                event.windowId,
                boundsChanged = changes and AccessibilityEvent.WINDOWS_CHANGE_BOUNDS != 0,
                removed = changes and AccessibilityEvent.WINDOWS_CHANGE_REMOVED != 0,
                activeWindow = reader::currentWindow,
            )
        } else {
            app.screenChanged(event?.packageName, event?.windowId ?: -1)
        }
        if (update != null) app.scheduleRefresh(update)
    }

    private fun isGuideOverlayEvent(event: AccessibilityEvent): Boolean {
        val rail = app.trackedRailWindow?.takeIf { it >= 0 } ?: return false
        val id = event.windowId
        if (id < 0 || id == rail) return false
        val owner = event.packageName
        if (owner != null && owner.toString() != packageName) return false
        val windowsChanged = event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        if (owner == null && !windowsChanged) return false
        val changes = if (windowsChanged) event.windowChanges else 0
        if (changes and AccessibilityEvent.WINDOWS_CHANGE_ACTIVE != 0) return false
        // Only window metadata is needed here. Never open an overlay tree or use event text.
        val snapshot = try { windows } catch (_: SecurityException) { return false }
        val active = snapshot.singleOrNull { it.isActive }
        if (active?.id != rail || active.type != AccessibilityWindowInfo.TYPE_APPLICATION) return false
        val window = snapshot.firstOrNull { it.id == id }
        val title = window?.takeIf { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }?.title
        return overlays.matches(
            id, rail, title, missing = window == null,
            removed = changes == AccessibilityEvent.WINDOWS_CHANGE_REMOVED,
        )
    }

    // #44: a feedback interruption does not revoke access or end the guide.
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        overlays.clear()
        refresh.removeCallbacksAndMessages(null)
        app.serviceChanged(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        overlays.clear()
        refresh.removeCallbacksAndMessages(null)
        app.serviceChanged(null)
        super.onDestroy()
    }
}
