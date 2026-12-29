package kr.co.lgcns.dotori.perception.resolver

import kotlin.math.abs

internal enum class RailRoom { GENERAL, PREMIUM }

/** Evidence used only when the existing card-wide filter finds an unavailable status. */
internal data class RailRoomAvailability(
    val offered: Set<RailRoom> = emptySet(),
    val blocked: Set<RailRoom> = emptySet(),
    val unscopedBlock: Boolean = false,
) {
    val excluded get() = unscopedBlock || blocked.containsAll(RailRoom.entries)
    val available get() = !excluded && offered.any { it !in blocked }

    operator fun plus(other: RailRoomAvailability) =
        RailRoomAvailability(offered + other.offered, blocked + other.blocked, unscopedBlock || other.unscopedBlock)

    companion object {
        private val roomName = Regex("""일반\s*실|특\s*실|우등\s*실""")
        private val serviceCancelled = Regex("""운행\s*불가""")

        fun read(labels: Collection<RailTrainLabel>, price: Regex? = null): RailRoomAvailability {
            val anchors = labels.mapNotNull { (text, box) ->
                roomName.matchEntire(text.trim())?.let { room(it.value) to box }
            }
            val offered = mutableSetOf<RailRoom>()
            val blocked = mutableSetOf<RailRoom>()
            var unscopedBlock = false
            fun record(text: String, room: RailRoom?) {
                if (serviceCancelled.containsMatchIn(text)) unscopedBlock = true
                if (RailChoiceCollector.unavailable.containsMatchIn(text)) {
                    if (room == null) unscopedBlock = true else blocked += room
                }
                if (room != null &&
                    (RailChoiceCollector.trainAvailability.containsMatchIn(text) || price?.containsMatchIn(text) == true)
                ) offered += room
            }
            for ((text, box) in labels) {
                val rooms = roomName.findAll(text).toList()
                if (rooms.isEmpty()) {
                    val aligned = anchors.filter { (_, anchor) ->
                        box.left >= anchor.right &&
                            abs((box.top + box.bottom) - (anchor.top + anchor.bottom)) <= anchor.bottom - anchor.top
                    }.map { it.first }.distinct().singleOrNull()
                    record(text, aligned)
                } else {
                    record(text.substring(0, rooms.first().range.first), null)
                    rooms.forEachIndexed { index, match ->
                        val end = rooms.getOrNull(index + 1)?.range?.first ?: text.length
                        record(text.substring(match.range.last + 1, end), room(match.value))
                    }
                }
            }
            return RailRoomAvailability(offered, blocked, unscopedBlock)
        }

        private fun room(name: String) = if (name.startsWith("일반")) RailRoom.GENERAL else RailRoom.PREMIUM
    }
}
