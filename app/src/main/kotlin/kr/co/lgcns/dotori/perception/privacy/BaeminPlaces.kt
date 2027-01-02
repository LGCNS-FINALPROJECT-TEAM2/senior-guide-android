package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.BaeminScreen

/** 가리기 전 화면 글자. 읽는 동안에만 쓰고 저장, 기록, 전송하지 않는다. */
internal class RawBaeminLabel(val bounds: PixelBox, val text: String?, val desc: String?, val place: Boolean = false) {
    val values get() = listOfNotNull(text, desc)
}

/**
 * 배민 화면의 글자를 주변 칸까지 함께 보고 가린다. [maskBaeminLabel]은 글자 하나만 보므로 나뉜 이름을 놓친다.
 *
 * - 주소가 든 칸은 글자와 설명을 모두 가리고, 같은 줄이나 위아래로 붙은 칸도 가린다.
 * - 홈의 주소 칸에서 본 배달지 이름은 안내하는 동안 메모리에만 두고, 다른 화면에 나와도 가린다.
 * - 배달지 이름을 아직 모르면 가릴 수 없는 이름이 있을 수 있어 null을 준다. 이때는 보내지 않는다.
 */
internal class BaeminPlaces {
    private val names = mutableSetOf<String>()
    private var known = false
    val knowsPlace: Boolean get() = known

    /** 안내가 끝났다. */
    fun forget() {
        names.clear()
        known = false
    }

    /** 배달지를 바꿀 수 있는 화면을 지났다. 홈에서 다시 확인할 때까지 보내지 않는다. */
    fun recheck() {
        known = false
    }

    /** [labels]와 같은 순서로 가린 글자를 준다. 보이지 않거나 글자가 없는 칸은 null이다. */
    fun mask(labels: List<RawBaeminLabel?>): List<BaeminLabel?>? = mask(labels, emptySet(), emptySet())

    private fun mask(labels: List<RawBaeminLabel?>, menuLabels: Set<Int>, addressLabels: Set<Int>): List<BaeminLabel?>? {
        learn(labels.filterNotNull())
        if (!known) return null
        val hidden = addressArea(labels, menuLabels) + addressLabels
        return labels.mapIndexed { i, label ->
            if (label == null) return@mapIndexed null
            fun clean(raw: String?) = when {
                raw.isNullOrBlank() -> null
                label.place || isBaeminPlace(raw) -> maskBaeminLabel(raw, label.place)
                i in hidden -> HIDDEN
                else -> maskBaeminLabel(hideNames(raw))
            }
            BaeminLabel(clean(label.text), clean(label.desc)).takeIf { it.text != null || it.desc != null }
        }
    }

