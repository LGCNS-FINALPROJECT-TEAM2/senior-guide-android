package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kr.co.lgcns.dotori.perception.privacy.PayloadValidator

internal typealias RailFrame = kr.co.lgcns.dotori.perception.privacy.RailFrame
internal typealias RailControl = kr.co.lgcns.dotori.perception.privacy.RailControl
internal fun protectedLabel(label: String) = kr.co.lgcns.dotori.perception.privacy.protectedLabel(label)

// The deployed P1 contract has clickable buttons only. Parent links stay local.
internal fun RailFrame.payload(version: String, code: Long) = JsonObject().apply {
    add("app", JsonObject().apply {
        addProperty("package", RAIL)
        addProperty("versionName", version)
        addProperty("versionCode", code)
    })
    val safe = PayloadValidator.screen(this@payload, PayloadValidator.Contract.BUTTONS_ONLY)
    add("screen", JsonParser.parseString(safe.toString()))
}
