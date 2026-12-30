package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.parser.BaeminNode

/** 배민 16.36.1에서 확인한 메뉴 영역. 메뉴명 예외를 판단하는 데만 사용한다. */
internal data class BaeminMenuEvidence(val listCards: Set<Int>, val detailTitle: Int?) {
    companion object {
        private val listMarkers = setOf("인기메뉴", "추천메뉴")
        private val cartActions = setOf("담기", "장바구니담기")

        fun read(nodes: List<BaeminNode>, raw: List<RawBaeminLabel?>): BaeminMenuEvidence {
            val children = nodes.indices.groupBy { nodes[it].parentIndex }
            val owners = nodes.indices.map { index ->
                generateSequence(nodes[index].parentIndex) { nodes[it].parentIndex }
                    .firstOrNull { nodes[it].scrollingCollection }
            }
            val labels = raw.map { entry -> entry?.values.orEmpty().map { it.filterNot(Char::isWhitespace) } }
            val byCollection = nodes.indices.filter { owners[it] != null }.groupBy { owners[it] }
            val cards = mutableSetOf<Int>()
            val titles = mutableListOf<Int>()
            for ((collection, members) in byCollection) {
                val branchIndices = children[collection].orEmpty()
                if (members.any { raw[it]?.place == true || raw[it]?.values.orEmpty().any(::hasBaeminAddress) }) continue
                if (members.any { index -> labels[index].any { it in listMarkers } }) {
                    // 실제 카드의 담기 버튼은 쉼표 뒤에 보조 설명이 붙는다. 이 값은 영역 판정에만 쓴다.
                    val withCartActions = members.filter { index ->
                        labels[index].any { it in cartActions || it.startsWith("장바구니담기,") }
                    }
                        .mapNotNull { index ->
                            val card = branchUnder(index, collection, nodes) ?: return@mapNotNull null
                            card.takeIf { nodes[card].clickable && generateSequence(index) { nodes[it].parentIndex }
                                .takeWhile { it != card }.any { nodes[it].clickable } }
                        }.toSet()
                    if (withCartActions.size >= 2) cards += withCartActions
                }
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
            return BaeminMenuEvidence(cards, titles.singleOrNull())
        }

        private fun branchUnder(index: Int, ancestor: Int?, nodes: List<BaeminNode>): Int? =
            generateSequence(index) { nodes[it].parentIndex }.firstOrNull { nodes[it].parentIndex == ancestor }
    }
}
