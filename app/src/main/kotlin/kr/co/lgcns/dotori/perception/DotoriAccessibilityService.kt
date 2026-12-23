package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kr.co.lgcns.dotori.DotoriApplication

/** Connection only. Screen reading is gated by the privacy work in 3.3.1.2. */
internal class DotoriAccessibilityService : AccessibilityService() {
    private val app get() = application as DotoriApplication

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.serviceChanged(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    // Only stop ongoing feedback here. This service emits no speech or vibration yet.
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        app.serviceChanged(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        app.serviceChanged(false)
        super.onDestroy()
    }
}
