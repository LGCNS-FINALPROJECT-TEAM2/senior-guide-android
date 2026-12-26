package kr.co.lgcns.dotori.guide.engine

import kr.co.lgcns.dotori.data.route.string
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.LocalLabel
import kotlinx.serialization.json.JsonObject

internal fun RailTargets.selection(selector: JsonObject, slots: Map<String, String>): PixelBox? {
    if (selector.string("role") != "BUTTON" || scrolling) return null
    fun expand(value: String): String? = if (value.startsWith("{"))
        slots[value.removeSurrounding("{", "}")]?.takeIf { it.isNotBlank() } else value
    val exact = selector.string("text")?.let { expand(it) ?: return null }
    val part = selector.string("text_has")?.let { expand(it) ?: return null }
    val exclude = selector.string("text_not_has")
    if (exact.isNullOrBlank() && part.isNullOrBlank()) return null
    val matches = labels.filter { (text, box) ->
        box != null && box.valid && viewport.contains(box) && covers.none(box::overlaps) &&
            (exact == null || text == exact) && (part == null || part in text) &&
            (exclude == null || exclude !in text)
    }
    return uniqueButton(matches)
}

// Multiple labels may describe one clickable parent. Equal rectangles alone are insufficient.
internal fun RailTargets.uniqueButton(matches: List<LocalLabel>): PixelBox? {
    val box = matches.mapNotNull { it.button }.distinct().singleOrNull() ?: return null
    if (!box.valid || !viewport.contains(box) || covers.any(box::overlaps)) return null
    return box.takeIf { labels.filter { it.button == box }.map { it.owner }.distinct().size == 1 }
}
