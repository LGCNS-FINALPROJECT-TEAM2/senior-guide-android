package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.privacy.RailFrame

/** Main thread only. A confirmed goal enables one first screen request. */
internal class FirstHomeRequest(
    private val read: () -> RailFrame?,
    private val environment: () -> RailEnvironment?,
    private val timer: RetryTimer,
    private val send: (RailFrame, RailEnvironment) -> Boolean,
) {
    private class Candidate(val frame: RailFrame, val env: RailEnvironment)

    private var waiting = false
    private var current: Candidate? = null
    private var pending: Cancelable? = null

    val isActive: Boolean get() = waiting || current != null

    fun start() {
        reset()
        waiting = true
        checkCurrent()
    }

    fun checkCurrent(): Boolean {
        if (waiting) {
            val frame = read()
            if (frame == null) invalidate() else ready(frame)
        }
        return current != null
    }

    fun ready(frame: RailFrame) {
        if (!waiting) return
        val env = environment() ?: return invalidate()
        if (current?.frame === frame && current?.env == env) return
        invalidate()
        val candidate = Candidate(frame, env)
        current = candidate
        // A launch animation can move all six valid buttons again over 200 ms later.
        pending = timer.schedule(350L) {
            if (current !== candidate || !waiting) return@schedule
            pending = null
            val latest = read()
            val device = environment()
            if (latest !== frame || device != env) {
                invalidate()
                if (latest != null && device != null) ready(latest)
                return@schedule
            }
            waiting = false
            if (!send(frame, env)) invalidate()
        }
    }

    fun unchanged(window: Int): Boolean {
        val previous = current ?: return false
        // The tracker keeps identity only for a continuously valid, freshly rechecked home.
        return window >= 0 && previous.frame.window == window && read() === previous.frame &&
            environment() == previous.env
    }

    fun invalidate() {
        if (current != null) waiting = true
        current = null
        pending?.cancel()
        pending = null
    }

    fun reset() {
        invalidate()
        waiting = false
    }
}