    /** 주소인지 메뉴인지 판단할 근거가 없는 글자가 후보에 남으면 화면 전체를 보류한다. */
    fun forRequest(
        screen: BaeminScreen, nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>,
        evidence: BaeminMenuEvidence = BaeminMenuEvidence.read(nodes, raw),
    ): BaeminScreen? {
        // 결제 화면에 장바구니 제목과 수량 버튼이 남더라도 결제 표시를 우선한다.
        if (isCheckout(nodes, raw)) return null
        val buttons = screen.candidates.filter { it.clickable }.associateBy { it.idx }
        val placeButtons = screen.candidates.mapNotNull { candidate ->
            val values = raw[candidate.idx]?.values.orEmpty()
            if (values.none(::isBaeminPlace)) return@mapNotNull null
            buttons[candidate.parentIdx ?: candidate.idx]
        }.distinctBy { it.idx }
        if (placeButtons.isNotEmpty() && evidence.listCards.isEmpty() &&
            evidence.rankedTitles.isEmpty() && evidence.detailTitle == null
        ) {
            learn(raw.filterNotNull())
            val hasExplicit = screen.candidates.any { candidate ->
                raw[candidate.idx]?.takeUnless { it.place }?.values.orEmpty().any { SEARCH_BUTTON.containsMatchIn(it.trim()) }
            }
            val search = screen.candidates.mapNotNull { candidate ->
                val label = raw[candidate.idx]?.takeUnless { it.place } ?: return@mapNotNull null
                val markers = label.values.map(String::trim)
                val explicit = markers.any { SEARCH_BUTTON.containsMatchIn(it) }
                if (!explicit && (hasExplicit || markers.none { it == "검색" || it == "검색창" })) return@mapNotNull null
                val button = buttons[candidate.parentIdx ?: candidate.idx] ?: return@mapNotNull null
                if (button.isPopup == true || button.coveredOnScreen || !button.bounds.contains(candidate.bounds) ||
                    placeButtons.any { it.idx == button.idx || it.bounds.overlaps(button.bounds) }
                ) return@mapNotNull null
                button
            }
            val target = search.distinctBy { it.idx }.singleOrNull() ?: return null
            // 추천 문구나 배달지 글자를 전달하지 않는다. 다른 버튼의 좌표는 말풍선 배치에만 쓴다.
            return screen.onlyCandidate(target, BaeminLabel("검색 버튼", null))
        }
        val address = addressArea(raw, emptySet(), expand = false) + raw.indices.filter { index ->
            raw[index]?.let { it.place || it.values.any(::isBaeminPlace) } == true
        }
        // 주소 표시가 다른 칸에 있어도 그 카드나 작은 배달지 묶음을 메뉴 예외에서 제외한다.
        val addressContainers = address.mapNotNull { index ->
            generateSequence(index) { nodes[it].parentIndex }.firstOrNull { nodes[it].clickable }
                ?: nodes[index].parentIndex?.takeIf { parent ->
                    val container = nodes[parent]
                    container.parentIndex != null && container.bounds != nodes.first().bounds &&
                        container.bounds.contains(nodes[index].bounds)
                }
        }.toSet()
        val addressLabels = raw.indices.filterTo(address.toMutableSet()) { index ->
            generateSequence(index) { nodes[it].parentIndex }.any { it in addressContainers }
        }
        val menuCards = menuCards(screen, nodes, raw, addressLabels)
        val verifiedTitles = verifiedTitles(screen, nodes, raw, evidence, addressLabels)
        val menu = pricedMenuLabels(screen, raw, menuCards) + menuLabelsWithAction(screen, nodes, raw, menuCards) + verifiedTitles
        val public = screen.candidates.mapNotNull { candidate ->
            val values = raw[candidate.idx]?.values.orEmpty()
            candidate.idx.takeIf { values.isNotEmpty() && values.all { isPublicLabel(it.trim()) } }
        }
        val masked = mask(raw, menu.keys + public, addressLabels) ?: return null
        val verified = verifiedTitles.any { (index, name) -> masked[index]?.let { name == it.text || name == it.desc } == true }
        val cart = isCart(screen, nodes, raw)
        val notices = orderNotices(screen, nodes, raw)
        val labels = mutableMapOf<Int, BaeminLabel>()
        for (candidate in screen.candidates) {
            val label = masked[candidate.idx] ?: continue
            // 주문 버튼의 이름은 남겨야 앱이 강조를 막을 수 있다.
            val order = raw[candidate.idx]?.values.orEmpty().any { ORDER.matches(it.trim()) }
            // 메뉴 이름이나 별명이 섞여 있어도 「품절」이라는 사실만 보낸다.
            if (!order && (cart || nodes[candidate.idx].soldOutLabel && !candidate.clickable && candidate.parentIdx == null) &&
                raw[candidate.idx]?.values.orEmpty().any(::isSoldOut)
            ) {
                labels[candidate.idx] = BaeminLabel("품절", null)
                continue
            }
            // 영업 종료와 최소 금액 미달도 원문 대신 고정 문구만 보낸다.
            val state = notices[candidate.idx]?.label
            if (cart && !order && state != null && raw[candidate.idx]?.values.orEmpty().none { SHORT_AMOUNT.matches(it.trim()) }) {
                labels[candidate.idx] = BaeminLabel(state, null)
                continue
            }
            fun safe(value: String?) = value == null || value == menu[candidate.idx] || isPublicLabel(value)
            if (!verified && !cart && (!safe(label.text) || !safe(label.desc))) return null
            // 확인된 메뉴가 있는 화면과 장바구니도 나머지 글자는 각각 가린 뒤에만 보낸다.
            labels[candidate.idx] = BaeminLabel(label.text.takeIf(::safe) ?: label.text?.let { HIDDEN },
                label.desc.takeIf(::safe) ?: label.desc?.let { HIDDEN })
        }
        // 버튼 밖의 상태 안내는 후보에 없으므로 장바구니일 때만 고정 문구로 더한다.
        val outside = if (!cart) emptyMap() else notices.filter { (index, notice) ->
            notice.label != null && screen.candidates.none { it.idx == index }
        }
        outside.forEach { (index, notice) -> labels[index] = BaeminLabel(notice.label, null) }
        return screen.withLabels(labels, notices.values.minOrNull(), outside.mapValues { nodes[it.key].bounds },
            cart && hasCartTitle(nodes, raw))
    }

