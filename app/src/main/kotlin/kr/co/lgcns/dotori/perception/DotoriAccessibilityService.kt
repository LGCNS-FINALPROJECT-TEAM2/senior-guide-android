package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kr.co.lgcns.dotori.DotoriApplication
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader

/** No passive collection on accessibility events. */
internal class DotoriAccessibilityService : AccessibilityService() {
    private val app get() = application as DotoriApplication

    private val reader = SafeRailReader(this) { app.connected && app.activeSource != null }

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.serviceChanged(true, reader::readHome, reader::readTargets)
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
