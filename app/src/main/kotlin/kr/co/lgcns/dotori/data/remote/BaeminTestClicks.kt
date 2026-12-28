package kr.co.lgcns.dotori.data.remote

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader

/** One active, submitted screen. Only an opted-in test session owns this recorder. */
internal class BaeminTestClicks(private val write: (String) -> Unit) {
    internal class Screen(val source: MaplessScreen) {
        var received = false
        var traceId: String? = null
        var changed = false
    }

    private var current: Screen? = null

    fun submitted(screen: MaplessScreen): Screen? {
        current = screen.takeIf { it.packageName == SafeBaeminReader.BAEMIN }?.let(::Screen)
        return current
    }

    fun response(screen: Screen?, traceId: String?) {
        if (screen == null || screen !== current || screen.received) return
        screen.received = true
        screen.traceId = traceId?.takeIf { TRACE_ID.matches(it) }
    }

    fun tracks(window: Int) = current?.source?.window == window

    fun contentChanged(window: Int) {
        current?.takeIf { it.source.window == window }?.changed = true
    }

    fun activeWindowChanged(window: Int?) {
        if (current?.source?.window != window) clear()
    }

    fun clear() { current = null }

    fun clicked(window: Int, clickedAt: Instant, source: PixelBox?, clickableParent: PixelBox?) {
        val screen = current?.takeIf { it.source.window == window } ?: return
        clear()
        val idx = if (screen.changed) null else screen.source.clickedButton(source, clickableParent)
        write(buildJsonObject {
            put("time", CLICK_TIME.format(clickedAt))
            put("trace_id", screen.traceId?.let(::JsonPrimitive) ?: JsonNull)
            put("app", screen.source.packageName)
            put("tapped_idx", idx?.let(::JsonPrimitive) ?: JsonPrimitive("UNKNOWN"))
        }.toString())
    }

    private companion object {
        val CLICK_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT)
            .withZone(ZoneId.of("Asia/Seoul"))
        // Server trace identifiers are hex or UUID. Drop malformed header values from logs.
        val TRACE_ID = Regex("[0-9a-fA-F]{16}|[0-9a-fA-F]{32}|[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
    }
}
