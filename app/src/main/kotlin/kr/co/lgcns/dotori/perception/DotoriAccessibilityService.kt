package kr.co.lgcns.dotori.perception

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.os.Build
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import kr.co.lgcns.dotori.DotoriApplication
import kr.co.lgcns.dotori.GuideSource
import kr.co.lgcns.dotori.MainActivity
import kr.co.lgcns.dotori.guide.menu.GuideMenuSession
import kr.co.lgcns.dotori.interaction.overlay.MenuOverlay
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import android.view.WindowManager
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.interaction.overlay.OverlayEvent
import kr.co.lgcns.dotori.interaction.overlay.TapGate
import kr.co.lgcns.dotori.interaction.overlay.ToriButtonOverlay
import kr.co.lgcns.dotori.interaction.overlay.ToriTapRouter
import kr.co.lgcns.dotori.perception.parser.RailScreen
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader
import kr.co.lgcns.dotori.perception.privacy.SafeRailReader
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import java.time.Instant

// SM-S948N reported another window change 1.37 s after the initial unlock burst.
// Only the fallback waits for quiet. Normal rail events still refresh after 80 ms.
private const val WINDOW_SETTLE_MS = 1_800L

/** No screen reads outside an explicit guide session. */
internal class DotoriAccessibilityService : AccessibilityService() {
    private val app get() = application as DotoriApplication

    private val reader = SafeRailReader(this, toriWindowId = { toriButton.currentWindowId() }) {
        app.canReadScreen
    }

    private val baeminReader = SafeBaeminReader(this, toriWindowId = { toriButton.currentWindowId() }) {
        app.canReadScreen && !app.protecting
    }

    fun readBaeminScreen(snapshotId: String) = baeminReader.readScreen(snapshotId)

    val baeminWindow: Int? get() = baeminReader.window

    /** 마지막 배민 읽기의 결과(시험 기록용). 화면 글자는 없다. */
    val baeminReadResult: String get() = "${baeminReader.miss ?: "OK"} 칸=${baeminReader.visited}"

    /** 마지막으로 읽을 때 배민 위에 있던 창(시험 기록용). */
    val baeminCovers: String get() = baeminReader.covers

    /** 배민 홈에서 배달지 이름을 확인하기 전이라 읽지 않았는지. */
    val baeminNeedsHome: Boolean get() = baeminReader.miss == SafeBaeminReader.Miss.PLACE_UNKNOWN

    fun forgetBaeminPlaces() = baeminReader.forgetPlaces()

    fun currentBaeminWindow(): Int? = baeminReader.currentWindow()

    fun baeminUnchanged(snapshotId: String, compareCovers: Boolean) = baeminReader.unchanged(snapshotId, compareCovers)

    fun resolveBaeminTarget(target: C1Target, snapshotId: String) =
        baeminReader.guidePosition(target, snapshotId)

    // 3.2.1.1 토리 버튼: 버튼은 눌린 사실(ToriTapped)만 보내고, 대기 중이면 공통 실행 기반으로 시작, 안내 중이면 306 열기.
    private val toriRouter by lazy {
        ToriTapRouter(
            isGuiding = { app.activeSource != null },
            // 3.2.1.2: 요청이 시작되면 202 말하기를 바로 연다(추가 터치 없음). 마이크가 꺼져 있으면 203.
            startRequest = { app.startGuide(GuideSource.TORI).also { started -> if (started) MainActivity.openFromTori(this) } },
            openMenu = {
                if (unlockedNow()) {
                    app.menu?.restoreDisplay()
                    app.requestMenu()
                }
            },
            gate = TapGate(ToriTapRouter.REPEAT_TAP_MS) { SystemClock.uptimeMillis() },
        )
    }
    private val toriButton by lazy { ToriButtonOverlay(this) { toriRouter.onEvent(OverlayEvent.ToriTapped) } }

