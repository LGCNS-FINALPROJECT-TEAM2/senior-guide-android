package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.bounds.PixelBox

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
    fun mask(labels: List<RawBaeminLabel?>): List<BaeminLabel?>? {
        learn(labels.filterNotNull())
        if (!known) return null
        val hidden = addressArea(labels)
        return labels.mapIndexed { i, label ->
            if (label == null) return@mapIndexed null
            fun clean(raw: String?) = when {
                raw.isNullOrBlank() -> null
                i in hidden -> HIDDEN
                label.place || isBaeminPlace(raw) -> maskBaeminLabel(raw, label.place)
                else -> maskBaeminLabel(hideNames(raw))
            }
            BaeminLabel(clean(label.text), clean(label.desc)).takeIf { it.text != null || it.desc != null }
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
    private fun addressArea(labels: List<RawBaeminLabel?>): Set<Int> {
        val items = labels.indices.filter { i -> labels[i]?.let { !it.place && it.values.none(::isBaeminPlace) } == true }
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

    private companion object {
        const val REACH = 3
        val PLACE_GUIDE = Regex("""현재\s*위치를\s*변경""")
        val WORD = Regex("""[가-힣A-Za-z0-9]+""")
        // 동네 이름만으로는 집을 알 수 없고 「○○동점」 같은 가게 이름에 흔해서 따로 가리지 않는다.
        val AREA = Regex("""[가-힣]+\d*(?:동|읍|면)""")
        val WIDE_AREA = Regex("""[가-힣]+\d*(?:시|도|군|구|리|가)""")
        val CITIES = setOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종", "경기", "강원", "충북", "충남",
            "전북", "전남", "경북", "경남", "제주")
    }
}
