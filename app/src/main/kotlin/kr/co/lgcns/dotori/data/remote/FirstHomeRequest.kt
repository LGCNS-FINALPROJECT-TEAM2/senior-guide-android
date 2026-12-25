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
        scheduleCheck(frame, env, finalCheck = false)
    }

    private fun scheduleCheck(frame: RailFrame, env: RailEnvironment, finalCheck: Boolean) {
        // A new identity also rejects a late callback from the preceding check.
        val candidate = Candidate(frame, env)
        current = candidate
        // On device all six buttons moved at 366 ms, just after the first 350 ms check.
        pending = timer.schedule(if (finalCheck) 150L else 350L) {
            if (current !== candidate || !waiting) return@schedule
            pending = null
            val latest = read()
            val device = environment()
            if (latest !== frame || device != env) {
                invalidate()
                if (latest != null && device != null) ready(latest)
                return@schedule
            }
            if (!finalCheck) {
                scheduleCheck(frame, env, finalCheck = true)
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
