package kr.co.lgcns.dotori.perception.resolver

import kr.co.lgcns.dotori.perception.bounds.PixelBox

@ConsistentCopyVisibility
internal data class RailTrainRoute private constructor(val departure: String, val arrival: String) {
    companion object {
        fun from(departure: String?, arrival: String?): RailTrainRoute? {
            return RailTrainRoute(stationName(departure) ?: return null, stationName(arrival) ?: return null)
        }
    }
}

internal data class RailTrainLabel(val text: String, val bounds: PixelBox)

/** Evidence from one card. Conflicting or missing station labels cannot confirm a match. */
internal data class RailTrainStops(
    val departures: Set<String> = emptySet(),
    val arrivals: Set<String> = emptySet(),
) {
    operator fun plus(other: RailTrainStops) =
        RailTrainStops(departures + other.departures, arrivals + other.arrivals)

    fun agreesWith(route: RailTrainRoute) =
        departures.all { it == route.departure } && arrivals.all { it == route.arrival }

    fun matches(route: RailTrainRoute) = departures.isNotEmpty() && arrivals.isNotEmpty() && agreesWith(route)

    companion object {
        private val prefixStop = Regex("""(?:^|[,;\n])\s*(출발|도착)(?:역)?[ \t,:：]+([가-힣]{1,12})\s*(?=[,;\n]|$)""")
        private val suffixStop = Regex("""(?:^|[,;\n])\s*([가-힣]{1,12})[ \t]+(출발|도착)(?:역)?\s*(?=[,;\n]|$)""")
        private val arrowPair = Regex("""\s*([가-힣]{1,12})\s*(?:→|➜|->)\s*([가-힣]{1,12})\s*""")
        val clock = Regex("""(?:[01]?\d|2[0-3]):[0-5]\d""")

        fun read(labels: Collection<RailTrainLabel>, descriptions: List<String> = emptyList()): RailTrainStops {
            val departures = mutableSetOf<String>()
            val arrivals = mutableSetOf<String>()
            fun record(role: String, value: String) {
                val station = stationName(value) ?: return
                if (role == "출발") departures += station else arrivals += station
            }
            for (text in labels.map { it.text } + descriptions) {
                arrowPair.matchEntire(text)?.let { pair ->
                    stationName(pair.groupValues[1])?.let(departures::add)
                    stationName(pair.groupValues[2])?.let(arrivals::add)
                }
                prefixStop.findAll(text).forEach {
                    val (role, name) = it.destructured
                    record(role, name)
                }
                suffixStop.findAll(text).forEach {
                    val (name, role) = it.destructured
                    record(role, name)
                }
            }
            val times = labels.filter { clock.matches(it.text.trim()) }.map { it.bounds }.distinct().sortedBy { it.left }
            if (times.size == 2) {
                val (first, second) = times
                if (first.right <= second.left && first.top < second.bottom && second.top < first.bottom) {
                    departures += stationsUnder(first, labels)
                    arrivals += stationsUnder(second, labels)
                }
            }
            return RailTrainStops(departures, arrivals)
        }

        private fun stationsUnder(time: PixelBox, labels: Collection<RailTrainLabel>): Set<String> {
            val height = time.bottom - time.top
            return labels.mapNotNull { (text, box) ->
                if (box.left !in (time.left - height / 2) until time.right ||
                    box.top !in (time.bottom - height / 3)..(time.bottom + height)) return@mapNotNull null
                val label = text.trim()
                if (stationText.matches(label)) stationName(label) else null
            }.toSet()
        }
    }
}

private val stationText = Regex("[가-힣]{1,12}")
private val nonStationLabels = setOf("출발", "도착", "출발역", "도착역", "일반실", "특실", "매진", "좌석", "입석", "소요")

private fun stationName(value: String?): String? {
    val name = value?.trim()?.removeSuffix(", 버튼")?.filterNot(Char::isWhitespace) ?: return null
    if (!stationText.matches(name) || name in nonStationLabels) return null
    return if (name.length > 2) name.removeSuffix("역") else name
}
