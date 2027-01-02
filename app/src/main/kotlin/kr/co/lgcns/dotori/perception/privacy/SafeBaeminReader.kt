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

    /** 화면을 읽지 못한 이유. 화면 글자는 담지 않는다. */
    enum class Miss {
        NOT_FRONT, TOO_MANY, TOO_DEEP, OTHER_WINDOW, SENSITIVE, PROTECTED_LABEL, ADDRESS_SCREEN, MISSING_CHILD,
        WINDOW_CHANGED, NO_CANDIDATE, NO_PERMISSION, PLACE_UNKNOWN, UNVERIFIED_LABEL,
    }

    /** 마지막 읽기가 실패한 이유. 성공했으면 null이다. */
    var miss: Miss? = null
        private set

    /** 마지막 읽기에서 살펴본 칸 수. 보이지 않는 칸도 센다. */
    var visited = 0
        private set

    /** 마지막 읽기에서 배민 위에 있던 창과, 마지막 강조 위치 판정(시험 기록용). 화면 글자는 없다. */
    var covers = ""
        private set

    private var sentScreen: Capture? = null
    private val places = BaeminPlaces()

    /** 안내가 시작되거나 끝날 때 배달지 이름을 지운다. */
    fun forgetPlaces() = places.forget()

    /** 마지막으로 읽은 화면의 창 번호. 화면이 바뀌었으면 null이다. */
    val window: Int? get() = sentScreen?.windowId

    fun readScreen(snapshotId: String): BaeminScreen? {
        sentScreen = capture(snapshotId)
        return sentScreen?.screen
    }

    /** 마지막으로 읽은 화면과 창, 칸 배치가 같은지 다시 읽어 본다. 저절로 바뀌는 글자는 보지 않는다. */
    fun unchanged(snapshotId: String, compareCovers: Boolean): Boolean {
        val previous = sentScreen?.takeIf { it.screen.snapshotId == snapshotId } ?: return false
        val current = capture(snapshotId) ?: return false
        return previous.windowId == current.windowId && previous.screen.matches(current.screen, compareCovers)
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

    /** 마지막으로 읽은 배민 창 번호. 강조 감시가 창이 바뀌었는지 볼 때 쓴다. */
    fun lastWindowId(): Int? = sentScreen?.windowId

    fun guidePosition(target: C1Target, snapshotId: String): Position {
        val previous = sentScreen ?: return Position.Hold.STALE
        if (previous.screen.snapshotId != snapshotId) return Position.Hold.STALE
        val current = capture(snapshotId) ?: return Position.Hold.STALE
        if (previous.windowId != current.windowId || !previous.screen.matchesForHighlight(current.screen, target.idx)) {
            invalidate()
            return Position.Hold.STALE
        }
        return current.screen.guidePosition(target, snapshotId)
    }

    private fun capture(snapshotId: String): Capture? = try {
        miss = null
        visited = 0
        collect(snapshotId)
    } catch (_: SecurityException) {
        miss = Miss.NO_PERMISSION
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
        fun fail(reason: Miss): Capture? {
            miss = reason
            return null
        }
        val root = activeRoot() ?: return fail(Miss.NOT_FRONT)
        val window = root.window ?: return fail(Miss.NOT_FRONT)
        val viewport = Rect().also(window::getBoundsInScreen).box()
        val nodes = mutableListOf<BaeminNode>()
        val raws = mutableListOf<RawBaeminLabel?>()
        var remaining = 600

        fun visit(node: AccessibilityNodeInfo, parent: Int?, depth: Int, inPlace: Boolean): Boolean {
            visited++
            val blocked = when {
                --remaining < 0 -> Miss.TOO_MANY
                depth > 40 -> Miss.TOO_DEEP
                node.windowId != root.windowId || node.packageName?.toString() != BAEMIN -> Miss.OTHER_WINDOW
                node.isPassword || Build.VERSION.SDK_INT >= 34 && node.isAccessibilityDataSensitive -> Miss.SENSITIVE
                else -> null
            }
            if (blocked != null) {
                miss = blocked
                return false
            }
            // 입력 노드의 값, 좌표, 자식은 읽지 않는다.
            if (node.isEditable) return true

            val visible = node.isVisibleToUser
            val labels = if (visible) listOfNotNull(node.text, node.contentDescription) else emptyList()
            if (labels.any { protectedLabel(it.toString()) }) miss = Miss.PROTECTED_LABEL
            else if (labels.any(::isBaeminAddressScreen)) miss = Miss.ADDRESS_SCREEN
            if (miss != null) return false
            val place = inPlace || labels.any(::isBaeminPlace)
            val index = nodes.size
            val bounds = Rect().also(node::getBoundsInScreen).box()
            val (scrollUp, scrollDown) = verticalScroll(node, bounds)
            // 화면 좌표는 부모 · 화면에 잘린 크기라, 잘리기 전 크기를 따로 읽는다(View는 그리기 영역 전체).
            @Suppress("DEPRECATION")
            val full = Rect().also(node::getBoundsInParent)
            raws += if (labels.isEmpty()) null
                else RawBaeminLabel(bounds, node.text?.toString(), node.contentDescription?.toString(), place)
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
                addToCartLabel = labels.any(::isBaeminOptionFooterAddLabel),
                scrollUp = scrollUp,
                scrollDown = scrollDown,
                fullWidth = full.width().takeIf { it > 0 },
                fullHeight = full.height().takeIf { it > 0 },
                // 같은 자리에 다른 메뉴가 떴는지만 가린다. 글자는 남기지 않고 메모리 안의 같음 비교에만 쓴다.
                labelKey = labels.joinToString("\u0000").hashCode(),
                scrollingCollection = node.isScrollable && node.collectionInfo != null,
                textView = node.className?.toString() == "android.widget.TextView",
                soldOutLabel = labels.any { BaeminPlaces.isSoldOut(it.toString()) },
                picked = when {
                    node.isCheckable -> node.isChecked
                    node.isClickable -> node.isSelected
                    else -> null
                },
            )
            for (i in 0 until node.childCount) {
                val child = node.getChild(i)
                if (child == null) {
                    miss = Miss.MISSING_CHILD
                    return false
                }
                if (!visit(child, index, depth + 1, place)) return false
            }
            return true
        }

        if (!visit(root, null, 0, false)) {
            if (miss == Miss.ADDRESS_SCREEN) places.recheck()
            return null
        }
        val windows = service.windows
        val active = windows.singleOrNull { it.id == root.windowId } ?: return fail(Miss.WINDOW_CHANGED)
        if (activeRoot()?.windowId != root.windowId ||
            Rect().also(active::getBoundsInScreen).box() != viewport
        ) return fail(Miss.WINDOW_CHANGED)
        val ownButton = toriWindowId()
        val density = service.resources.displayMetrics.density
        val above = windows.filter {
            coversRailWindow(it.layer, active.layer, it.type, it.id, ownButton)
        }.map { BaeminCover(it.type, it.root?.packageName?.toString(), Rect().also(it::getBoundsInScreen).box()) }
        this.covers = above.joinToString(" ") { it.note(viewport, density) }
        val covers = above.filterNot { it.isEdgeHandle(viewport, density) }.map { it.bounds }
        val parent = active.parent
        val parentBounds = parent?.let { Rect().also(it::getBoundsInScreen).box() }
        val attachedBottomWindow = parent != null && parent.layer < active.layer &&
            parent.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
            parent.root?.packageName?.toString() == BAEMIN && parentBounds != null &&
            parentBounds.contains(viewport) && viewport.top > parentBounds.top &&
            viewport.bottom == parentBounds.bottom
        val menu = BaeminMenuEvidence.read(nodes, raws)
        val screen = collectBaeminScreen(snapshotId, viewport, nodes, covers, attachedBottomWindow, menu.detailTitle)
            ?: return fail(Miss.NO_CANDIDATE)
        val masked = places.forRequest(screen, nodes, raws, menu)
            ?: return fail(if (places.knowsPlace) Miss.UNVERIFIED_LABEL else Miss.PLACE_UNKNOWN)
        return Capture(root.windowId, masked)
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

internal fun isBaeminOptionFooterAddLabel(label: CharSequence): Boolean = when (label.toString().trim()) {
    "담기", "장바구니 담기" -> true
    else -> false
}
