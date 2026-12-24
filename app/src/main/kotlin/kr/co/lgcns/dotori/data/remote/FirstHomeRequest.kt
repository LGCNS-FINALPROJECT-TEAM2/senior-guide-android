package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.perception.privacy.RailFrame

/** Main thread only. A confirmed goal, not a Tori tap, enables the first screen request. */
internal class FirstHomeRequest(
    private val read: () -> RailFrame?,
    private val environment: () -> RailEnvironment?,
    private val send: (RailFrame, RailEnvironment) -> Boolean,
) {
    private var waiting = false
    private var sent: RailFrame? = null
    private var sentEnvironment: RailEnvironment? = null

    fun start() {
        reset()
        waiting = true
        checkCurrent()
    }

    fun checkCurrent() {
        if (waiting) read()?.let(::ready)
    }

    fun ready(frame: RailFrame) {
        if (!waiting) return
        val env = environment() ?: return
        // Claim before dispatch; a late accessibility callback must not send a second snapshot.
        waiting = false
        sent = frame
        sentEnvironment = env
        if (!send(frame, env)) invalidate()
    }

    fun unchanged(window: Int): Boolean {
        val previous = sent ?: return false
        // The tracker keeps identity only for a continuously valid, freshly rechecked home.
        return window >= 0 && previous.window == window && read() === previous &&
            environment() == sentEnvironment
    }

    fun invalidate() {
        if (sent != null) waiting = true
        sent = null
        sentEnvironment = null
    }

    fun reset() {
        invalidate()
        waiting = false
    }
}
