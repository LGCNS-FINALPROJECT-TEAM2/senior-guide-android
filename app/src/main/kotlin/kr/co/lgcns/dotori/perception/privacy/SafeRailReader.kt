package kr.co.lgcns.dotori.perception.privacy

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import kr.co.lgcns.dotori.perception.resolver.ButtonHit
import kr.co.lgcns.dotori.perception.resolver.RailTargets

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

    fun readHome(): RailFrame? = readTargets()?.homeFrame()

    fun readTargets(): RailTargets? = try { collect() } catch (_: SecurityException) { null }

    // Only the general app needs a screen marker. Never export search text or station names.
    fun readScreen(): RailTargets? = try { collect(detectStation = true) } catch (_: SecurityException) { null }

    private data class Owner(val id: Int, val box: PixelBox, val visible: Boolean, val list: ScrollArea?)

    private fun Rect.box() = PixelBox(left, top, right, bottom)
    private fun AccessibilityNodeInfo.box() = Rect().also(::getBoundsInScreen).box()

    fun readPaymentNotice(map: kr.co.lgcns.dotori.data.route.Connectome): PaymentNotice? {
        val notice = PaymentNotice.Collector()
        val targets = try { collect(notice = notice) } catch (_: SecurityException) { null } ?: return null
        return notice.finish(map, targets.window, targets.viewport, targets.covers)
    }

    private fun collect(detectStation: Boolean = false, notice: PaymentNotice.Collector? = null): RailTargets? {
        val root = activeRoot() ?: return null
        val hits = mutableListOf<ButtonHit>()
        val guard = StationGuard(detectStation)
        var remaining = 600
        fun visit(node: AccessibilityNodeInfo, button: Owner?, area: ScrollArea?, depth: Int): Boolean {
            if (--remaining < 0 || depth > 40 || node.packageName?.toString() != PrivacyGuard.RAIL) return false
            if (node.isEditable) {
                // Do not read text, contentDescription, bounds or descendants of any input.
                if (node.childCount != 0) {
                    return guard.skipWrappedSearch(
                        password = node.isPassword,
                        marked = Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive,
                        visible = node.isVisibleToUser, focused = node.isFocused,
                        childCount = node.childCount, editText = node.className?.toString() == "android.widget.EditText",
                        showingHint = node.isShowingHintText, hasHint = { node.hintText != null },
                        hasSelection = { node.textSelectionStart != -1 || node.textSelectionEnd != -1 },
                    )
                }
                return guard.skipSearch(
                    password = node.isPassword,
                    marked = Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive,
                    leaf = node.childCount == 0, visible = node.isVisibleToUser,
                    focused = node.isFocused, showingHint = node.isShowingHintText,
                ) { node.hintText }
            }
            if (sensitive(node)) return false
            val list = if (node.isScrollable) {
                val actions = node.actionList
                val bounds = node.box()
                ScrollArea(area?.bounds?.intersect(bounds) ?: bounds,
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP in actions,
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN in actions)
            } else area
            val owner = when {
                !node.isEnabled -> null
                node.isClickable -> Owner(remaining, node.box(), node.isVisibleToUser, list)
                else -> button
            }
            if (node.isVisibleToUser || owner?.list != null) {
                val labels = PrivacyGuard.readLabels(sensitive(node)) {
                    listOfNotNull(node.text, node.contentDescription)
                } ?: return false
                for (value in labels) {
                    val label = value.toString()
                    if (notice != null) {
                        val enabled = owner?.takeIf { it.visible && (it.list == null || it.list.bounds.contains(it.box)) }
                        if (!notice.accept(label, enabled?.id, enabled?.box, node.isVisibleToUser)) return false
                        continue
                    }
                    if (!guard.acceptLabel(label, owner == null, node.isVisibleToUser)) return false
                    val control = RailControl.match(label) ?: continue
                    if (owner == null) continue
                    val visible = owner.visible && node.isVisibleToUser &&
                        (owner.list == null || owner.list.bounds.contains(owner.box))
                    hits += ButtonHit(control, owner.id, owner.box, visible,
                        owner.list, if (node.isClickable) null else node.box())
                }
            }
            for (i in 0 until node.childCount) {
                if (!visit(node.getChild(i) ?: return false, owner, list, depth + 1)) return false
            }
            return true
        }
        if (!visit(root, null, null, 0)) return null
        val station = guard.finish() ?: return null
        if (activeRoot()?.windowId != root.windowId) return null
        val windows = service.windows
        val active = windows.singleOrNull { it.id == root.windowId } ?: return null
        val viewport = Rect().also(active::getBoundsInScreen).box()
            .intersect(service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.box())
        val covers = windows.filter { it.layer > active.layer }
            .map { Rect().also(it::getBoundsInScreen).box() }
        return RailTargets(root.windowId, viewport, if (station) emptyList() else hits, covers, station = station)
    }
}

// Keep off-screen candidates local. Only the existing visible button format crosses the API boundary.
internal fun RailTargets.homeFrame(): RailFrame? {
    if (station || !viewport.valid || scrolling) return null
    val visible = hits.filter { it.visible }
    val children = mutableMapOf<RailControl, List<Int>>()
    val buttons = mutableMapOf<RailControl, List<Int>>()
    for ((control, group) in visible.groupBy { it.control }) {
        val first = group.first()
        if (!viewport.contains(first.bounds) || group.any { it.owner != first.owner || it.bounds != first.bounds })
            return null
        val labels = group.mapNotNull { it.child }.distinct()
        if (labels.size > 1) return null
        labels.singleOrNull()?.let { children[control] = it.pixels() }
        buttons[control] = first.bounds.pixels()
    }
    return RailFrame(window, buttons, children).takeIf { it.valid(viewport.right, viewport.bottom) }
}
