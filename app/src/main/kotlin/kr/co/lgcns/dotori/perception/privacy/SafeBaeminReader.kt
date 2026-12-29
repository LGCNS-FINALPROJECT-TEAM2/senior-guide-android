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

/** 명시적으로 요청한 배민 화면에서 번호, 좌표, 개인정보를 가린 글자만 읽는다. */
internal class SafeBaeminReader(
    private val service: AccessibilityService,
    private val toriWindowId: () -> Int?,
    private val canRead: () -> Boolean,
) {
    private data class Capture(val windowId: Int, val screen: BaeminScreen)

    private var sentScreen: Capture? = null

    /** 마지막으로 읽은 화면의 창 번호. 화면이 바뀌었으면 null이다. */
    val window: Int? get() = sentScreen?.windowId

    fun readScreen(snapshotId: String): BaeminScreen? {
        sentScreen = capture(snapshotId)
        return sentScreen?.screen
    }

    /** 마지막으로 읽은 화면과 창, 칸 배치가 같은지 다시 읽어 본다. 저절로 바뀌는 글자는 보지 않는다. */
    fun unchanged(snapshotId: String): Boolean {
        val previous = sentScreen?.takeIf { it.screen.snapshotId == snapshotId } ?: return false
        val current = capture(snapshotId) ?: return false
        return previous.windowId == current.windowId && previous.screen.matches(current.screen)
    }

    /** 지금 배민이 앞에 있으면 창 번호만 준다. 화면 내용은 읽지 않으므로 보호 대기 중에도 부른다. */
    fun currentWindow(): Int? = try {
        activeRoot(checkAccess = false)?.windowId
    } catch (_: SecurityException) {
        null
    }

    fun invalidate() {
        sentScreen = null
    }

    fun guidePosition(target: C1Target, snapshotId: String): Position {
        val previous = sentScreen ?: return Position.Hold.STALE
        if (previous.screen.snapshotId != snapshotId) return Position.Hold.STALE
        val current = capture(snapshotId) ?: return Position.Hold.STALE
        if (previous.windowId != current.windowId || !previous.screen.matches(current.screen) ||
            !previous.screen.sameLabel(target.idx, current.screen)) {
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

    private fun activeRoot(checkAccess: Boolean = true): AccessibilityNodeInfo? {
        if (checkAccess && !canRead() || service.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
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

        fun visit(node: AccessibilityNodeInfo, parent: Int?, depth: Int, inPlace: Boolean): Boolean {
            if (--remaining < 0 || depth > 40 || node.windowId != root.windowId ||
                node.packageName?.toString() != BAEMIN
            ) return false
            if (node.isPassword || Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive)
                return false
            // 입력 노드의 값, 좌표, 자식은 읽지 않는다.
            if (node.isEditable) return true

            val visible = node.isVisibleToUser
            val labels = if (visible) listOfNotNull(node.text, node.contentDescription) else emptyList()
            if (labels.any { protectedLabel(it.toString()) || isBaeminAddressScreen(it) }) return false
            val place = inPlace || labels.any(::isBaeminPlace)
            val index = nodes.size
            nodes += BaeminNode(
                parentIndex = parent,
                bounds = Rect().also(node::getBoundsInScreen).box(),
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
                label = if (visible) BaeminLabel(maskBaeminLabel(node.text, place), maskBaeminLabel(node.contentDescription, place))
                    .takeIf { it.text != null || it.desc != null } else null,
            )
            for (i in 0 until node.childCount) {
                if (!visit(node.getChild(i) ?: return false, index, depth + 1, place)) return false
            }
            return true
        }

        if (!visit(root, null, 0, false)) return null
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

    companion object {
        const val BAEMIN = "com.sampleapp"
    }
}