    private val refresh = Handler(Looper.getMainLooper())
    fun avoid(areas: List<kr.co.lgcns.dotori.interaction.overlay.Box>) = toriButton.avoid(areas)
    private val overlays = GuideOverlayEvents()
    private val statusBar = StatusBarEvents()
    // Window changes during unlock cancel ordinary reads. Keep one independent fallback.
    private val unlock = UnlockRefresh()
    private var listening = false
    private fun scheduleUnlockCheck() {
        if (!unlock.awaiting(app.guideIdentity)) return
        refresh.removeCallbacks(afterUnlock)
        refresh.postDelayed(afterUnlock, WINDOW_SETTLE_MS)
    }

    private fun unlockedNow() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private val afterUnlock = Runnable {
        val unlocked = unlockedNow()
        if (unlocked) app.menu?.restoreDisplay()
        val window = unlock.takeWindow(app.guideIdentity, app.railScreen, unlocked, reader::currentWindow)
            ?: return@Runnable
        app.screenChanged(PrivacyGuard.RAIL, window)?.invoke()
    }
    private val shade = ShadeRefresh()
    private val afterShade = Runnable {
        val unlocked = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val guide = app.guideIdentity
        if (!unlocked || !shade.pending(guide) || app.railScreen != RailScreen.NONE) {
            shade.clear()
            return@Runnable
        }
        val active = activeWindow()
        // A volume panel may outlast the timer. Wait for its next event, without polling.
        if (active?.type == AccessibilityWindowInfo.TYPE_SYSTEM) return@Runnable
        val window = shade.takeWindow(guide, app.railScreen, unlocked) {
            active?.takeIf { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }?.id
        } ?: return@Runnable
        if (reader.currentWindow() != window) return@Runnable
        app.screenChanged(PrivacyGuard.RAIL, window)?.invoke()
        if (guide === app.guideIdentity && window == app.trackedRailWindow) {
            shade.afterRead(guide, window, app.railScreen)
        }
    }

    private fun activeWindow() = try {
        windows.singleOrNull { it.isActive }
    } catch (_: SecurityException) {
        null
    }

    private fun trackShade(event: AccessibilityEvent?) {
        refresh.removeCallbacks(afterShade)
        val guide = app.guideIdentity
        val stateChange = event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val home = app.trackedRailWindow.takeIf { app.railScreen == RailScreen.HOME }
        when {
            event == null || unlock.awaiting(guide) -> shade.clear()
            event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED && event.packageName == null -> {
                val changes = event.windowChanges
                shade.windowChanged(guide, home, event.windowId,
                    added = changes and AccessibilityEvent.WINDOWS_CHANGE_ADDED != 0,
                    boundsChanged = changes and AccessibilityEvent.WINDOWS_CHANGE_BOUNDS != 0,
                    removed = changes and AccessibilityEvent.WINDOWS_CHANGE_REMOVED != 0)
            }
            event.packageName?.toString() == "com.android.systemui" -> {
                val panel = stateChange && activeWindow()?.let {
                    it.id == event.windowId && it.type == AccessibilityWindowInfo.TYPE_SYSTEM &&
                        Rect().also(it::getBoundsInScreen).height() > resources.displayMetrics.heightPixels / 2
                } == true
                shade.systemUi(guide, home, panel)
            }
            stateChange && event.packageName?.toString() == PrivacyGuard.RAIL ->
                shade.railResumed(guide, event.windowId)
            stateChange && activeWindow()?.let {
                it.id == event.windowId && it.type == AccessibilityWindowInfo.TYPE_APPLICATION
            } == true -> shade.clear()
        }
        if (shade.pending(guide)) refresh.postDelayed(afterShade, WINDOW_SETTLE_MS)
    }