    /**
     * 「주문하기」가 있는 화면에서 칸마다 주문 상태를 가리기 전 글자로 판정한다.
     * 버튼 밖의 글자는 상태 안내일 수 있어, 뜻을 모르면 [BaeminOrderNotice.UNKNOWN]으로 둔다.
     * 버튼 안이나 수량 버튼과 한 묶음인 글자는 메뉴 이름일 수 있어 상태를 알리는 말이나 문장일 때만 본다.
     */
    private fun orderNotices(
        screen: BaeminScreen, nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>,
    ): Map<Int, BaeminOrderNotice> {
        fun values(index: Int) = raw[index]?.values.orEmpty().map(String::trim).filter(String::isNotEmpty)
        val orders = screen.candidates.map { it.idx }.filter { index -> values(index).any(ORDER::matches) }
        if (orders.isEmpty()) return emptyMap()
        fun parents(index: Int) = generateSequence(nodes[index].parentIndex) { nodes[it].parentIndex }
        val byIdx = screen.candidates.associateBy { it.idx }
        // 주문 버튼 안에 같이 적힌 글자는 메뉴 이름일 수 없다.
        val orderButtons = orders.map { byIdx.getValue(it).parentIdx ?: it }.toSet()
        fun around(match: (Int) -> Boolean) = nodes.indices.filter(match).flatMap { parents(it).toList() }.toSet()
        val menuRows = around { index -> values(index).any { it in QUANTITY_BUTTONS } } -
            around { index -> index in orders || values(index).any(CART_TITLE::matches) } - 0
        return buildMap {
            for (index in nodes.indices) {
                val label = raw[index]?.takeIf { nodes[index].visible && !it.place && it.values.none(::isBaeminPlace) } ?: continue
                val inOrder = index in orderButtons || parents(index).any { it in orderButtons }
                val menu = !inOrder && (nodes[index].clickable || parents(index).any { nodes[it].clickable } || nodes[index].parentIndex in menuRows)
                val found = label.values.map(String::trim).filter(String::isNotEmpty).mapNotNull { value ->
                    BaeminOrderNotice.of(value) ?: BaeminOrderNotice.UNKNOWN.takeIf {
                        !menu && !isPublicLabel(value) && !CART_TITLE.matches(value) && !BaeminOrderNotice.isOrdinary(value) &&
                            !hasBaeminAddress(value) && hideNames(value) == value
                    }
                }
                found.minOrNull()?.let { put(index, it) }
            }
        }
    }

    /**
     * 장바구니인지. 주문 버튼이 하나 있고 버튼 밖의 「장바구니」 제목이나 수량 버튼이 함께 보여야 한다.
     * 여기서는 메뉴 이름을 확인할 수 없으므로 정해 둔 문구만 보내고 나머지는 가린다. 실제 화면은 확인하지 않았다.
     */
    private fun isCart(screen: BaeminScreen, nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>): Boolean {
        fun has(index: Int, match: (String) -> Boolean) = raw[index]?.takeUnless { it.place }?.values.orEmpty().any { match(it.trim()) }
        val buttons = screen.candidates.filter { it.clickable && it.isPopup != true }.map { it.idx }.toSet()
        val order = screen.candidates.filter { has(it.idx, ORDER::matches) }
            .mapNotNull { item -> (item.parentIdx ?: item.idx).takeIf { it in buttons } }.distinct()
        if (order.size != 1) return false
        return hasCartTitle(nodes, raw) || screen.candidates.any { has(it.idx) { label -> label in QUANTITY_BUTTONS } }
    }

