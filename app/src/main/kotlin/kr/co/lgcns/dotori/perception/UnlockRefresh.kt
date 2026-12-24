package kr.co.lgcns.dotori.perception

import kr.co.lgcns.dotori.perception.parser.RailScreen

/** One opportunity per screen-off cycle. Never keep a previous window or its buttons. */
internal class UnlockRefresh {
    private var owner: Any? = null

    fun screenOff(guide: Any?) {
        owner = guide
    }

    fun awaiting(guide: Any?): Boolean = guide != null && guide === owner

    fun takeWindow(guide: Any?, screen: RailScreen, unlocked: Boolean, currentWindow: () -> Int?): Int? {
        if (!unlocked || !awaiting(guide)) return null
        owner = null
        if (screen != RailScreen.NONE) return null
        return currentWindow()?.takeIf { it >= 0 }
    }
}
