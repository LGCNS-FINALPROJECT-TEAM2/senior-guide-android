package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.perception.bounds.PixelBox

internal data class RailChoices(
    val trains: List<PixelBox> = emptyList(),
    val unreadTrains: List<PixelBox> = emptyList(),
    val seats: List<PixelBox> = emptyList(),
    val seatSelected: Boolean = false,
    val seatCar: Int? = null,
)

/** Only coordinates and availability evidence leave the guarded traversal. */
internal class RailChoiceCollector {
    private class Evidence(var available: Boolean = false, var blocked: Boolean = false)
    private val trains = linkedMapOf<PixelBox, Evidence>()
    private val seats = linkedMapOf<PixelBox, Evidence>()
    private val seatCars = linkedMapOf<PixelBox, Int>()
    private var seatSelected = false

    fun trainRow(box: PixelBox, list: PixelBox): PixelBox? {
        if (!box.valid || !list.contains(box) ||
            box.right - box.left < (list.right - list.left) * 0.75 ||
            (box.top == list.top && box.bottom == list.bottom)) return null
        trains.getOrPut(box) { Evidence() }
        return box
    }

    fun trainLabel(box: PixelBox, label: String) {
        val known = trains.getValue(box)
        known.available = known.available || trainAvailability.containsMatchIn(label)
        known.blocked = known.blocked || unavailable.containsMatchIn(label)
    }

    fun seat(box: PixelBox, label: String, selected: Boolean) {
        val value = label.trim().removeSuffix(", 버튼")
        val suffix = value.endsWith("선택됨")
        val isSeat = seatName.matches(value.removeSuffix("선택됨").trimEnd(' ', ','))
        val known = seats.getOrPut(box) { Evidence() }
        known.available = known.available || isSeat
        known.blocked = known.blocked || selected || suffix || unavailable.containsMatchIn(value)
        seatSelected = seatSelected || isSeat && (selected || suffix)
        if (isSeat) carNumber.find(value)?.groupValues?.get(1)?.toIntOrNull()?.let { seatCars[box] = it }
    }

    fun finish(viewport: PixelBox, covers: List<PixelBox>): RailChoices {
        fun valid(box: PixelBox) = box.valid && viewport.contains(box) && covers.none { it.overlaps(box) }
        val rows = trains.keys.filter(::valid).withoutOverlap()
        val available = if (seatSelected) emptyList() else seats.keys
            .filter { valid(it) && seats.getValue(it).let { seat -> seat.available && !seat.blocked } }
            .withoutOverlap()
        val cars = available.mapNotNull(seatCars::get).distinct()
        return RailChoices(
            trains = rows.filter { trains.getValue(it).let { row -> row.available && !row.blocked } },
            unreadTrains = rows.filter { trains.getValue(it).let { row -> !row.available && !row.blocked } },
            seats = if (cars.size > 1) emptyList() else available,
            seatSelected = seatSelected,
            seatCar = cars.singleOrNull(),
        )
    }

    private fun List<PixelBox>.withoutOverlap() = filter { box -> none { it != box && it.overlaps(box) } }

    companion object {
        internal val unavailable = Regex("""매\s*진|예약\s*대기|대기\s*신청|(?:예매|선택|예약|운행)\s*불가|(?:잔여\s*석|잔여\s*좌석)\s*[: ]*\s*0(?:\s*석|\b)|마감""")
        private val trainAvailability = Regex("""(?:예매|예약|선택)\s*가능|잔여\s*(?:석|좌석)\s*[: ]*\s*[1-9]\d*(?:\s*석|\b)""")
        private val seatName = Regex("""(?:(?:창측|내측|복도|통로|순방향|역방향|선택 가능)[ ,]+)+(?:\d{1,2}호차[ ,]*)?\d{1,3}[A-F]""")
        private val carNumber = Regex("""(\d{1,2})호차""")
    }
}