    /** 결제 화면을 구별하는 글자는 기기에서만 확인하고 전송하지 않는다. */
    private fun isCheckout(nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>): Boolean = nodes.indices.any { index ->
        if (!nodes[index].visible) return@any false
        val label = raw[index]?.takeUnless { it.place } ?: return@any false
        val inButton = generateSequence(index) { nodes[it].parentIndex }.any { nodes[it].clickable }
        label.values.any { value ->
            val text = value.trim().removeSuffix(", 버튼").filterNot(Char::isWhitespace)
            if (inButton) CHECKOUT_ACTION.matches(text) else text in CHECKOUT_TITLES
        }
    }

    /** 버튼 밖에 「장바구니」 제목이 보이는지. 다른 화면의 「장바구니」 버튼 안에 든 글자는 제목이 아니다. */
    private fun hasCartTitle(nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>): Boolean = nodes.indices.any { index ->
        nodes[index].visible && raw[index]?.takeUnless { it.place }?.values.orEmpty().any { CART_TITLE.matches(it.trim()) } &&
            generateSequence(index) { nodes[it].parentIndex }.none { nodes[it].clickable }
    }

    private fun verifiedTitles(
        screen: BaeminScreen, nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>,
        evidence: BaeminMenuEvidence, address: Set<Int>,
    ): Map<Int, String> = buildMap {
        fun name(index: Int): String? = raw[index]?.values.orEmpty().map(String::trim).distinct().singleOrNull()
            ?.takeIf(::isMenuName)
        for ((card, title) in evidence.rankedTitles) {
            if (card !in address && title !in address &&
                screen.candidates.any { it.idx == title && it.parentIdx == card }
            ) name(title)?.let { put(title, it) }
        }
        val rows = screen.candidates.filter { it.parentIdx in evidence.listCards && it.parentIdx !in address }
            .groupBy { it.parentIdx }
        val children = nodes.indices.groupBy { nodes[it].parentIndex }
        for ((card, row) in rows) {
            val body = children[card].orEmpty().singleOrNull()?.takeIf { !nodes[it].clickable && !nodes[it].textView }
            // 상품명은 카드의 첫 글자 묶음 바로 아래에 있다. 그 아래 장식·추천 문구는 후보가 아니다.
            val titleGroup = if (body == null) card else children[body]?.firstOrNull { !nodes[it].clickable && !nodes[it].textView }
            val title = row.singleOrNull {
                it.idx !in address && nodes[it.idx].parentIndex == titleGroup && nodes[it.idx].textView && name(it.idx) != null
            } ?: continue
            put(title.idx, requireNotNull(name(title.idx)))
        }
        evidence.detailTitle?.takeIf { index -> index !in address && screen.candidates.any { it.idx == index } }
            ?.let { index -> name(index)?.let { put(index, it) } }
    }

    /** 가격이나 담기만으로는 배달지 별명과 메뉴 이름을 구분할 수 없다. */
    private fun menuCards(
        screen: BaeminScreen, nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>, address: Set<Int>,
    ): Set<Int> {
        val menuSections = nodes.indices.mapNotNull { index ->
            val heading = nodes[index]
            val parent = heading.parentIndex ?: return@mapNotNull null
            val section = nodes[parent]
            val labels = raw[index]?.values.orEmpty()
            parent.takeIf {
                index !in address && heading.visible && heading.heading && !heading.clickable &&
                    labels.isNotEmpty() && labels.all { it.trim() == "메뉴" } &&
                    !section.clickable && section.parentIndex != null && section.bounds != nodes.first().bounds &&
                    section.bounds.contains(heading.bounds)
            }
        }.toSet()
        return screen.candidates.filter { card ->
            card.clickable && card.idx !in address &&
                generateSequence(nodes[card.idx].parentIndex) { nodes[it].parentIndex }.any { section ->
                    section in menuSections && nodes[section].bounds.contains(card.bounds)
                }
        }.mapTo(mutableSetOf()) { it.idx }
    }

