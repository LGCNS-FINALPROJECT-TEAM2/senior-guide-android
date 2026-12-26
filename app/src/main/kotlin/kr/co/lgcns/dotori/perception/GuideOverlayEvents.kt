package kr.co.lgcns.dotori.perception

/** Only keep IDs for the three known presentation windows, never arbitrary window titles. */
internal class GuideOverlayEvents {
    private val windows = mutableMapOf<String, Pair<Int, Int>>()

    fun clear() = windows.clear()

    // Removed windows no longer appear in the system snapshot. Consume a known ID only once.
    fun matches(id: Int, rail: Int, title: CharSequence?, missing: Boolean, removed: Boolean): Boolean {
        if (id < 0 || id == rail) return false
        val known = windows.entries.firstOrNull { it.value.second == id }
        val prior = known?.let { windows.remove(it.key) }
        if (removed) return missing && prior?.first == rail
        if (missing) return false
        val name = title?.toString() ?: return false
        if (name !in setOf("DotoriToriButton", "DotoriHighlight", "DotoriBubble", "DotoriBooking", "DotoriMenu")) return false
        windows[name] = rail to id
        return true
    }
}
