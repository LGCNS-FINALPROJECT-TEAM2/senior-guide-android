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
        app.serviceChanged(reader, this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (app.activeSource == null) return
        // Adding our own border is not navigation. Unknown windows still invalidate.
        if (event != null && event.windowId >= 0 && app.isGuideOverlay(event.windowId)) return
        refresh.removeCallbacksAndMessages(null)
        // Never retain the event or inspect its text/source. Other packages only invalidate.
        val update = app.screenChanged(event?.packageName) ?: return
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
