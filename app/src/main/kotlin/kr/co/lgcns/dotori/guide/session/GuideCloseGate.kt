package kr.co.lgcns.dotori.guide.session

/** One gate per guide. Showing the interruption card (503) is never an end request. */
internal class GuideCloseGate {
    enum class Event { INTERRUPTED, CLOSE }

    private var closed = false

    @Synchronized
    fun claim(event: Event, session: String): Boolean {
        if (event != Event.CLOSE || closed || session.isBlank()) return false
        closed = true
        return true
    }
}
