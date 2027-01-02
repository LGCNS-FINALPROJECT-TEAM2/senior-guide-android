package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.ScrollArea
import kr.co.lgcns.dotori.perception.privacy.BaeminLabel
import kr.co.lgcns.dotori.perception.privacy.BaeminOrderNotice
import kr.co.lgcns.dotori.perception.resolver.BaeminCandidate
import kr.co.lgcns.dotori.perception.resolver.BaeminTargets

/** 부모가 자식보다 먼저 오는 접근성 수집 결과. [label]은 개인정보를 이미 가린 글자다. */
internal data class BaeminNode(
    val parentIndex: Int?,
    val bounds: PixelBox,
    val clickable: Boolean = false,
    val hasLabel: Boolean = false,
    val enabled: Boolean = true,
    val visible: Boolean = true,
    val editable: Boolean = false,
    val closeLabel: Boolean = false,
    val timeSaleLabel: Boolean = false,
    val optionSheetTitle: Boolean = false,
    val heading: Boolean = false,
    val requiredOptionLabel: Boolean = false,
    val minimumOrderLabel: Boolean = false,
    val addToCartLabel: Boolean = false,
    /** 세로로 더 스크롤할 수 있는 방향. 세로 목록이 아니면 둘 다 false. */
    val scrollUp: Boolean = false,
    val scrollDown: Boolean = false,
    /** 잘리기 전 원래 크기(접근성 boundsInParent의 너비 · 높이). 모르면 null. */
    val fullWidth: Int? = null,
    val fullHeight: Int? = null,
    /** 보이는 글자의 지문(같음 비교 전용, 글자 자체는 두지 않음). 글자가 없으면 0. */
    val labelKey: Int = 0,
    val label: BaeminLabel? = null,
    val scrollingCollection: Boolean = false,
    val textView: Boolean = false,
    val soldOutLabel: Boolean = false,
    /** 옵션 등을 골랐는지. 고르는 칸이 아니면 null이다. */
    val picked: Boolean? = null,
)

internal class BaeminScreen(
    val snapshotId: String,
    private val viewport: PixelBox,
    val candidates: List<BaeminCandidate>,
    private val covers: List<PixelBox>,
    /** 후보 번호별 가린 글자. 글자가 없는 후보는 들어 있지 않다. */
    val labels: Map<Int, BaeminLabel> = emptyMap(),
    val localAvoid: List<PixelBox>? = null,
    /** 가리기 전 글자로 판정한 주문 상태. null이면 주문을 막는 안내를 찾지 못했다. */
    val orderNotice: BaeminOrderNotice? = null,
    /** 가리기 전 글자에서 버튼 밖의 「장바구니」 제목을 확인했는지. */
    val cartTitle: Boolean = false,
    /** 고르는 칸의 번호와 골랐는지. 배치가 같은지 볼 때는 쓰지 않는다. */
    val picks: Map<Int, Boolean> = emptyMap(),
) {
    private val targets = BaeminTargets(snapshotId, viewport, candidates, covers = covers)

    /** [notices]는 버튼 밖의 상태 안내다. 누를 수 없는 글자로만 넣는다. */
    fun withLabels(
        masked: Map<Int, BaeminLabel>, orderNotice: BaeminOrderNotice? = null, notices: Map<Int, PixelBox> = emptyMap(),
        cartTitle: Boolean = false,
    ): BaeminScreen {
        val added = notices.filter { (idx, box) -> box.valid && viewport.contains(box) && candidates.none { it.idx == idx } }
            .map { (idx, box) -> BaeminCandidate(idx, box, clickable = false) }.take(MAX_CANDIDATES - candidates.size)
        val all = if (added.isEmpty()) candidates else (candidates + added).sortedBy { it.idx }
        val kept = all.map { it.idx }.toSet()
        return BaeminScreen(snapshotId, viewport, all, covers, masked.filterKeys { it in kept }, localAvoid, orderNotice, cartTitle, picks)
    }

    fun onlyCandidate(candidate: BaeminCandidate, label: BaeminLabel) = BaeminScreen(
        snapshotId, viewport, listOf(candidate), covers, mapOf(candidate.idx to label),
        localAvoid ?: candidates.map { it.bounds },
    )

    fun guidePosition(target: C1Target, responseSnapshotId: String): Position =
        targets.guidePosition(target, responseSnapshotId)

    fun matches(other: BaeminScreen, compareCovers: Boolean = true): Boolean =
        sameLayout(other) && (!compareCovers || covers == other.covers)

    /** 가림 창은 현재 위치 판정에 반영하고, 목표가 여전히 같은지는 메뉴 자체로 확인한다. */
    fun matchesForHighlight(other: BaeminScreen, targetIdx: Int): Boolean =
        sameLayout(other) && sameLabel(targetIdx, other)

    private fun sameLayout(other: BaeminScreen): Boolean =
        snapshotId == other.snapshotId && viewport == other.viewport &&
            candidates == other.candidates && orderNotice == other.orderNotice && cartTitle == other.cartTitle

    /**
     * [idx]가 속한 버튼의 글자가 그대로인지 본다. 목록이 바뀌어도 줄의 위치는 같을 수 있다.
     * 다른 칸의 광고 글자가 바뀐 것은 보지 않는다.
     */
    fun sameLabel(idx: Int, other: BaeminScreen): Boolean = rowLabels(idx) == other.rowLabels(idx)

    private fun rowLabels(idx: Int): Map<Int, BaeminLabel> {
        val button = candidates.singleOrNull { it.idx == idx }?.let { it.parentIdx ?: it.idx } ?: return emptyMap()
        val row = candidates.filter { it.idx == button || it.parentIdx == button }.map { it.idx }.toSet()
        return labels.filterKeys { it in row }
    }
}

