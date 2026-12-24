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

// APP-11-03: the key is mandatory, but a null classification is not an unsupported app.
private val categories = setOf("COMMUNICATION", "TRAVEL_AND_LOCAL", "FOOD_AND_DRINK")
private fun JsonObject.validateCategory() {
    val value = field("category")
    require(value is JsonNull || value.text() in categories)
}

private fun JsonObject.revision() = field("map_version").jsonPrimitive.run {
    require(!isString)
    requireNotNull(content.toLongOrNull()).also { require(it > 0) }
}

private fun JsonObject.only(vararg names: String) = require(keys.all { it in names })
private fun JsonElement.stringValue() = jsonPrimitive.run { require(isString); content }
private fun JsonElement.flag() = jsonPrimitive.run { require(!isString); requireNotNull(booleanOrNull) }
private fun JsonElement.strings(pattern: Regex? = null) {
    for (item in jsonArray) {
        val value = item.stringValue()
        if (pattern != null) require(pattern.matches(value))
    }
}

private fun JsonObject.supports(version: String, partial: Boolean = false): Boolean {
    if (!partial) only("from", "to")
    val lower = if (partial) get("from")?.text() else text("from")
    val upper = get("to")?.takeUnless { it is JsonNull }?.text()
    return (lower == null || compareVersions(version, lower) >= 0) &&
        (upper == null || compareVersions(version, upper) <= 0)
}

internal data class MapIndex(val revision: Long, val range: JsonObject? = null)

internal fun indexRevision(raw: String, version: String): MapIndex? {
    val apps = Json.parseToJsonElement(raw).jsonObject.field("apps").jsonArray
    val entries = apps.map { it.jsonObject }
    for (app in entries) {
        app.text("package")
        app["name"]?.stringValue()
        app.validateCategory()
        if (app.field("map_version") !is JsonNull) app.revision()
        app["app_version_range"]?.takeUnless { it is JsonNull }?.jsonObject?.let { range ->
            range["from"]?.stringValue()
            range["to"]?.takeUnless { it is JsonNull }?.stringValue()
        }
    }
    val rail = entries.singleOrNull { it.text("package") == RAIL_PACKAGE } ?: return null
    if (rail.field("map_version") is JsonNull) return null
    val range = rail["app_version_range"]?.takeUnless { it is JsonNull }?.jsonObject
    if (range != null && !range.supports(version, partial = true)) return null
    return MapIndex(rail.revision(), range)
}

internal fun verifyMap(raw: String, version: String, expected: MapIndex): MapResult {
    val map = Json.parseToJsonElement(raw).jsonObject
    map.only("schema_version", "package", "category", "map_version", "published_at", "app_version_range",
        "match_defaults", "features", "screens", "edges", "risk_rules")
    require(map.text("schema_version") == "c3/0.4.0" && map.text("package") == RAIL_PACKAGE)
    if (map.revision() != expected.revision) return MapResult.Failure.WRONG_REVISION
    map.validateCategory()
    val range = map.field("app_version_range").jsonObject
    if (!range.supports(version)) return MapResult.Failure.UNSUPPORTED
    expected.range?.let {
        if ("from" in it) require(it["from"] == range["from"])
        if ("to" in it) require(it["to"] == (range["to"] ?: JsonNull))
    }
    try {
        OffsetDateTime.parse(map.text("published_at"))
    } catch (e: DateTimeParseException) {
        throw IllegalArgumentException("Invalid publication date")
    }
    val defaults = map.field("match_defaults").jsonObject
    defaults.only("min_overlap", "min_margin")
    for (key in listOf("min_overlap", "min_margin")) {
        val value = defaults.field(key).jsonPrimitive
        if (key == "min_margin" && value is JsonNull) continue
        require(!value.isString && requireNotNull(value.doubleOrNull) in 0.0..1.0)
    }
    map["risk_rules"]?.jsonArray?.forEach {
        val rule = it.jsonObject
        rule.only("text_has", "note")
        rule["note"]?.stringValue()
        val terms = rule.field("text_has").jsonArray
        require(terms.isNotEmpty())
        terms.strings()
    }
    validateRoutes(map, version)
    return MapResult.Match(RAIL_PACKAGE, version, expected.revision,
        map.field("screens").jsonArray.size, map.field("edges").jsonArray.size)
}

// Check identifiers and references before reporting a match. No route is executed here.
private val screenKey = Regex("[A-Z][A-Z0-9_]*")
private val featureKey = Regex("[a-z][a-z0-9_]*")
private val edgeId = Regex("[a-z0-9_-]+")
private val token = Regex("[A-Z]+:.+")

