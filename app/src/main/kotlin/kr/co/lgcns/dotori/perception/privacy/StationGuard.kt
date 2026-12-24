package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.data.route.ScreenEvidence

/** One traversal only. A search field can qualify for a marker, never a button payload. */
internal class StationGuard(private val enabled: Boolean) {
    private val evidence = ScreenEvidence()
    private var heading: String? = null
    private var searchSeen = false
    private var wrappedSearch = false
    private var nearbyTab = false
    private var majorTab = false

    // KorailTalk 7.1.5 exposes a composite EditText without a platform hint.
    // Skip its entire subtree. Only independent station controls can confirm it.
    fun skipWrappedSearch(
        password: Boolean, marked: Boolean, visible: Boolean, focused: Boolean,
        childCount: Int, editText: Boolean, showingHint: Boolean,
        hasHint: () -> Boolean, hasSelection: () -> Boolean,
    ): Boolean {
        if (!enabled || searchSeen || password || marked || !visible || focused ||
            childCount != 2 || !editText || showingHint || hasHint() || hasSelection()) return false
        searchSeen = true
        wrappedSearch = true
        return true
    }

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

    fun acceptLabel(
        label: String, standalone: Boolean, visible: Boolean = true, booking: Boolean = false,
    ): Boolean {
        if (booking && visible && label.trim() == PrivacyGuard.TICKET) return true
        evidence.observe(label)
        if (protectedLabel(label) || evidence.classify().blocked) return false
        if (!enabled || !visible) return true
        when (label.filterNot(Char::isWhitespace)) {
            "가까운역" -> nearbyTab = true
            "주요역" -> majorTab = true
        }
        if (!standalone || !isStationTitle(label)) return true
        val title = label.trim()
        if (heading != null && heading != title) return false
        heading = title
        return true
    }

    /** Reject a matching hint on an unrelated screen, regardless of traversal order. */
    fun finish(): Boolean? = when {
        wrappedSearch && !(nearbyTab && majorTab) -> null
        heading != null -> true
        searchSeen -> null
        else -> false
    }
}