private const val MAX_CANDIDATES = 300 // C1 screen.elements

/** 현재 화면의 수집 순번을 재사용하고, 빠진 요소의 번호는 다른 후보에 다시 붙이지 않는다. */
internal fun collectBaeminScreen(
    snapshotId: String,
    viewport: PixelBox,
    nodes: List<BaeminNode>,
    covers: List<PixelBox> = emptyList(),
    attachedBottomWindow: Boolean = false,
    menuTitle: Int? = null,
): BaeminScreen? {
    if (snapshotId.isBlank() || !viewport.valid) return null
    if (nodes.withIndex().any { (index, node) ->
            node.parentIndex?.let { it !in 0 until index } == true
        }) return null
    val wholeOptionWindow = attachedBottomWindow && nodes.any {
        it.visible && (it.optionSheetTitle || it.requiredOptionLabel)
    }
    val popup = if (wholeOptionWindow) null else findBaeminPopup(nodes, viewport)
    fun popupMembership(index: Int): Boolean? =
        if (wholeOptionWindow) true else popup?.membership(index, nodes)
    val optionFooter = findOptionFooter(nodes, viewport)
    val owners = arrayOfNulls<Int>(nodes.size)
    val excluded = BooleanArray(nodes.size)
    val candidates = mutableListOf<BaeminCandidate>()
    // 각 노드를 담은 가장 가까운 세로 목록(자기 자신이 목록이면 그 목록). 자식은 부모의 것을 이어받는다.
    val lists = arrayOfNulls<ScrollArea>(nodes.size)
    for ((index, node) in nodes.withIndex()) {
        val parent = node.parentIndex
        val outer = parent?.let { lists[it] }
        lists[index] = if (node.scrollUp || node.scrollDown) {
            ScrollArea(outer?.bounds?.intersect(node.bounds) ?: node.bounds, node.scrollUp, node.scrollDown)
        } else outer
        excluded[index] = node.editable || !node.enabled || (parent != null && excluded[parent])
        val usable = node.visible && node.bounds.valid && viewport.contains(node.bounds)
        // 「품절」은 누를 수 없게 된 칸이나 버튼 밖에 따로 있을 때가 있다. 누를 수 없는 글자로만 넣는다.
        if (node.soldOutLabel && !node.editable && usable && candidates.size < MAX_CANDIDATES &&
            (excluded[index] || !node.clickable && parent?.let { owners[it] } == null)
        ) {
            candidates += BaeminCandidate(index, node.bounds, clickable = false, isPopup = popupMembership(index))
            continue
        }
        if (excluded[index]) continue

        if (node.clickable) {
            // A rejected click owner must not pass its labels to a more distant ancestor.
            if (!usable || node.bounds == viewport || candidates.size == MAX_CANDIDATES) continue
            val inPopup = popupMembership(index)
            candidates += BaeminCandidate(index, node.bounds, clickable = true, isPopup = inPopup,
                coveredOnScreen = (popup != null && inPopup != true) ||
                    optionFooter?.blocks(index, nodes) == true,
                list = outer, cut = node.cut(), labelKey = node.labelKey)
            owners[index] = index
            continue
        }

        val owner = parent?.let { owners[it] }
        owners[index] = owner
        if (!node.hasLabel || !usable || candidates.size == MAX_CANDIDATES) continue
        if (owner != null && nodes[owner].bounds.contains(node.bounds)) {
            val inPopup = popupMembership(owner)
            candidates += BaeminCandidate(index, node.bounds, clickable = false, parentIdx = owner,
                isPopup = inPopup, labelKey = node.labelKey)
        } else if (owner == null && index == menuTitle) {
            candidates += BaeminCandidate(index, node.bounds, clickable = false, isPopup = popupMembership(index),
                labelKey = node.labelKey)
        } else if (owner == null && (node.heading || node.timeSaleLabel || node.optionSheetTitle) &&
            popupMembership(index) == true
        ) {
            // A confirmed heading describes the popup but cannot become a click target.
            candidates += BaeminCandidate(index, node.bounds, clickable = false, isPopup = true)
        }
    }
    val labels = candidates.mapNotNull { item -> nodes[item.idx].label?.let { item.idx to it } }.toMap()
    // 체크 상자는 글자 없는 자식 칸일 때가 있어 후보가 아니어도 본다.
    val picks = nodes.withIndex().filter { it.value.visible && !it.value.editable }
        .mapNotNull { (index, node) -> node.picked?.let { index to it } }.toMap()
    return BaeminScreen(snapshotId, viewport, candidates.toList(), covers, labels, picks = picks)
}

