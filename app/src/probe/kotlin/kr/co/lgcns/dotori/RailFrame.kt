package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kr.co.lgcns.dotori.perception.privacy.PayloadValidator
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.resolver.RailTargets

internal typealias RailFrame = kr.co.lgcns.dotori.perception.privacy.RailFrame
internal typealias RailControl = kr.co.lgcns.dotori.perception.privacy.RailControl
internal fun protectedLabel(label: String) = kr.co.lgcns.dotori.perception.privacy.protectedLabel(label)

// P1 only accepts a button from the actual sent frame, never a child text index.
internal fun RailTargets.probePosition(sent: RailFrame, idx: Int): Position {
    val control = sent.buttons.keys.singleOrNull { it.idx == idx } ?: return Position.Hold.MISSING
    val result = resolve(control, sent.window)
    if (result is Position.Highlight && result.bounds.pixels() != sent.buttons[control])
        return Position.Hold.STALE
    return result
}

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
