package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.perception.parser.RailScreen

/** Keep only the guide and window identity, never the obscured home frame. */
internal class ShadeRefresh {
    private var owner: Any? = null
    private var home: Int? = null
    private var expanded = false
    private var returning = false
    private var waitingForChange = false

    fun clear() {
        owner = null
        home = null
        expanded = false
        returning = false
        waitingForChange = false
    }

    fun systemUi(guide: Any?, homeWindow: Int?, activePanel: Boolean) {
        if (owner !== guide) clear()
        if (guide == null) return
        if (homeWindow != null && homeWindow >= 0) {
            clear()
            owner = guide
            home = homeWindow
            // A floating window may disappear without a rail state-change event.
            returning = true
        }
        if (owner != null && activePanel) {
            expanded = true
            returning = false
            waitingForChange = false
        } else if (waitingForChange) {
            waitingForChange = false
            returning = true
        }
    }

    // A non-focusable volume window can still cover the home when the first timer fires.
    // Keep no frame and post no timer. Only a later window event can trigger a fresh check.
    fun afterRead(guide: Any?, window: Int, screen: RailScreen) {
        if (guide == null || screen != RailScreen.NONE) return
        owner = guide
        home = window
        waitingForChange = true
    }

    fun windowChanged(
        guide: Any?, homeWindow: Int?, id: Int,
        added: Boolean = false, boundsChanged: Boolean = false, removed: Boolean = false,
    ) {
        if (guide == null || owner !== guide) clear()
        if (id < 0) return
        if (id == (homeWindow ?: home)) {
            if (removed) clear()
            return
        }
        if (added || boundsChanged || removed) systemUi(guide, homeWindow, activePanel = false)
    }

    fun railResumed(guide: Any?, window: Int) {
        if (guide == null || owner !== guide || !expanded || window != home) {
            clear()
            return
        }
        returning = true
    }

    fun pending(guide: Any?) = returning && guide != null && guide === owner

    fun takeWindow(guide: Any?, screen: RailScreen, unlocked: Boolean, activeApp: () -> Int?): Int? {
        val expected = home.takeIf { pending(guide) }
        clear()
        if (expected == null || screen != RailScreen.NONE || !unlocked) return null
        return expected.takeIf { activeApp() == it }
    }
}
