package kr.co.lgcns.dotori

/** Only the caller owns the payload. The runtime never retains speech, credentials or screen data. */
internal enum class GuideSource { HOME, VOICE, TORI, PROBE }

internal class GuideRuntime {
    private var current: Any? = null

    /** A rejected duplicate never reaches the engine. Completion belongs to this invocation only. */
    fun dispatch(source: GuideSource, receive: (GuideSource, () -> Unit) -> Unit): Boolean {
        val ticket = Any()
        synchronized(this) {
            if (current != null) return false
            current = ticket
        }
        val finish = {
            synchronized(this) {
                if (current === ticket) current = null
            }
        }
        try {
            receive(source, finish)
        } catch (error: Throwable) {
            finish()
            throw error
        }
        return true
    }
}