private fun validateMatch(match: JsonObject) {
    match.only("required_text", "tokens", "title", "activity", "min_elements", "max_elements")
    require(listOf("required_text", "tokens", "title", "max_elements").any { it in match })
    match["required_text"]?.strings()
    match["tokens"]?.strings(token)
    for (field in listOf("title", "activity")) match[field]?.takeUnless { it is JsonNull }?.stringValue()
    fun count(key: String) = match[key]?.jsonPrimitive?.run {
        require(!isString)
        requireNotNull(longOrNull).also { require(it >= 0) }
    }
    val min = count("min_elements") ?: 0
    count("max_elements")?.let { require(it >= min) }
}

private fun validateSelector(selector: JsonObject) {
    selector.only("role", "text", "text_has", "text_not_has", "region", "screen_has", "pick", "near_text")
    require("text" in selector || "text_has" in selector || ("role" in selector && "pick" in selector))
    for (key in listOf("text", "text_has", "text_not_has", "near_text")) selector[key]?.stringValue()
    selector["screen_has"]?.strings()
    selector["region"]?.let { require(it.text() in setOf("top", "main", "bottom", "sheet", "dialog")) }
    selector["role"]?.let { require(it.text() in setOf("BUTTON", "TEXT", "INPUT", "TAB", "IMAGE", "OTHER")) }
    selector["pick"]?.let { require(it.text() in setOf("only", "first_from_top", "nearest_to_text")) }
}

private fun validateRoutes(map: JsonObject, version: String) {
    val screens = map.field("screens").jsonArray
    val byKey = screens.associate { item ->
        val screen = item.jsonObject
        screen.only("key", "name", "match", "risk", "sensitive_kind", "valid")
        screen.text("name")
        validateMatch(screen.field("match").jsonObject)
        screen["valid"]?.let { require(it.jsonObject.supports(version)) }
        val risk = screen.text("risk")
        require(risk in setOf("NONE", "CONFIRM", "WAIT", "STOP"))
        if (risk == "WAIT") require(screen.text("sensitive_kind") in
            setOf("PAYMENT", "TRANSFER", "AUTH", "LOGIN", "SIGNUP"))
        else require("sensitive_kind" !in screen)
        screen.text("key").also { require(screenKey.matches(it)) } to screen
    }
    val keys = byKey.keys
    require(keys.isNotEmpty() && keys.size == screens.size)
    val features = map.field("features").jsonArray
    require(features.isNotEmpty())
    val featureKeys = mutableSetOf<String>()
    for (entry in features) {
        val feature = entry.jsonObject
        feature.only("key", "name", "slots", "route", "done")
        val key = feature.text("key")
        require(featureKey.matches(key) && featureKeys.add(key))
        feature["slots"]?.strings(featureKey)
        feature.text("name")
        val route = feature.field("route").jsonArray
        require(route.isNotEmpty() && route.all { it.text() in keys })
        val done = feature.field("done").jsonObject
        done.only("screen", "after")
        require(done.text("screen") in keys)
        done["after"]?.let { require(it.text() in keys) }
    }
    val ids = mutableSetOf<String>()
    for (entry in map.field("edges").jsonArray) {
        val edge = entry.jsonObject
        edge.only("id", "feature", "from", "to", "action", "selector", "scroll", "repeat_until",
            "say", "confirm", "important", "valid", "status", "source")
        val id = edge.text("id")
        require(edgeId.matches(id) && ids.add(id))
        val from = requireNotNull(byKey[edge.text("from")])
        val to = requireNotNull(byKey[edge.text("to")])
        edge["feature"]?.let { require(it.text() in featureKeys) }
        edge["valid"]?.let { require(it.jsonObject.supports(version)) }
        edge["repeat_until"]?.stringValue()
        edge["selector"]?.let { validateSelector(it.jsonObject) }
        edge["scroll"]?.let { require(it.text() in setOf("NEXT", "PREV")) }
        val confirm = edge["confirm"]?.flag() ?: false
        val important = edge["important"]?.flag() ?: true
        require(!confirm || important)
        require(edge.text("status") in setOf("ACTIVE", "STALE"))
        require(edge.text("source") in setOf("manual", "crowd", "ai"))
        require(edge.field("say").jsonPrimitive.isString)
        when (edge.text("action")) {
            "TAP" -> {
                require("selector" in edge)
                if (from.text("risk") == "CONFIRM" ||
                    to["sensitive_kind"]?.text() in setOf("PAYMENT", "TRANSFER")) require(confirm)
            }
            "SCROLL" -> require("scroll" in edge)
            "WAIT", "PICK_BY_USER" -> Unit
            else -> throw IllegalArgumentException("Unknown map action")
        }
    }
}
