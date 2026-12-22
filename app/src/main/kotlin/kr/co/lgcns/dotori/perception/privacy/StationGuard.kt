package kr.co.lgcns.dotori.perception.privacy

/** One traversal only. A search field can qualify for a marker, never a button payload. */
internal class StationGuard(private val enabled: Boolean) {
    private var heading: String? = null
    private var searchSeen = false

    // The caller supplies only the placeholder, never the editable value.
    fun skipSearch(
        password: Boolean, marked: Boolean, leaf: Boolean, visible: Boolean,
        focused: Boolean, showingHint: Boolean, hint: () -> CharSequence?,
    ): Boolean {
        if (!enabled || searchSeen || password || marked || !leaf || !visible || focused || !showingHint ||
            hint()?.toString() != "역 이름 또는 초성 입력") return false
        searchSeen = true
        return true
    }

    fun acceptLabel(label: String, standalone: Boolean): Boolean {
        if (protectedLabel(label)) return false
        if (!enabled || !standalone || !isStationTitle(label)) return true
        val title = label.trim()
        if (heading != null && heading != title) return false
        heading = title
        return true
    }

    /** Reject a matching hint on an unrelated screen, regardless of traversal order. */
    fun finish(): Boolean? = when {
        heading != null -> true
        searchSeen -> null
        else -> false
    }
}