/** 보이는 크기가 원래 크기보다 1px 넘게 작으면 잘린 것. 원래 크기를 모르면 null. */
private fun BaeminNode.cut(): Boolean? {
    val width = fullWidth ?: return null
    val height = fullHeight ?: return null
    if (width <= 0 || height <= 0) return null
    return bounds.right - bounds.left < width - 1 || bounds.bottom - bounds.top < height - 1
}

private data class BaeminPopup(val container: Int, val dismiss: Int, val content: Int?) {
    fun membership(index: Int, nodes: List<BaeminNode>): Boolean? {
        val popupContent = content ?: return null
        val branch = nodes.branchUnder(index, container)
        return if (branch == dismiss) null else branch == popupContent
    }
}

private fun List<BaeminNode>.branchUnder(index: Int, ancestor: Int): Int? {
    var child = index
    while (child != ancestor) {
        val parent = this[child].parentIndex ?: return null
        if (parent == ancestor) return child
        child = parent
    }
    return null
}

/** The wide dismiss area and the titled sheet are siblings in the observed in-app popup. */
private fun findBaeminPopup(nodes: List<BaeminNode>, viewport: PixelBox): BaeminPopup? {
    val dismissAreas = nodes.indices.filter { index ->
        val node = nodes[index]
        node.parentIndex != null && node.visible && node.enabled && node.clickable && node.closeLabel &&
            node.bounds.valid && node.bounds.left == viewport.left && node.bounds.right == viewport.right &&
            node.bounds.top == viewport.top && node.bounds.bottom < viewport.bottom
    }
    val dismiss = dismissAreas.firstOrNull() ?: return null
    val container = requireNotNull(nodes[dismiss].parentIndex)
    if (dismissAreas.size != 1) return BaeminPopup(container, dismiss, null)
    val titles = nodes.indices.filter { nodes[it].visible && (nodes[it].timeSaleLabel || nodes[it].optionSheetTitle) }
    val titleBranches = titles
        .mapNotNull { nodes.branchUnder(it, container) }.distinct()
    val content = titleBranches.singleOrNull()?.takeIf { branch ->
        if (branch == dismiss || !nodes[branch].bounds.valid ||
            nodes[branch].bounds.top < nodes[dismiss].bounds.bottom
        ) return@takeIf false
        val titleIsOption = titles.any { nodes[it].optionSheetTitle && nodes.branchUnder(it, container) == branch }
        nodes.indices.any { index ->
            val node = nodes[index]
            node.visible && node.enabled && nodes.branchUnder(index, container) == branch &&
                if (titleIsOption) node.requiredOptionLabel || node.addToCartLabel
                else node.closeLabel && generateSequence(index) { nodes[it].parentIndex }
                    .takeWhile { it != container }
                    .any { nodes[it].clickable && nodes[it].enabled && nodes[it].visible }
        }
    }
    return BaeminPopup(container, dismiss, content)
}

private data class OptionFooter(val container: Int, val branch: Int?) {
    fun blocks(index: Int, nodes: List<BaeminNode>): Boolean {
        val footer = branch ?: return true
        return nodes.branchUnder(index, container) != footer &&
            nodes[footer].bounds.overlaps(nodes[index].bounds)
    }
}

/** A visible required-option group can be covered by a same-window fixed footer. */
private fun findOptionFooter(nodes: List<BaeminNode>, viewport: PixelBox): OptionFooter? {
    val required = nodes.indices.firstOrNull { nodes[it].visible && nodes[it].requiredOptionLabel } ?: return null
    val minimum = nodes.indices.filter { nodes[it].visible && nodes[it].minimumOrderLabel }
    val add = nodes.indices.filter { nodes[it].visible && nodes[it].addToCartLabel }
    for (container in generateSequence(nodes[required].parentIndex) { nodes[it].parentIndex }) {
        val optionBranch = nodes.branchUnder(required, container) ?: continue
        val addBranches = add.mapNotNull { nodes.branchUnder(it, container) }.toSet()
        val footer = minimum.mapNotNull { nodes.branchUnder(it, container) }.distinct().singleOrNull { branch ->
            val bounds = nodes[branch].bounds
            branch != optionBranch && branch in addBranches && bounds.valid && viewport.contains(bounds) &&
                bounds.top >= nodes[required].bounds.bottom
        }
        if (footer != null) return OptionFooter(container, footer)
    }
    // A readable option row can still be covered by a footer that is absent from the tree.
    return OptionFooter(required, null)
}
