package kr.co.lgcns.dotori.perception.scroll

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import kr.co.lgcns.dotori.perception.bounds.PixelBox

/** Local comparison only. Neither labels nor keys enter the request. */
internal class RailItemKeys {
    private val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
    private val digest = MessageDigest.getInstance("SHA-256")

    fun key(value: String): Long {
        digest.update(salt)
        return ByteBuffer.wrap(digest.digest(value.toByteArray())).long
    }
}

/** One guarded traversal. Positions on screen and traversal ordinals are not item identities. */
internal class VisibleRailList(private val keys: RailItemKeys) {
    private data class Item(val list: Int, val box: PixelBox, val key: Long, val kind: String?)
    private val items = mutableListOf<Item>()
    private val markers = mutableSetOf<String>()

    fun label(raw: String) {
        val text = raw.trim().removeSuffix(", 버튼")
        if (text in known) markers += text
    }

    // Collection indexes also identify train cards whose accessible text is empty.
    fun index(list: Int, box: PixelBox, row: Int, column: Int) {
        if (box.valid && row >= 0 && column >= 0)
            items += Item(list, box, keys.key("index:$row:$column"), null)
    }

    fun entry(list: Int, box: PixelBox, raw: String) {
        if (!box.valid || raw.length > 100) return
        val value = raw.trim().removeSuffix(", 버튼")
        val kind = when {
            train.matches(value) -> "TRAIN"
            seat.matches(value) -> "SEAT"
            station.matches(value) && value !in known -> "STATION"
            else -> return
        }
        items += Item(list, box, keys.key(value), kind)
    }

    fun finish(window: Int, viewport: PixelBox, covers: List<PixelBox>, station: Boolean): ScrollFrame? {
        if (window < 0 || !viewport.valid || "바로 예매" in markers) return null
        val screens = buildList {
            if (station) addAll(markers.filter { it == "출발역 선택" || it == "도착역 선택" })
            if ("조회옵션" in markers && "새로고침" in markers) add("TRAIN")
            if ("좌석 선택" in markers && "예매" in markers) add("SEAT")
        }
        val screen = screens.singleOrNull() ?: return null
        val kind = if (station) "STATION" else screen
        val visible = items.filter { (it.kind == null || it.kind == kind) && viewport.contains(it.box) }
        if (visible.isEmpty() || visible.map { it.list }.distinct().size != 1 ||
            visible.any { item -> covers.any { it.overlaps(item.box) } }) return null
        return ScrollFrame(window, screen, visible.map { it.key })
    }

    companion object {
        private val known = setOf("출발역 선택", "도착역 선택", "조회옵션", "새로고침", "좌석 선택", "예매", "바로 예매")
        private val station = Regex("""[가-힣]{1,12}(?:\([가-힣]+\))?""")
        private val train = Regex("""(?:KTX|ITX|SRT|무궁화호|새마을호)[-가-힣A-Za-z ]*\d{1,5}호?""")
        private val seat = Regex("""(?:\d{1,2}호차[ ,]*)?\d{1,3}[A-F]""")
    }
}
