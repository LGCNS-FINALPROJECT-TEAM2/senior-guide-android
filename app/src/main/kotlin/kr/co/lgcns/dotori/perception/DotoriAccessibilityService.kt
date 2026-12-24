package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import kr.co.lgcns.dotori.DotoriApplication
import kr.co.lgcns.dotori.GuideSource
import kr.co.lgcns.dotori.MainActivity
import kr.co.lgcns.dotori.interaction.overlay.OverlayEvent
import kr.co.lgcns.dotori.interaction.overlay.TapGate
import kr.co.lgcns.dotori.interaction.overlay.ToriButtonOverlay
import kr.co.lgcns.dotori.interaction.overlay.ToriTapRouter
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader

/** No passive collection on accessibility events. */
internal class DotoriAccessibilityService : AccessibilityService() {
    private val app get() = application as DotoriApplication

    private val reader = SafeRailReader(this, toriWindowId = { toriButton.currentWindowId() }) {
        app.connected && app.activeSource != null
    }

    // 3.2.1.1 토리 버튼: 버튼은 눌린 사실(ToriTapped)만 보내고, 대기 중이면 공통 실행 기반으로 시작, 안내 중이면 306 열기.
    private val toriRouter by lazy {
        ToriTapRouter(
            isGuiding = { app.activeSource != null },
            // 3.2.1.2: 요청이 시작되면 202 말하기를 바로 연다(추가 터치 없음). 마이크가 꺼져 있으면 203.
            startRequest = { app.startGuide(GuideSource.TORI).also { started -> if (started) MainActivity.openFromTori(this) } },
            openMenu = { app.requestMenu() },
            gate = TapGate(ToriTapRouter.REPEAT_TAP_MS) { SystemClock.uptimeMillis() },
        )
    }
    private val toriButton by lazy { ToriButtonOverlay(this) { toriRouter.onEvent(OverlayEvent.ToriTapped) } }

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.serviceChanged(true, reader::readHome, reader::readTargets)
        toriButton.show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    // Only stop ongoing feedback here. This service emits no speech or vibration yet.
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        toriButton.hide()
        app.serviceChanged(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        toriButton.hide()
        app.serviceChanged(false)
        super.onDestroy()
    }
}