    private val displayEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    app.menu?.suspendDisplay()
                    refresh.removeCallbacksAndMessages(null)
                    overlays.clear()
                    statusBar.clear()
                    shade.clear()
                    app.suspendBooking()
                    unlock.screenOff(app.guideIdentity)
                    app.screenChanged(null, -1)
                }
                Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    if (unlockedNow()) app.menu?.restoreDisplay()
                    scheduleUnlockCheck()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        app.serviceLifecycle("onServiceConnected", this)
        app.serviceChanged(reader, this, RetryTimer { delay, action ->
            val task = Runnable { action() }
            refresh.postDelayed(task, delay)
            Cancelable { refresh.removeCallbacks(task) }
        }) {
            GuideMenuSession(
                MenuOverlay(this),
                HighlightOverlay(this, getSystemService(WindowManager::class.java), toriButton::avoid,
                    allowInteriorGap = true),
                { app.soundOn },
                app::handleMenu,
            )
        }
        if (app.receivesGuideTaps) {
            serviceInfo = serviceInfo.apply { eventTypes = eventTypes or AccessibilityEvent.TYPE_VIEW_CLICKED }
        }
        if (!listening) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(this, displayEvents, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            listening = true
        }
        toriButton.show()
    }

    fun railTrainWindowIsCurrent(window: Int, checkProtection: Boolean = false): Boolean =
        app.canReadScreen && !app.protecting && reader.localGuide && reader.currentWindow() == window &&
            (!checkProtection || reader.protectionKind() == null)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!app.canReadScreen) {
            app.baeminTestClicks?.clear()
            baeminReader.invalidate()
            shade.clear()
            refresh.removeCallbacks(afterShade)
            overlays.clear()
            statusBar.clear()
            return
        }
        // The food guide rereads before it keeps or drops a hint, so it only needs the kind of change.
        if (event != null && app.guidesBaemin) {
            // Resolve the click against the submitted screen before the guide advances or cancels it.
            recordBaeminTestEvent(event)
            val food = event.packageName?.toString() == SafeBaeminReader.BAEMIN
            when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> app.baeminWindowChanged()
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> if (food) app.baeminChanged()
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (food) app.baeminScrolled()
                AccessibilityEvent.TYPE_VIEW_CLICKED -> if (food) app.baeminClicked()
                else -> Unit
            }
            return
        }
        // Check before cancelling a queued rail read or dismissing the current guide.
        if (statusBar.ignore(this, event, app.trackedRailWindow)) return
        // An overlay redraw must not cancel a pending read of the underlying screen.
        if (event != null && isGuideOverlayEvent(event)) return
        if (event != null && (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
                event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                event.packageName?.toString() == SafeBaeminReader.BAEMIN && when (event.eventType) {
                    AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                    AccessibilityEvent.TYPE_VIEW_CLICKED,
                    AccessibilityEvent.TYPE_VIEW_SCROLLED -> true
                    else -> false
                })
        ) baeminReader.invalidate()
        if ((app.protecting || event?.packageName?.toString() == PrivacyGuard.RAIL ||
                event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) &&
            app.railProtectionEvent()) return
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.packageName?.toString()?.let { it != PrivacyGuard.RAIL } == true &&
            activeWindow()?.let { it.id == event.windowId && it.type == AccessibilityWindowInfo.TYPE_APPLICATION } == true) {
            app.menu?.stopDirection()
        }
        app.bookingEvent(event?.packageName, event?.windowId ?: -1)
        if (event?.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            if (reader.localGuide && event.packageName?.toString() == PrivacyGuard.RAIL &&
                event.windowId == app.trackedRailWindow && reader.currentWindow() == event.windowId) {
                event.source?.takeIf { it.windowId == event.windowId && !it.isEditable && !it.isPassword }
                    ?.let { app.tap(android.graphics.Rect().also(it::getBoundsInScreen)) }
            }
            return
        }
        trackShade(event)
        // Keep system window recovery independent of the tracker's scroll timer.
        scheduleUnlockCheck()
        if (event != null && app.routeScrollEvent(
                event.packageName, event.windowId,
                scrolled = event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED,
                content = event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            )) return
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && reader.localGuide &&
            app.localHomeContent(event.packageName, event.windowId, activeWindow()?.id)) return
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && reader.localGuide &&
            event.packageName?.toString()?.let { it != PrivacyGuard.RAIL } == true &&
            app.localHomeContent(event.packageName, event.windowId, activeAbove(event.windowId))) return
        // Never retain the event or inspect its text. Other packages only invalidate.
        val update = if (event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED && event.packageName == null) {
            val changes = event.windowChanges
            // Only a pure bounds update can preserve a local home hint during revalidation.
            if (changes == AccessibilityEvent.WINDOWS_CHANGE_BOUNDS && reader.localGuide &&
                app.localHomeBounds(event.windowId, reader.currentWindow())) return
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

    private fun recordBaeminTestEvent(event: AccessibilityEvent) {
        val clicks = app.baeminTestClicks ?: return
        if (app.protecting || !unlockedNow()) {
            clicks.clear()
            return
        }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // The guide overlay can add or remove a window while the same app remains active.
            val currentWindow = activeWindow()?.takeIf { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }?.id
            clicks.activeWindowChanged(currentWindow)
        }
        if (event.packageName?.toString() != SafeBaeminReader.BAEMIN) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> clicks.contentChanged(event.windowId)
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                if (!clicks.tracks(event.windowId)) return
                val source = event.source
                var node = source
                var parent: PixelBox? = null
                // Resolve only within the source window and never read title, text or input values.
                for (depth in 0..40) {
                    val child = node ?: break
                    if (child.windowId != event.windowId || child.packageName?.toString() != SafeBaeminReader.BAEMIN ||
                        child.isEditable || child.isPassword ||
                        Build.VERSION.SDK_INT >= 34 && child.isAccessibilityDataSensitive) return
                    if (child.isClickable) {
                        parent = child.clickBounds()
                        break
                    }
                    node = child.parent
                }
                val delay = if (event.eventTime > 0) (SystemClock.uptimeMillis() - event.eventTime).coerceAtLeast(0) else 0
                clicks.clicked(event.windowId, Instant.ofEpochMilli(System.currentTimeMillis() - delay),
                    source?.clickBounds(), parent)
            }
        }
    }

    private fun AccessibilityNodeInfo.clickBounds(): PixelBox = Rect().also(::getBoundsInScreen).let {
        PixelBox(it.left, it.top, it.right, it.bottom)
    }

    // A background notification can emit WINDOW_STATE_CHANGED without opening a window above the active app.
    private fun activeAbove(windowId: Int): Int? {
        if (windowId < 0) return null
        val snapshot = try { windows } catch (_: SecurityException) { return null }
        val active = snapshot.singleOrNull { it.isActive } ?: return null
        if (active.type != AccessibilityWindowInfo.TYPE_APPLICATION || !active.isFocused || active.id == windowId) return null
        val changed = snapshot.firstOrNull { it.id == windowId }
        return active.id.takeIf { changed == null || changed.layer < active.layer }
    }

    private fun isGuideOverlayEvent(event: AccessibilityEvent): Boolean {
        val rail = (app.bookingWindow ?: app.trackedRailWindow)?.takeIf { it >= 0 } ?: return false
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
    override fun onInterrupt() {
        baeminReader.invalidate()
        app.baeminTestClicks?.clear()
        app.menu?.silence()
    }

    private fun disconnect() {
        baeminReader.invalidate()
        baeminReader.forgetPlaces()
        if (listening) {
            unregisterReceiver(displayEvents)
            listening = false
        }
        unlock.screenOff(null)
        shade.clear()
        statusBar.clear()
        toriButton.hide()
        overlays.clear()
        refresh.removeCallbacksAndMessages(null)
        app.serviceChanged(null)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        app.serviceLifecycle("onUnbind", this)
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        app.serviceLifecycle("onDestroy", this)
        disconnect()
        super.onDestroy()
    }
}
