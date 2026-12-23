package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import kr.co.lgcns.dotori.DotoriApplication
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader

/** No screen reads outside an explicit guide session. */
internal class DotoriAccessibilityService : AccessibilityService() {
    private val app get() = application as DotoriApplication

    private val reader = SafeRailReader(this) { app.connected && app.activeSource != null }
    private val refresh = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.serviceChanged(reader)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (app.activeSource == null) return
        refresh.removeCallbacksAndMessages(null)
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
        if (update == null) return
        refresh.postDelayed({ update() }, 80L)
    }

    override fun onInterrupt() {
        refresh.removeCallbacksAndMessages(null)
        app.closeGuide()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        refresh.removeCallbacksAndMessages(null)
        app.serviceChanged(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        refresh.removeCallbacksAndMessages(null)
        app.serviceChanged(null)
        super.onDestroy()
    }
}
