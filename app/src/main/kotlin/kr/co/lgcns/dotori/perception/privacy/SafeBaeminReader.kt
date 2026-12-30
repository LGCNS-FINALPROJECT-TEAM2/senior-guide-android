package kr.co.lgcns.dotori.perception.privacy

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.BaeminScreen
import kr.co.lgcns.dotori.perception.parser.collectBaeminScreen

/** 명시적으로 요청한 배민 화면에서 번호와 좌표 판정에 필요한 구조만 읽는다. */
internal class SafeBaeminReader(
    private val service: AccessibilityService,
    private val toriWindowId: () -> Int?,
    private val canRead: () -> Boolean,
) {
    private data class Capture(val windowId: Int, val screen: BaeminScreen)

    private var sentScreen: Capture? = null

    fun readScreen(snapshotId: String): BaeminScreen? {
        sentScreen = capture(snapshotId)
        return sentScreen?.screen
    }

    fun invalidate() {
        sentScreen = null
    }

    /** 마지막으로 읽은 배민 창 번호. 강조 감시가 창이 바뀌었는지 볼 때 쓴다. */
    fun lastWindowId(): Int? = sentScreen?.windowId

    fun guidePosition(target: C1Target, snapshotId: String): Position {
        val previous = sentScreen ?: return Position.Hold.STALE
        if (previous.screen.snapshotId != snapshotId) return Position.Hold.STALE
        val current = capture(snapshotId) ?: return Position.Hold.STALE
        if (previous.windowId != current.windowId || !previous.screen.matches(current.screen)) {
            invalidate()
            return Position.Hold.STALE
        }
        return current.screen.guidePosition(target, snapshotId)
    }

    private fun capture(snapshotId: String): Capture? = try {
        collect(snapshotId)
    } catch (_: SecurityException) {
        null
    }

    private fun activeRoot(): AccessibilityNodeInfo? {
        if (!canRead() || service.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !service.getSystemService(PowerManager::class.java).isInteractive
        ) return null
        val root = service.rootInActiveWindow ?: return null
        val window = root.window ?: return null
        return root.takeIf {
            root.packageName?.toString() == BAEMIN && window.id == root.windowId &&
                window.type == AccessibilityWindowInfo.TYPE_APPLICATION && window.isActive
        }
    }

    private fun collect(snapshotId: String): Capture? {
        val root = activeRoot() ?: return null
        val window = root.window ?: return null
        val viewport = Rect().also(window::getBoundsInScreen).box()
        val nodes = mutableListOf<BaeminNode>()
        var remaining = 600

        fun visit(node: AccessibilityNodeInfo, parent: Int?, depth: Int): Boolean {
            if (--remaining < 0 || depth > 40 || node.windowId != root.windowId ||
                node.packageName?.toString() != BAEMIN
            ) return false
            if (node.isPassword || Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)
                return false
            // 입력 노드의 값, 좌표, 자식은 읽지 않는다.
            if (node.isEditable) return true

            val visible = node.isVisibleToUser
            val labels = if (visible) listOfNotNull(node.text, node.contentDescription) else emptyList()
            if (labels.any { protectedLabel(it.toString()) }) return false
            val index = nodes.size
            val bounds = Rect().also(node::getBoundsInScreen).box()
            val (scrollUp, scrollDown) = verticalScroll(node, bounds)
            // 화면 좌표는 부모 · 화면에 잘린 크기라, 잘리기 전 크기를 따로 읽는다(View는 그리기 영역 전체).
            @Suppress("DEPRECATION")
            val full = Rect().also(node::getBoundsInParent)
            nodes += BaeminNode(
                parentIndex = parent,
                bounds = bounds,
                clickable = node.isClickable,
                hasLabel = labels.any { it.isNotBlank() },
                enabled = node.isEnabled,
                visible = visible,
                closeLabel = labels.any { it.toString().trim() == "닫기" },
                timeSaleLabel = labels.any { "타임세일" in it },
                optionSheetTitle = labels.any { it.toString().trim() in listOf(
                    "옵션 선택", "필수 옵션 선택", "옵션을 선택해 주세요", "옵션을 선택해주세요"
                ) },
                heading = node.isHeading,
                requiredOptionLabel = labels.any { it.toString().trim() in listOf("필수", "필수 선택") },
                minimumOrderLabel = labels.any { "최소주문금액" in it.filterNot(Char::isWhitespace) },
                addToCartLabel = labels.any { it.toString().trim() == "담기" },
                scrollUp = scrollUp,
                scrollDown = scrollDown,
                fullWidth = full.width().takeIf { it > 0 },
                fullHeight = full.height().takeIf { it > 0 },
                // 같은 자리에 다른 메뉴가 떴는지만 가린다. 글자는 남기지 않고 메모리 안의 같음 비교에만 쓴다.
                labelKey = labels.joinToString("\u0000").hashCode(),
            )
            for (i in 0 until node.childCount) {
                if (!visit(node.getChild(i) ?: return false, index, depth + 1)) return false
            }
            return true
        }

        if (!visit(root, null, 0)) return null
        val windows = service.windows
        val active = windows.singleOrNull { it.id == root.windowId } ?: return null
        if (activeRoot()?.windowId != root.windowId ||
            Rect().also(active::getBoundsInScreen).box() != viewport
        ) return null
        val ownButton = toriWindowId()
        val covers = windows.filter {
            coversRailWindow(it.layer, active.layer, it.type, it.id, ownButton)
        }.map { Rect().also(it::getBoundsInScreen).box() }
        val parent = active.parent
        val parentBounds = parent?.let { Rect().also(it::getBoundsInScreen).box() }
        val attachedBottomWindow = parent != null && parent.layer < active.layer &&
            parent.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
            parent.root?.packageName?.toString() == BAEMIN && parentBounds != null &&
            parentBounds.contains(viewport) && viewport.top > parentBounds.top &&
            viewport.bottom == parentBounds.bottom
        return collectBaeminScreen(snapshotId, viewport, nodes, covers, attachedBottomWindow)
            ?.let { Capture(root.windowId, it) }
    }

    private fun Rect.box() = PixelBox(left, top, right, bottom)

    /**
     * 세로 목록이 위 · 아래로 더 스크롤할 수 있는지. 방향 동작(위 · 아래)이 있으면 그것을 쓰고,
     * 앞 · 뒤 동작만 있으면 좌우 동작이 없고 세로로 긴 목록일 때만 세로로 본다(가로 칩 줄은 빼기).
     */
    private fun verticalScroll(node: AccessibilityNodeInfo, bounds: PixelBox): Pair<Boolean, Boolean> {
        if (!node.isScrollable) return false to false
        val actions = node.actionList
        val up = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP in actions
        val down = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN in actions
        if (up || down) return up to down
        val sideways = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT in actions ||
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT in actions
        val tall = bounds.bottom - bounds.top > bounds.right - bounds.left
        if (sideways || !tall) return false to false
        return (AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD in actions) to
            (AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD in actions)
    }

    companion object {
        const val BAEMIN = "com.sampleapp"
    }
}