    /** 같은 버튼 아래에 이름과 가격이 별도 요소로 확인된 행만 메뉴로 본다. */
    private fun pricedMenuLabels(screen: BaeminScreen, raw: List<RawBaeminLabel?>, menuCards: Set<Int>): Map<Int, String> = buildMap {
        val byButton = screen.candidates.filter { it.parentIdx != null }.groupBy { it.parentIdx }
        for (button in screen.candidates.filter { it.idx in menuCards }) {
            if (raw[button.idx]?.values.orEmpty().any { it.isNotBlank() }) continue
            val children = byButton[button.idx].orEmpty()
            if (children.size != 2) continue
            val values = children.mapNotNull { child ->
                val field = raw[child.idx]?.takeUnless { it.place } ?: return@mapNotNull null
                val label = field.values.map(String::trim).filter(String::isNotEmpty).distinct().singleOrNull()
                    ?: return@mapNotNull null
                child.idx to label
            }
            if (values.size != 2) continue
            val price = values.singleOrNull { PRICE.matches(it.second) } ?: continue
            val name = values.first { it != price }
            if (!isMenuName(name.second)) continue
            put(name.first, name.second)
            put(price.first, price.second)
        }
    }

    /** 가격이 없을 때는 메뉴 동작 버튼과 이름이 같은 카드 안에 있어야 한다. */
    private fun menuLabelsWithAction(
        screen: BaeminScreen, nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>, menuCards: Set<Int>,
    ): Map<Int, String> = buildMap {
        val buttons = screen.candidates.filter { it.clickable && it.isPopup != true }.associateBy { it.idx }
        val textsByButton = screen.candidates.filter { !it.clickable }.groupBy { it.parentIdx }
        for (action in buttons.values) {
            val values = raw[action.idx]?.takeUnless { it.place }?.values.orEmpty()
            if (values.isEmpty() || values.any { it.trim() !in MENU_ACTIONS }) continue
            val owner = generateSequence(nodes[action.idx].parentIndex) { nodes[it].parentIndex }
                .firstOrNull { nodes[it].clickable }?.let(buttons::get) ?: continue
            if (owner.idx !in menuCards || !owner.bounds.contains(action.bounds) ||
                raw[owner.idx]?.values.orEmpty().any { it.isNotBlank() }
            ) continue
            val fields = textsByButton[owner.idx].orEmpty().filter { item ->
                raw[item.idx]?.values.orEmpty().any { !isPublicLabel(it.trim()) }
            }
            val title = fields.singleOrNull() ?: continue
            val label = raw[title.idx]?.takeUnless { it.place }?.values.orEmpty()
                .map(String::trim).distinct().singleOrNull()?.takeIf(::isMenuName) ?: continue
            put(title.idx, label)
        }
    }

    private fun learn(labels: List<RawBaeminLabel>) {
        val values = labels.flatMap { it.values }
        val cells = values.filter { PLACE_GUIDE.containsMatchIn(it) }
        if (cells.isEmpty()) return
        val found = cells.map { it.substring(0, PLACE_GUIDE.find(it)!!.range.first).trim(' ', '\n', '\t', '\u00A0', ',') }
        // 안내 말만 있고 이름이 다른 칸에 있으면 어느 칸이 이름인지 알 수 없다.
        known = cells.all(::isBaeminPlace) && found.all { it.isNotBlank() }
        names += (found + labels.filter { it.place }.flatMap { it.values }.filterNot { PLACE_GUIDE.containsMatchIn(it) })
            .map { it.trimEnd('.', '…', ' ') }.filter { it.isNotBlank() }
    }

