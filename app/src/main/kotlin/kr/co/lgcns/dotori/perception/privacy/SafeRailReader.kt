package kr.co.lgcns.dotori.perception.privacy

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/** No tree or free-form labels escape this reader. Only called for an explicit guide operation. */
internal class SafeRailReader(private val service: AccessibilityService, private val connected: () -> Boolean) {
    private fun sensitive(node: AccessibilityNodeInfo) = PrivacyGuard.sensitive(
        node.isEditable, node.isPassword, Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive
    )

    private fun activeRoot(): AccessibilityNodeInfo? {
        val locked = service.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val interactive = service.getSystemService(PowerManager::class.java).isInteractive
        if (!connected() || locked || !interactive) return null
        val node = service.rootInActiveWindow ?: return null
        if (node.packageName?.toString() != PrivacyGuard.RAIL) return null
        val window = node.window ?: return null
        val blocked = window.type != AccessibilityWindowInfo.TYPE_APPLICATION ||
            !window.isActive || sensitive(node) || window.title?.let { protectedLabel(it.toString()) } == true
        return node.takeIf { PrivacyGuard.allows(node.packageName, connected(), locked, interactive, blocked) }
    }

    fun currentWindow(): Int? = try { activeRoot()?.windowId } catch (_: SecurityException) { null }

    fun readHome(): RailFrame? = try { collect() } catch (_: SecurityException) { null }

    private fun collect(): RailFrame? {
        val root = activeRoot() ?: return null
        val children = mutableMapOf<RailControl, List<Int>>()
        val found = mutableMapOf<RailControl, List<Int>>()
        var remaining = 600
        fun visit(node: AccessibilityNodeInfo, button: List<Int>?, depth: Int): Boolean {
            if (--remaining < 0 || depth > 40 || node.packageName?.toString() != PrivacyGuard.RAIL) return false
            if (sensitive(node)) return false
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
                    if (!node.isClickable) {
                        val child = Rect().also(node::getBoundsInScreen)
                        val bounds = listOf(child.left, child.top, child.right, child.bottom)
                        if (children.put(control, bounds)?.let { it != bounds } == true) return false
                    }
                    if (found.put(control, box)?.let { it != box } == true) return false
                }
            }
            for (i in 0 until node.childCount) {
                if (!visit(node.getChild(i) ?: return false, box, depth + 1)) return false
            }
            return true
        }
        if (!visit(root, null, 0)) return null
        if (activeRoot()?.windowId != root.windowId) return null
        val screen = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        return RailFrame(root.windowId, found, children).takeIf { it.valid(screen.width(),screen.height()) }
    }
}
