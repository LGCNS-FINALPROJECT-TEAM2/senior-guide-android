package kr.co.lgcns.dotori.data.route

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * 화면에서 읽은 글자 하나.
 * [role]은 BUTTON 또는 TEXT로, 글자와 위 2단계 부모로 정한다(화면 판별 기준). [editable]은 글자를 쓰는 칸이다.
 */
internal data class UiText(val role: String, val text: String, val editable: Boolean = false)

/** 화면 판별 결과. */
internal sealed interface ScreenMatch {
    data class Found(val key: String) : ScreenMatch

    /** 점수가 비슷한 화면이 여럿이고, 정상 경로로도 고를 수 없다. 서버에 넘긴다. */
    data class Ambiguous(val keys: List<String>) : ScreenMatch

    /** 후보가 전부 보호 화면이다. 어느 화면인지 추정해 진척도를 바꾸지 않는다. */
    data object Protected : ScreenMatch

    /** 맞는 등록 화면이 없다. */
    data object None : ScreenMatch
}

/**
 * 커넥톰 screens의 match로 지금 화면을 정한다.
 *
 * - max_elements를 넘는 화면, required_text가 하나라도 없는 화면은 후보에서 뺀다.
 * - tokens(「역할:글자」)가 맞은 비율이 min_overlap 이상이면 후보다. tokens 없이 required_text만 있으면 다 맞았을 때 1점이다.
 * - 1등이 2등보다 min_margin 이상 앞서면 1등이다. 비기면 [expected](정상 경로의 다음 화면) 안에 있는 화면을 고르고,
 *   없으면 [ScreenMatch.Ambiguous]로 서버에 넘긴다.
 * - 여러 화면의 tokens에 함께 나오는 글자(「BUTTON:닫기」 등)를 공통 글자라 한다. required_text가 없고 맞은 tokens가
 *   공통 글자뿐인 화면은 그것만으로 확정하지 않는다. 그 화면만의 단서가 맞은 후보가 하나도 없을 때만 같은 규칙으로 고른다
 *   (커넥톰 명세 v1.12, 석주님 #41 리뷰 ①).
 * - match에 max_elements만 있는 화면(로딩)은 다른 후보가 하나도 없을 때만 고른다.
 * - required_text를 tokens보다 앞세우는 규칙은 12/23 확정 뒤에 넣는다.
 */
internal object ScreenMatcher {

    private const val EPSILON = 1e-9

    fun identify(map: Connectome, elements: List<UiText>, expected: Collection<String> = emptyList()): ScreenMatch {
        val shared = sharedTokens(map)
        val scored = mutableListOf<Pair<String, Double>>()
        val sharedOnly = mutableListOf<Pair<String, Double>>()
        val fallback = mutableListOf<String>()
        map.screens.forEach { screen ->
            val match = screen.match ?: return@forEach
            val max = (match["max_elements"] as? JsonPrimitive)?.intOrNull
            if (max != null && elements.size > max) return@forEach
            val required = match.strings("required_text")
            if (required.any { text -> elements.none { !it.editable && text in it.text } }) return@forEach
            val tokens = match.strings("tokens")
            when {
                tokens.isNotEmpty() -> {
                    val hit = tokens.filter { has(elements, it) }
                    val score = hit.size.toDouble() / tokens.size
                    if (score + EPSILON >= map.matchDefaults.minOverlap) {
                        if (required.isEmpty() && hit.all { it in shared }) sharedOnly += screen.key to score
                        else scored += screen.key to score
                    }
                }
                required.isNotEmpty() -> scored += screen.key to 1.0
                else -> fallback += screen.key
            }
        }
        if (scored.isNotEmpty()) return rank(map, scored, expected)
        if (sharedOnly.isNotEmpty()) return rank(map, sharedOnly, expected)
        return fallback.singleOrNull()?.let { ScreenMatch.Found(it) } ?: ScreenMatch.None
    }

    private fun rank(map: Connectome, scored: List<Pair<String, Double>>, expected: Collection<String>): ScreenMatch {
        val best = scored.maxOf { it.second }
        val near = scored.filter { best - it.second < map.matchDefaults.minMargin - EPSILON }.map { it.first }
        if (near.size == 1) return ScreenMatch.Found(near.single())
        // 예상 경로만으로 결제 화면과 일반 화면 사이의 동점을 깨지 않는다.
        val blocked = near.filter { map.screen(it)?.protection()?.blocked == true }
        if (blocked.size == near.size) return ScreenMatch.Protected
        if (blocked.isNotEmpty()) return ScreenMatch.Ambiguous(near)
        near.firstOrNull { it in expected }?.let { return ScreenMatch.Found(it) }
        return ScreenMatch.Ambiguous(near)
    }

    /** 두 화면 이상의 tokens에 나오는 글자. 커넥톰에서 계산하므로 앱마다 따로 적지 않는다. */
    internal fun sharedTokens(map: Connectome): Set<String> =
        map.screens
            .flatMap { screen -> screen.match?.strings("tokens").orEmpty().distinct() }
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
            .keys

    /** 「BUTTON:닫기」처럼 역할과 글자가 맞는 글자가 있는지. 역할이 없으면 글자만 본다. */
    private fun has(elements: List<UiText>, token: String): Boolean {
        val role = token.substringBefore(':', "")
        val text = token.substringAfter(':')
        return elements.any { !it.editable && (role.isEmpty() || it.role == role) && text in it.text }
    }
}

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

internal fun JsonObject.strings(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