    private fun hideNames(raw: String): String {
        var result = raw
        for (name in names) {
            val whole = name.compact()
            if (raw.compact().equals(whole, ignoreCase = true)) return HIDDEN
            val address = hasBaeminAddress(name)
            val words = WORD.findAll(name).map { it.value }.filterNot { word ->
                word.all(Char::isDigit) || word in placeNames || AREA.matches(word) ||
                    address && (WIDE_AREA.matches(word) || word.take(2) in CITIES)
            }.toList()
            if (words.isEmpty() && WORD.containsMatchIn(name)) continue
            if (whole.length >= 3) {
                val spaced = whole.map { Regex.escape(it.toString()) }.joinToString("""\s*""")
                result = Regex(spaced, RegexOption.IGNORE_CASE).replace(result, Regex.escapeReplacement(HIDDEN))
            }
            // 이름의 일부만 나온 단어도 가린다.
            val parts = words.filter { it.length >= 2 }
            result = WORD.replace(result) { found ->
                val word = found.value
                val part = parts.any { it.contains(word, true) && word.length >= 2 || word.contains(it, true) }
                // 이미 가린 표시 안의 글자는 그대로 둔다.
                if (part && !(word == "가림" && result.getOrNull(found.range.first - 1) == '[')) HIDDEN else word
            }
        }
        return result
    }

    /**
     * 주소가 든 칸과, 그 칸에서 [REACH]칸까지 붙어 있는 칸의 순번.
     * 메뉴 목록도 줄줄이 붙어 있어 끝없이 따라가면 화면 전체가 가려진다.
     */
    private fun addressArea(labels: List<RawBaeminLabel?>, menuLabels: Set<Int>, expand: Boolean = true): Set<Int> {
        val items = labels.indices.filter { i ->
            i !in menuLabels && labels[i]?.let { !it.place && it.values.none(::isBaeminPlace) } == true
        }
        val whole = items.filter { i ->
            labels[i]!!.values.any { hasBaeminAddress(it) || PLACE_GUIDE.containsMatchIn(it) }
        }.toSet()
        val hits = whole.toMutableSet()
        val near = items.associateWith { a -> items.filter { it != a && labels[a]!!.bounds.near(labels[it]!!.bounds) } }
        val roads = mutableSetOf<Int>()
        // 「별빛」과 「아파트」, 「101동」과 「1203호」처럼 이어 붙여야 주소가 되는 칸.
        for (a in items) for (b in near.getValue(a)) {
            if (a in whole || b in whole || !labels[a]!!.bounds.before(labels[b]!!.bounds)) continue
            val joined = labels[a]!!.values.flatMap { first ->
                labels[b]!!.values.flatMap { second -> listOf("$first $second", first + second) }
            }
            if (joined.any(::hasBaeminBuilding)) hits += listOf(a, b)
            // 「빼빼로」와 「2」도 도로명처럼 보인다. 두 칸만 가리고 더 번지지 않게 한다.
            else if (joined.any(::hasBaeminAddress)) roads += listOf(a, b)
        }
        if (!expand) return hits + roads
        val area = hits.toMutableSet()
        var edge: Set<Int> = hits
        repeat(REACH) { edge = edge.flatMap { near.getValue(it) }.filter(area::add).toSet() }
        area += roads
        // 감싼 칸은 가리되, 화면 전체를 감싼 칸을 거쳐 모든 칸으로 번지지는 않게 한다.
        val wrapped = items.filter { i ->
            val box = labels[i]!!.bounds
            area.any { box.contains(labels[it]!!.bounds) } || hits.any { labels[it]!!.bounds.contains(box) }
        }
        return area + wrapped
    }

    /** 같은 줄에서 옆에 있거나 바로 위아래 줄인지. */
    private fun PixelBox.near(other: PixelBox): Boolean {
        if (!valid || !other.valid || contains(other) || other.contains(this)) return false
        val line = minOf(bottom - top, other.bottom - other.top)
        val gapX = maxOf(left, other.left) - minOf(right, other.right)
        val gapY = maxOf(top, other.top) - minOf(bottom, other.bottom)
        return -gapY * 2 > line && gapX <= line * 2 || gapX < 0 && gapY <= line
    }

    /** 읽는 순서에서 앞인지. 같은 줄이면 왼쪽, 아니면 위쪽이 앞이다. */
    private fun PixelBox.before(other: PixelBox): Boolean {
        val sameRow = (minOf(bottom, other.bottom) - maxOf(top, other.top)) * 2 > minOf(bottom - top, other.bottom - other.top)
        return if (sameRow) left < other.left else top < other.top
    }

