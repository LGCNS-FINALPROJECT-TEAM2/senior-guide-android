package kr.co.lgcns.dotori.data.remote

import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.*

// Match the operations server's numeric prefix and reject control characters in suffixes.
private val versionFormat = Regex("""([0-9]{1,9}([.][0-9]{1,9}){0,7})([^0-9.\p{Cntrl}]\P{Cntrl}*)?""")
internal fun numericVersion(value: String) = value.length in 1..120 && versionFormat.matches(value)
private fun parts(version: String) = requireNotNull(versionFormat.matchEntire(version))
    .groupValues[1].split('.')

private fun compareVersions(a: String, b: String): Int {
    require(numericVersion(a) && numericVersion(b))
    val left = parts(a)
    val right = parts(b)
    repeat(maxOf(left.size, right.size)) { i ->
        val x = left.getOrNull(i)?.trimStart('0').orEmpty()
        val y = right.getOrNull(i)?.trimStart('0').orEmpty()
        if (x.length != y.length) return x.length.compareTo(y.length)
        if (x != y) return x.compareTo(y)
    }
    return 0
}

private fun JsonObject.field(key: String) = requireNotNull(this[key])
private fun JsonElement.text() = jsonPrimitive.run {
    require(isString && content.isNotBlank())
    content
}
private fun JsonObject.text(key: String) = field(key).text()
private fun JsonObject.revision() = field("map_version").jsonPrimitive.run {
    require(!isString)
    requireNotNull(content.toLongOrNull()).also { require(it > 0) }
}

private fun JsonObject.supports(version: String): Boolean {
    val lower = text("from")
    val upper = get("to")?.takeUnless { it is JsonNull }?.text()
    return compareVersions(version, lower) >= 0 && (upper == null || compareVersions(version, upper) <= 0)
}

internal data class MapIndex(val revision: Long, val range: JsonObject? = null)

internal fun indexRevision(raw: String, version: String): MapIndex? {
    val apps = Json.parseToJsonElement(raw).jsonObject.field("apps").jsonArray
    val rail = apps.singleOrNull { it.jsonObject.text("package") == RAIL_PACKAGE }?.jsonObject ?: return null
    require(rail.text("category") == "TRAVEL_AND_LOCAL")
    if (rail.field("map_version") is JsonNull) return null
    val range = rail["app_version_range"]?.takeUnless { it is JsonNull }?.jsonObject
    if (range != null && !range.supports(version)) return null
    return MapIndex(rail.revision(), range)
}

internal fun verifyMap(raw: String, version: String, expected: MapIndex): MapResult {
    val map = Json.parseToJsonElement(raw).jsonObject
    require(map.text("schema_version") == "c3/0.4.0" && map.text("package") == RAIL_PACKAGE)
    if (map.revision() != expected.revision) return MapResult.Failure.WRONG_REVISION
    if ("category" in map) require(map.text("category") == "TRAVEL_AND_LOCAL")
    val range = map.field("app_version_range").jsonObject
    if (!range.supports(version)) return MapResult.Failure.UNSUPPORTED
    expected.range?.let {
        require(it.text("from") == range.text("from") && (it["to"] ?: JsonNull) == (range["to"] ?: JsonNull))
    }
    try {
        OffsetDateTime.parse(map.text("published_at"))
    } catch (e: DateTimeParseException) {
        throw IllegalArgumentException("Invalid publication date")
    }
    val defaults = map.field("match_defaults").jsonObject
    for (key in listOf("min_overlap", "min_margin")) {
        val value = defaults.field(key).jsonPrimitive
        if (key == "min_margin" && value is JsonNull) continue
        require(!value.isString && requireNotNull(value.doubleOrNull) in 0.0..1.0)
    }
    validateRoutes(map)
    return MapResult.Match(RAIL_PACKAGE, version, expected.revision,
        map.field("screens").jsonArray.size, map.field("edges").jsonArray.size)
}

// Check identifiers and references before reporting a match. No route is executed here.
private fun validateRoutes(map: JsonObject) {
    val screens = map.field("screens").jsonArray
    val keys = screens.map { item ->
        val screen = item.jsonObject
        screen.text("name")
        val match = screen.field("match").jsonObject
        require(listOf("required_text", "tokens", "title", "max_elements").any { it in match })
        val risk = screen.text("risk")
        require(risk in setOf("NONE", "CONFIRM", "WAIT", "STOP"))
        if (risk == "WAIT") require(screen.text("sensitive_kind") in
            setOf("PAYMENT", "TRANSFER", "AUTH", "LOGIN", "SIGNUP"))
        else require("sensitive_kind" !in screen)
        screen.text("key")
    }.toSet()
    require(keys.isNotEmpty() && keys.size == screens.size)
    val features = map.field("features").jsonArray
    require(features.isNotEmpty())
    for (entry in features) {
        val feature = entry.jsonObject
        feature.text("key")
        feature.text("name")
        val route = feature.field("route").jsonArray
        require(route.isNotEmpty() && route.all { it.text() in keys })
        val done = feature.field("done").jsonObject
        require(done.text("screen") in keys)
        done["after"]?.let { require(it.text() in keys) }
    }
    val ids = mutableSetOf<String>()
    for (entry in map.field("edges").jsonArray) {
        val edge = entry.jsonObject
        require(ids.add(edge.text("id")))
        require(edge.text("from") in keys && edge.text("to") in keys)
        require(edge.text("status") in setOf("ACTIVE", "STALE"))
        require(edge.text("source") in setOf("manual", "crowd", "ai"))
        require(edge.field("say").jsonPrimitive.isString)
        when (edge.text("action")) {
            "TAP" -> {
                val selector = edge.field("selector").jsonObject
                require("text" in selector || "text_has" in selector || ("role" in selector && "pick" in selector))
            }
            "SCROLL" -> require(edge.text("scroll") in setOf("NEXT", "PREV"))
            "WAIT", "PICK_BY_USER" -> Unit
            else -> throw IllegalArgumentException("Unknown map action")
        }
    }
}
