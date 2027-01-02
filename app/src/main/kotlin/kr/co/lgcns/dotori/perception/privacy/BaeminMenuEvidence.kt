package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.parser.BaeminNode

/** 배민 16.36.1에서 확인한 메뉴 영역. 메뉴명 예외를 판단하는 데만 사용한다. */
internal data class BaeminMenuEvidence(
    val listCards: Set<Int>,
    val detailTitle: Int?,
    val rankedTitles: Map<Int, Int> = emptyMap(),
) {
    companion object {
        private val listMarkers = setOf("인기메뉴", "추천메뉴")
        private val cartActions = setOf("담기", "장바구니담기")
        private val rankBadge = Regex("""인기[1-9]\d?위""")

        fun read(nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>): BaeminMenuEvidence {
            val children = nodes.indices.groupBy { nodes[it].parentIndex }
            val owners = nodes.indices.map { index ->
                generateSequence(nodes[index].parentIndex) { nodes[it].parentIndex }
                    .firstOrNull { nodes[it].scrollingCollection }
            }
            val labels = raw.map { entry -> entry?.values.orEmpty().map { it.filterNot(Char::isWhitespace) } }
            val byCollection = nodes.indices.filter { owners[it] != null }.groupBy { owners[it] }
            val cards = mutableSetOf<Int>()
            val ranked = mutableMapOf<Int, Int>()
            val titles = mutableListOf<Int>()
            for ((collection, members) in byCollection) {
                val branchIndices = children[collection].orEmpty()
                val addressInCollection = members.any { hasAddress(raw[it]) }
                // 쉼표 뒤 버튼 설명은 영역 판정에만 쓰고 내보내지 않는다.
                val withCartActions = members.filter { index ->
                    labels[index].any { it in cartActions || it.startsWith("장바구니담기,") }
                }.mapNotNull { index ->
                    val card = branchUnder(index, collection, nodes) ?: return@mapNotNull null
                    card.takeIf { nodes[card].clickable && generateSequence(index) { nodes[it].parentIndex }
                        .takeWhile { it != card }.any { nodes[it].clickable } }
                }.toSet()
                if (withCartActions.size >= 2) {
                    val byCard = members.groupBy { branchUnder(it, collection, nodes) }
                    val recognized = withCartActions.mapNotNull { card ->
                        findRankedTitle(nodes, raw, labels, children, byCard[card].orEmpty())?.let { card to it }
                    }
                    ranked.putAll(recognized)
                    if (!addressInCollection && members.any { index -> labels[index].any { it in listMarkers } }
                    ) cards += withCartActions
                }
                if (addressInCollection) continue
                val photo = members.filter { "메뉴사진" in labels[it] }.singleOrNull() ?: continue
                val quantity = members.filter { "수량" in labels[it] }.singleOrNull() ?: continue
                val photoBranch = branchUnder(photo, collection, nodes) ?: continue
                val quantityBranch = branchUnder(quantity, collection, nodes) ?: continue
                val photoPosition = branchIndices.indexOf(photoBranch)
                // 사진 뒤에 보조 문구가 있고, 다음 독립 글자 묶음에 상품명이 있다.
                val nameBranch = branchIndices.getOrNull(photoPosition + 2) ?: continue
                if (photoPosition < 0 || !nodes[photoBranch].clickable || nodes[nameBranch].clickable ||
                    nameBranch >= quantityBranch || !nodes[branchIndices[photoPosition + 1]].textView
                ) continue
                val title = children[nameBranch].orEmpty().singleOrNull { index ->
                    nodes[index].visible && nodes[index].textView && !nodes[index].clickable &&
                        raw[index]?.values.orEmpty().map(String::trim).distinct().singleOrNull()?.let { BaeminPlaces.isMenuName(it) } == true
                }
                if (title != null) titles += title
            }
            return BaeminMenuEvidence(cards, titles.singleOrNull(), ranked)
        }

        /** 목록 제목이 다른 접근성 목록에 있을 때 순위 바로 다음 제목과 같은 카드의 가격을 확인한다. */
        private fun findRankedTitle(
            nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>, labels: List<List<String>>,
            children: Map<Int?, List<Int>>, members: List<Int>,
        ): Int? {
            if (members.any { hasAddress(raw[it]) }) return null
            val badge = members.singleOrNull { index ->
                val node = nodes[index]
                node.visible && node.textView && !node.clickable && labels[index].distinct().singleOrNull()
                    ?.let(rankBadge::matches) == true
            } ?: return null
            val badgeBox = nodes[badge].parentIndex ?: return null
            val siblings = children[nodes[badgeBox].parentIndex].orEmpty()
            val badgePosition = siblings.indexOf(badgeBox)
            if (badgePosition < 0 || nodes[badgeBox].clickable || nodes[badgeBox].textView) return null
            val title = siblings.getOrNull(badgePosition + 1)?.takeIf { it in members } ?: return null
            val name = nodes[title]
            if (!name.visible || !name.textView || name.clickable ||
                raw[title]?.values.orEmpty().map(String::trim).distinct().singleOrNull()
                    ?.let(BaeminPlaces::isMenuName) != true
            ) return null
            val price = members.singleOrNull { index ->
                val node = nodes[index]
                node.visible && !node.clickable && isCardPrice(raw[index]) &&
                    node.bounds.left == name.bounds.left && name.bounds.bottom <= node.bounds.top
            } ?: return null
            return title.takeIf { nodes[badge].bounds.bottom <= name.bounds.top && nodes[price].bounds.valid }
        }

        // 배민은 가격의 접근성 설명 앞에 쉼표를 붙인다. 카드 확인에만 이 구분자를 제외한다.
        private fun isCardPrice(raw: RawBaeminLabel?): Boolean {
            if (raw == null) return false
            return listOfNotNull(raw.text?.trim(), raw.desc?.trim()?.removePrefix(",")?.trim())
                .filter(String::isNotEmpty).distinct().singleOrNull()?.let(BaeminPlaces.PRICE::matches) == true
        }

        private fun hasAddress(raw: RawBaeminLabel?) =
            raw?.let { it.place || it.values.any(::hasBaeminAddress) } == true

        private fun branchUnder(index: Int, ancestor: Int?, nodes: List<BaeminNode>): Int? =
            generateSequence(index) { nodes[it].parentIndex }.firstOrNull { nodes[it].parentIndex == ancestor }
    }
}