    private fun String.compact() = filterNot { it.isWhitespace() || it == '\u00A0' }

    companion object {
        val PRICE = Regex("""(?:[1-9]\d{0,7}|[1-9]\d{0,2}(?:,\d{3}){1,2}|0)\s*원""")
        val QUANTITY = Regex("""(?:[1-9]\d?|0)\s*(?:개|잔)""")
        val REDACTED = Regex("""(?:\[(?:가림|이름|잔액)]\s*[,/·]?\s*)+""")
        /** 정해진 배달 방법만 앞에 올 수 있다. 다른 말이 붙으면 별명일 수 있어 통과시키지 않는다. */
        val ORDER = Regex("""(?:(?:한집배달|알뜰배달|가게배달|배달|포장)\s*)?주문하기""")
        val SHORT_AMOUNT = Regex("""${PRICE.pattern}\s*더\s*담으면\s*주문\s*(?:가능|가능해요|할 수 있어요)|최소\s*주문\s*금액\s*(?:미달|부족)""")
        val QUANTITY_BUTTONS = setOf("수량 늘리기", "수량 줄이기")
        private val SOLD_OUT = Regex("""(?<![가-힣])품절(?!\s*시(?![가-힣]))(?:된|입니다|이에요|됐어요|되었어요)?(?![가-힣])""")

        /** 품절을 알리는 말인지. 「품절 시 요청사항」은 아니다. */
        fun isSoldOut(text: String) = SOLD_OUT.containsMatchIn(text)
        val MENU_ACTIONS = setOf("옵션 선택", "담기", "장바구니 담기")
        val PUBLIC_LABELS = setOf(
            "배달", "한집배달", "알뜰배달", "가게배달", "포장", "검색", "검색창", "뒤로", "뒤로 가기", "닫기",
            "홈", "메뉴", "옵션", "옵션 선택", "필수", "필수 선택", "필수 옵션 선택", "수량", "담기",
            "장바구니", "장바구니 보기", "주문하기", "품절", "영업 종료", "영업종료", "최소 주문 금액",
            "최소주문금액", "수량 늘리기", "수량 줄이기", "취소", "확인", "삭제",
            "$HIDDEN, 현재 위치를 변경할 수 있습니다.", "$HIDDEN, 현재 위치를 변경할 수 있습니다",
        ) + MENU_ACTIONS
        fun isPublicLabel(text: String) =
            text in PUBLIC_LABELS || PRICE.matches(text) || QUANTITY.matches(text) || REDACTED.matches(text) ||
                ORDER.matches(text) || SHORT_AMOUNT.matches(text)

        fun isMenuName(text: String) = text.length in 1..40 && '\n' !in text && '\r' !in text &&
            !isPublicLabel(text) && maskBaeminLabel(text) == text

        /** 「장바구니」 제목. 「장바구니 1」, 「장바구니(2)」처럼 담은 개수가 붙을 수 있다. 보내도 되는 글자에는 넣지 않는다. */
        private val CART_TITLE = Regex("""장바구니\s*(?:\d{1,3}개?|\(\s*\d{1,3}개?\s*\))?""")
        private val CHECKOUT_TITLES = setOf("결제", "결제화면", "결제정보", "결제방법", "주문/결제", "주문·결제", "주문및결제")
        private val CHECKOUT_ACTION = Regex("""결제하기|[0-9,]+원결제(?:하기)?""")
        const val REACH = 3
        val PLACE_GUIDE = Regex("""현재\s*위치를\s*변경""")
        private val SEARCH_BUTTON = Regex("""^검색\s*버튼(?:\s*,|$)""")
        val WORD = Regex("""[가-힣A-Za-z0-9]+""")
        // 동네 이름만으로는 집을 알 수 없고 「○○동점」 같은 가게 이름에 흔해서 따로 가리지 않는다.
        val AREA = Regex("""[가-힣]+\d*(?:동|읍|면)""")
        val WIDE_AREA = Regex("""[가-힣]+\d*(?:시|도|군|구|리|가)""")
        val CITIES = setOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종", "경기", "강원", "충북", "충남",
            "전북", "전남", "경북", "경남", "제주")
    }
}
