package kr.co.lgcns.dotori.perception.privacy

import android.accessibilityservice.AccessibilityService
import kr.co.lgcns.dotori.data.remote.BookingLabels
import kr.co.lgcns.dotori.data.remote.BookingObservation
import kr.co.lgcns.dotori.data.route.Connectome
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kr.co.lgcns.dotori.guide.menu.Protected
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import kr.co.lgcns.dotori.perception.resolver.LocalLabel
import kr.co.lgcns.dotori.perception.resolver.ButtonHit
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.RailChoiceCollector
import kr.co.lgcns.dotori.perception.resolver.RailChoices
import kr.co.lgcns.dotori.perception.scroll.RailItemKeys
import kr.co.lgcns.dotori.perception.scroll.VisibleRailList

internal fun coversRailWindow(
    layer: Int, activeLayer: Int, type: Int, windowId: Int, toriWindowId: Int?,
    bookingCardWindowId: Int? = null,
): Boolean {
    if (layer <= activeLayer) return false
    val ownOverlay = type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY &&
        windowId >= 0 && (windowId == toriWindowId || windowId == bookingCardWindowId)
    return !ownOverlay
}

internal data class RailProtectionCheck(val kind: Protected, val notice: PaymentNotice? = null)

/** Visible labels are used only for local guidance. No tree escapes this reader. Only called for an explicit guide operation. */
internal class SafeRailReader(
    private val service: AccessibilityService,
    private val toriWindowId: () -> Int? = { null },
    private val connected: () -> Boolean,
) {
    var localGuide = false

    private fun sensitive(node: AccessibilityNodeInfo) = PrivacyGuard.sensitive(
        node.isEditable, node.isPassword, markedSensitive(node)
    )

    private fun markedSensitive(node: AccessibilityNodeInfo) =
        Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive

    private fun activeRailRoot(): AccessibilityNodeInfo? {
        val locked = service.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val interactive = service.getSystemService(PowerManager::class.java).isInteractive
        if (!connected() || locked || !interactive) return null
        val node = service.rootInActiveWindow ?: return null
        val window = node.window ?: return null
        val blocked = window.type != AccessibilityWindowInfo.TYPE_APPLICATION || !window.isActive
        return node.takeIf { PrivacyGuard.allows(it.packageName, connected(), locked, interactive, blocked) }
    }

    private fun activeRoot(paymentNotice: Boolean = false): AccessibilityNodeInfo? = activeRailRoot()?.takeUnless {
        sensitive(it) || it.window?.title?.toString()?.let { title ->
            protectedLabel(title) && !(paymentNotice && title.trim() == PrivacyGuard.TICKET)
        } == true
    }

    /** Checks only local protection evidence. Never reads input values or descendants of an editable node. */
    fun protectionKind(): Protected? = protectionCheck()?.kind

    fun protectionCheck(map: Connectome? = null): RailProtectionCheck? = try {
        detectProtection(map)
    } catch (_: SecurityException) {
        null
    }

    private fun detectProtection(map: Connectome?): RailProtectionCheck? {
        val root = activeRailRoot() ?: return null
        fun kind(label: String): Protected {
            val compact = label.filterNot(Char::isWhitespace)
            return if (listOf("결제", "카드번호", "계좌번호", "송금").any { it in compact })
                Protected.PAYMENT else Protected.LOGIN
        }
        val evidence = ScreenEvidence()
        val form = kr.co.lgcns.dotori.data.route.ScreenEvidence()
        var visibleInput = false
        var inputWithValue = false
        var ticketSeen = false
        fun protectedKind(label: String): Protected? {
            if (map != null && label.trim() == PrivacyGuard.TICKET) {
                ticketSeen = true
                return null
            }
            return kind(label).takeIf { protectedLabel(label) }
        }
        root.window?.title?.toString()?.let(::protectedKind)?.let { return RailProtectionCheck(it) }
        var remaining = 600
        fun visit(node: AccessibilityNodeInfo, clickableAncestor: Boolean, depth: Int): Protected? {
            if (--remaining < 0 || depth > 40 || node.packageName?.toString() != PrivacyGuard.RAIL) return null
            if (node.isVisibleToUser && (node.isPassword || markedSensitive(node))) return Protected.LOGIN
            if (node.isEditable) {
                if (node.isVisibleToUser) {
                    visibleInput = true
                    if (!node.isShowingHintText) inputWithValue = true
                }
                return null
            }
            val button = clickableAncestor || node.isClickable
            if (node.isVisibleToUser) {
                for (value in listOfNotNull(node.text, node.contentDescription)) {
                    val label = value.toString()
                    protectedKind(label)?.let { return it }
                    if (evidence.blocked(label, button)) return Protected.PAYMENT
                    form.observe(label, button)
                }
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                visit(child, button, depth + 1)?.let { return it }
            }
            return null
        }
        visit(root, false, 0)?.let { return RailProtectionCheck(it) }
        if (ticketSeen) {
            val notice = if (!visibleInput && map != null) readPaymentNotice(map) else null
            return RailProtectionCheck(Protected.PAYMENT, notice)
        }
        return RailProtectionCheck(Protected.LOGIN).takeIf { inputWithValue && form.classify(hasInput = true).blocked }
    }

    fun currentWindow(): Int? = try { activeRoot()?.windowId } catch (_: SecurityException) { null }

    fun readHome(): RailFrame? = readTargets()?.homeFrame()

    fun readTargets(): RailTargets? = try { collect() } catch (_: SecurityException) { null }

    // Only the general app needs a screen marker. Never export search text or station names.
    fun readScreen(): RailTargets? = try { collect(detectStation = true) } catch (_: SecurityException) { null }

    private data class Owner(
        val id: Int, val box: PixelBox, val visible: Boolean, val list: ScrollArea?, val selected: Boolean,
    )

    private fun Rect.box() = PixelBox(left, top, right, bottom)
    private fun AccessibilityNodeInfo.box() = Rect().also(::getBoundsInScreen).box()

    private val itemKeys by lazy { RailItemKeys() }

    fun readBooking(bookingCardWindowId: Int? = null): BookingObservation? {
        val labels = BookingLabels()
        val screen = try { collect(booking = labels, bookingCardWindowId = bookingCardWindowId) } catch (_: SecurityException) { null } ?: return null
        return labels.finish(screen.window, screen.viewport, screen.covers)
    }

    fun readPaymentNotice(map: Connectome): PaymentNotice? {
        val notice = PaymentNotice.Collector()
        val targets = try { collect(notice = notice) } catch (_: SecurityException) { null } ?: return null
        return notice.finish(map, targets.window, targets.viewport, targets.covers)
    }

    private fun collect(
        detectStation: Boolean = false,
        booking: BookingLabels? = null,
        notice: PaymentNotice.Collector? = null,
        bookingCardWindowId: Int? = null,
    ): RailTargets? {
        val root = activeRoot(paymentNotice = notice != null) ?: return null
        val local = mutableListOf<LocalLabel>()
        val swapBounds = mutableSetOf<PixelBox>()
        val hits = mutableListOf<ButtonHit>()
        val guard = StationGuard(detectStation)
        val entries = if (detectStation) VisibleRailList(itemKeys) else null
        val lists = java.util.IdentityHashMap<ScrollArea, Int>()
        val choices = if (detectStation && localGuide) RailChoiceCollector() else null
        val trainLists = mutableSetOf<PixelBox>()
        val trainCards = mutableSetOf<PixelBox>()
        var stationSearchBounds: PixelBox? = null
        var remaining = 600
        fun visit(
            node: AccessibilityNodeInfo, button: Owner?, area: ScrollArea?, depth: Int,
            listDepth: Int, trainRow: PixelBox?,
        ): Boolean {
            if (--remaining < 0 || depth > 40 || node.packageName?.toString() != PrivacyGuard.RAIL) return false
            if (node.isEditable) {
                if (booking != null || notice != null) return false
                // The guarded station search contributes only local geometry. Never read its value or children.
                val stationSearch = if (node.childCount != 0) {
                    guard.skipWrappedSearch(
                        password = node.isPassword,
                        marked = Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive,
                        visible = node.isVisibleToUser, focused = node.isFocused,
                        childCount = node.childCount, editText = node.className?.toString() == "android.widget.EditText",
                        showingHint = node.isShowingHintText, hasHint = { node.hintText != null },
                        hasSelection = { node.textSelectionStart != -1 || node.textSelectionEnd != -1 },
                    )
                } else guard.skipSearch(
                    password = node.isPassword,
                    marked = Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive,
                    leaf = node.childCount == 0, visible = node.isVisibleToUser,
                    focused = node.isFocused, showingHint = node.isShowingHintText,
                ) { node.hintText }
                if (stationSearch && localGuide) stationSearchBounds = node.box().takeIf { it.valid }
                return stationSearch
            }
            if (sensitive(node)) return false
            val list = if (node.isScrollable) {
                val actions = node.actionList
                val bounds = node.box()
                ScrollArea(area?.bounds?.intersect(bounds) ?: bounds,
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP in actions,
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN in actions)
            } else area
            if (entries != null && list != null && node.isVisibleToUser) {
                node.collectionItemInfo?.let { index ->
                    val box = node.box()
                    if (list.bounds.contains(box))
                        entries.index(lists.getOrPut(list) { lists.size }, box, index.rowIndex, index.columnIndex)
                }
            }
            val currentListDepth = if (node.isScrollable) depth else listDepth
            if (choices != null && list != null && depth == currentListDepth + 2 && node.isVisibleToUser) {
                val box = node.box()
                val visible = box.intersect(list.bounds)
                if (visible.valid && visible != list.bounds &&
                    visible.right - visible.left >= (list.bounds.right - list.bounds.left) * 0.75) {
                    // A clipped or unavailable row still occupies screen space.
                    trainLists += list.bounds
                    trainCards += visible
                }
            }
            val row = if (choices != null && trainRow == null && list != null &&
                depth == currentListDepth + 2 && node.isEnabled && node.isVisibleToUser &&
                node.isClickable && node.className?.toString() == "android.widget.Button"
            ) choices.trainRow(node.box(), list.bounds) else trainRow
            val owner = when {
                !node.isEnabled -> null
                node.isClickable -> Owner(remaining, node.box(), node.isVisibleToUser, list, node.isSelected)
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
                    if (booking != null && node.isVisibleToUser) {
                        val enabled = owner?.takeIf { it.visible && (it.list == null || it.list.bounds.contains(it.box)) }
                        if (!booking.accept(label, enabled?.id, enabled?.box, node.isSelected)) return false
                    }
                    if (entries != null && node.isVisibleToUser) {
                        entries.label(label)
                        if (list != null && owner != null && owner.visible && list.bounds.contains(owner.box)) {
                            entries.entry(lists.getOrPut(list) { lists.size }, owner.box, label)
                        }
                    }
                    if (node.isVisibleToUser && label.length in 1..160 && choices != null) {
                        if (row != null) choices.trainLabel(row, label, node.box())
                        if (owner?.list != null && owner.visible && owner.list.bounds.contains(owner.box)) {
                            choices.seat(owner.box, label, owner.selected || node.isSelected)
                        }
                    }
                    if (detectStation && node.isVisibleToUser && label.length in 1..160) {
                        val visible = owner?.takeIf {
                            it.visible && (it.list == null || it.list.bounds.contains(it.box))
                        }
                        if (visible != null && ("바꾸기" in label || "교환" in label)) swapBounds += visible.box
                        if (localGuide) local += LocalLabel(label.trim(), visible?.box, visible?.id, visible?.list)
                    }
                    val control = RailControl.match(label) ?: continue
                    if (owner == null) continue
                    val visible = owner.visible && node.isVisibleToUser &&
                        (owner.list == null || owner.list.bounds.contains(owner.box))
                    hits += ButtonHit(control, owner.id, owner.box, visible,
                        owner.list, if (node.isClickable) null else node.box())
                }
            }
            for (i in 0 until node.childCount) {
                if (!visit(node.getChild(i) ?: return false, owner, list, depth + 1, currentListDepth, row)) return false
            }
            return true
        }
        if (!visit(root, null, null, 0, -1, null)) return null
        val station = guard.finish() ?: return null
        if (activeRoot(paymentNotice = notice != null)?.windowId != root.windowId) return null
        val windows = service.windows
        val active = windows.singleOrNull { it.id == root.windowId } ?: return null
        val viewport = Rect().also(active::getBoundsInScreen).box()
            .intersect(service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds.box())
        val ownButton = toriWindowId()
        val covers = windows.filter {
            coversRailWindow(it.layer, active.layer, it.type, it.id, ownButton, bookingCardWindowId)
        }
            .map { Rect().also(it::getBoundsInScreen).box() }
        return RailTargets(root.windowId, viewport, if (station) emptyList() else hits, covers, station = station,
            labels = local, swapBounds = swapBounds.toList(),
            visibleList = entries?.finish(root.windowId, viewport, covers, station),
            choices = if (station) RailChoices() else choices?.finish(viewport, covers) ?: RailChoices(),
            stationSearchBounds = stationSearchBounds?.takeIf { station && viewport.contains(it) },
            trainListBounds = trainLists.map { it.intersect(viewport) }.filter { it.valid },
            visibleTrainCards = trainCards.map { it.intersect(viewport) }.filter { it.valid })
    }
}

// Keep off-screen candidates local. Only the existing visible button format crosses the API boundary.
internal fun RailTargets.homeFrame(): RailFrame? {
    if (station || !viewport.valid || scrolling) return null
    val visible = hits.filter { it.visible }
    val children = mutableMapOf<RailControl, List<Int>>()
    val buttons = mutableMapOf<RailControl, List<Int>>()
    for ((control, group) in visible.groupBy { it.control }) {
        // Apply the same owner and occlusion checks before sending and drawing.
        // RailFrame.valid rejects a frame that lost a mandatory home control.
        when (val position = resolve(control, window)) {
            Position.Hold.COVERED, Position.Hold.CLIPPED, is Position.Direction -> continue
            is Position.Highlight -> buttons[control] = position.bounds.pixels()
            else -> return null
        }
        group.firstNotNullOfOrNull { it.child }?.let { children[control] = it.pixels() }
    }
    return RailFrame(window, buttons, children).takeIf { it.valid(viewport.right, viewport.bottom) }
}
