package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.perception.parser.RailScreen

/** Keep only the guide and window identity, never the obscured home frame. */
internal class ShadeRefresh {
    private var owner: Any? = null
    private var home: Int? = null
    private var expanded = false
    private var returning = false

    fun clear() {
        owner = null
        home = null
        expanded = false
        returning = false
    }

    fun systemUi(guide: Any?, homeWindow: Int?, activePanel: Boolean) {
        if (owner !== guide) clear()
        if (guide == null) return
        if (homeWindow != null && homeWindow >= 0) {
            clear()
            owner = guide
            home = homeWindow
        }
        if (owner != null && activePanel) {
            expanded = true
            returning = false
        }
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
