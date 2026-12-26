package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.engine.ContinuousGuide
import kr.co.lgcns.dotori.guide.engine.ScrollRequest
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.RailFrame
import kr.co.lgcns.dotori.perception.privacy.homeFrame
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.guidePosition
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.scroll.*

internal enum class RailScreen { NONE, HOME, STATION }

/** Main thread only. A window ID can survive navigation, so invalidate before scheduling a read. */
internal class RailScreenTracker(
    private val active: () -> Boolean,
    private val read: () -> RailTargets?,
    private val timer: RetryTimer = RetryTimer { _, _ -> error("No refresh timer installed") },
    private val publish: (RailScreen) -> Unit,
) {
    var onStable: (RailTargets?) -> Unit = {}
    var onMoving: (Boolean) -> Unit = {}

    private var current: RailFrame? = null
    private var railWindow: Int? = null
    private var generation = 0L
    private var dismiss: (() -> Unit)? = null
    private class Binding(
        val target: C1Target, val show: (Position.Highlight) -> Unit, val hide: () -> Unit,
    )
    private var binding: Binding? = null
    private var restore: Binding? = null
    private var waiting = false
    private var normalRead: Cancelable? = null
    private var serverResult: ((ScrollOutcome) -> Unit)? = null
    private var listGuide: ContinuousGuide? = null
    private var pendingGesture: (() -> Unit)? = null
    private var lastScreen = RailScreen.NONE
    private var visibleList: ScrollFrame? = null
    // Keep the validated screen marker even if ScrollTracker rejects the previous position.
    private var settledScreen: RailTargets? = null
    private val scroll = ScrollTracker<Unit>(
        timer, ::hideForScroll, ::readAfterScroll, { _, _, outcome -> settle(outcome) },
    )
    // Keep only visible geometry between reads. Never keep the local labels or send them.
    var keepClear: List<PixelBox> = emptyList()
        private set
    val latestHome: RailFrame? get() = current
    val trackedWindow: Int? get() = current?.window ?: railWindow

    private fun invalidateDisplay() {
        binding = null
        val remove = dismiss
        dismiss = null
        remove?.invoke()
    }

    fun clear() {
        railWindow = null
        invalidateFrame()
    }

    // WAIT keeps the frame and read timer, but a pending list order must not issue next.
    // Leaving WAIT permits a new guide but never replays the previous binding.
    fun setGuideWaiting(value: Boolean) {
        waiting = value
        if (value) {
            cancelListOrder()
            restore = null
            invalidateDisplay()
        }
    }

    private fun invalidateFrame() {
        cancelListOrder()
        normalRead?.cancel()
        normalRead = null
        if (scroll.scrolling) onMoving(false)
        scroll.cancel()
        settledScreen = null
        restore = null
        serverResult = null
        lastScreen = RailScreen.NONE
        visibleList = null
        generation++
        current = null
        keepClear = emptyList()
        invalidateDisplay()
        publish(RailScreen.NONE)
    }

    fun scheduleRefresh(update: () -> Unit) {
        if (scroll.scrolling || !active()) return
        normalRead?.cancel()
        normalRead = timer.schedule(80L) {
            normalRead = null
            update()
        }
    }

    /** Content in the active home window needs a fresh read without hiding the verified hint first. */
    fun refreshHomeContent(window: Int, onHome: (RailFrame) -> Unit): Boolean {
        if (!active() || scroll.scrolling || railWindow != window) return false
        if (normalRead == null) scheduleRefresh(pendingRead(onHome))
        return true
    }

    // A content event accompanying a scroll must neither shorten nor restart the 200 ms wait.
    fun routeScrollEvent(owner: CharSequence?, window: Int, scrolled: Boolean, content: Boolean): Boolean {
        if (!active() || owner?.toString() != PrivacyGuard.RAIL || window < 0) return false
        if (content) return scroll.scrolling && window == railWindow
        if (!scrolled) return false
        if (scroll.scrolling && window == railWindow) {
            scroll.onScroll()
            return true
        }
        if (trackedWindow != window) clear()
        railWindow = window
        pendingGesture?.let { begin ->
            pendingGesture = null
            begin()
            return true
        }
        // Local gestures never issue a request or replace the engine's snapshot ID.
        scroll.begin(ScrollSource.LOCAL, "local", visibleList ?: frame(window, lastScreen, current))
        return true
    }

    fun observeServerScroll(expected: RailFrame, snapshotId: String, result: (ScrollOutcome) -> Unit): Boolean {
        if (!active() || current !== expected || snapshotId.isBlank() || scroll.scrolling) return false
        railWindow = expected.window
        serverResult = result
        scroll.begin(ScrollSource.SERVER, snapshotId, frame(expected.window, lastScreen, expected))
        return true
    }

    // Capture before the gesture. Only the still-current token may start a comparison.
    fun readScrollList(): ScrollFrame? {
        if (scroll.scrolling || !active()) return null
        refresh()
        return visibleList
    }

    private fun cancelListOrder() {
        pendingGesture = null
        listGuide?.cancelScroll()
        listGuide = null
    }

    // List screens have no home payload. Return only the engine's decision to the order owner.
    fun observeServerScroll(
        expected: ScrollFrame, snapshotId: String, requestId: String,
        guide: ContinuousGuide, waitForGesture: Boolean, onRequest: (ScrollRequest) -> Unit,
    ): Boolean {
        if (requestId.isBlank() || !canObserve(expected, snapshotId)) return false
        if (!guide.onScrollOrder(snapshotId, requestId)) return false
        listGuide = guide
        railWindow = expected.windowId
        val begin = {
            beginList(expected, snapshotId) { outcome ->
                if (listGuide !== guide) return@beginList
                listGuide = null
                guide.onScrolled(snapshotId, outcome.toScrollResult())?.let(onRequest)
            }
        }
        // A USER instruction can remain visible for longer than the 200 ms settling time.
        if (waitForGesture) pendingGesture = begin else begin()
        return true
    }

    private fun canObserve(expected: ScrollFrame, snapshotId: String) =
        active() && !waiting && listGuide == null && visibleList === expected &&
            snapshotId.isNotBlank() && !scroll.scrolling

    fun observeServerScroll(expected: ScrollFrame, snapshotId: String, result: (ScrollOutcome) -> Unit): Boolean {
        if (!canObserve(expected, snapshotId)) return false
        beginList(expected, snapshotId, result)
        return true
    }

    private fun beginList(expected: ScrollFrame, snapshotId: String, result: (ScrollOutcome) -> Unit) {
        railWindow = expected.windowId
        serverResult = result
        scroll.begin(ScrollSource.SERVER, snapshotId, expected)
    }

    private fun frame(window: Int, screen: RailScreen, home: RailFrame?) =
        ScrollFrame(window, screen.name, home?.buttons?.keys.orEmpty().map { it.idx.toLong() })

    private fun hideForScroll() {
        generation++
        normalRead?.cancel()
        normalRead = null
        onMoving(true)
        keepClear = emptyList()
        restore = binding
        visibleList = null
        current = null
        invalidateDisplay()
    }

    private fun readAfterScroll(): ScrollRead<Unit>? {
        if (!active()) return null
        val ticket = generation
        val targets = read()?.takeIf { it.window >= 0 } ?: return null
        if (ticket != generation || !active()) return null
        targets.visibleList?.let {
            if (targets.scrolling || it.windowId != targets.window || it.keys.isEmpty()) return null
            settledScreen = targets
            return ScrollRead(it, null)
        }
        if (targets.scrolling) return null
        val home = targets.homeFrame()
        val screen = when {
            home != null -> RailScreen.HOME
            targets.station -> RailScreen.STATION
            targets.labels.isNotEmpty() -> RailScreen.NONE
            else -> return null
        }
        settledScreen = targets
        return ScrollRead(frame(targets.window, screen, home), null)
    }

    private fun settle(outcome: ScrollOutcome) {
        val targets = settledScreen
        settledScreen = null
        val notify = serverResult
        serverResult = null
        if (!active()) {
            clear()
            return
        }
        val ticket = generation
        railWindow = targets?.window
        accept(targets)
        onMoving(false)
        if (ticket != generation || !active()) return
        // Publishing the screen can synchronously enter WAIT and discard the pending binding.
        val previous = restore
        restore = null
        // Only a local move may restore the previous target. Never replay a standalone bubble.
        val home = current
        if (notify == null && !waiting && (previous == null || outcome != ScrollOutcome.LocalOnly)) {
            onStable(targets)
            if (ticket != generation || !active()) return
        }
        if (!waiting && previous != null && outcome == ScrollOutcome.LocalOnly && targets != null && home != null) {
            val position = targets.guidePosition(previous.target, home.window)
            if (position is Position.Highlight) {
                binding = previous
                dismiss = previous.hide
                previous.show(position)
            }
        }
        if (ticket == generation && active()) notify?.invoke(outcome)
        else if (ticket == generation) cancelListOrder()
    }

    fun changed(
        packageName: CharSequence?, windowId: Int = -1, onHome: (RailFrame) -> Unit = {},
    ): (() -> Unit)? {
        clear()
        if (!active() || packageName?.toString() != PrivacyGuard.RAIL) return null
        railWindow = windowId.takeIf { it >= 0 }
        return pendingRead(onHome)
    }

    // Android can report the final window bounds without an app package.
    // Never use such an event to establish a new owner or reuse an old frame.
    fun windowChanged(
        id: Int, boundsChanged: Boolean, removed: Boolean,
        onHome: (RailFrame) -> Unit = {}, activeWindow: () -> Int?,
    ): (() -> Unit)? {
        invalidateFrame()
        if (!active() || removed && id == railWindow) {
            railWindow = null
            return null
        }
        if (!boundsChanged || id != railWindow) return null
        return pendingRead(onHome) { activeWindow() == id }
    }

    private fun pendingRead(onHome: (RailFrame) -> Unit, allowed: () -> Boolean = { true }): () -> Unit {
        val expected = generation
        return {
            if (expected == generation && active() && allowed()) {
                val stable = refresh()
                if (expected == generation && active()) current?.let(onHome)
                if (expected == generation && active() && !waiting) onStable(stable)
            }
        }
    }

    private fun refresh(): RailTargets? {
        if (scroll.scrolling) return null
        val targets = if (active()) read() else null
        accept(targets)
        return targets
    }

    private fun accept(targets: RailTargets?) {
        if (pendingGesture != null && visibleList !== targets?.visibleList) cancelListOrder()
        keepClear = targets?.swapBounds.orEmpty()
        visibleList = targets?.visibleList?.takeIf {
            !targets.scrolling && it.windowId == targets.window && it.keys.isNotEmpty()
        }
        val home = targets?.takeUnless { it.station || it.visibleList != null }?.homeFrame()
        if (current != home) {
            current = home
            invalidateDisplay()
        }
        lastScreen = when {
            home != null -> RailScreen.HOME
            targets?.station == true -> RailScreen.STATION
            else -> RailScreen.NONE
        }
        publish(lastScreen)
    }

    fun readHome(): RailFrame? {
        refresh()
        // A direct first read may precede the first window event.
        current?.let { railWindow = it.window }
        return current
    }

    // Only the exact frame handed to the request owner may authorize a later highlight.
    fun resolve(target: C1Target, expected: RailFrame): Position {
        if (current !== expected) return Position.Hold.STALE
        val latest = refresh() ?: return Position.Hold.STALE
        if (current !== expected) return Position.Hold.STALE
        return latest.guidePosition(target, expected.window)
    }

    // A bubble without a target still belongs to one verified screen, never just a window ID.
    fun showBubble(expected: RailFrame, show: () -> Unit, hide: () -> Unit): Boolean {
        if (waiting || current !== expected) return false
        invalidateDisplay()
        refresh()
        if (waiting || current !== expected) return false
        dismiss = hide
        show()
        return true
    }

    /** Bind the border and speech bubble to the verified frame, independently of the Tori button. */
    fun showHighlight(
        target: C1Target, expected: RailFrame, show: (Position.Highlight) -> Unit, hide: () -> Unit,
    ): Position {
        if (waiting || current !== expected) return Position.Hold.STALE
        invalidateDisplay()
        val position = resolve(target, expected)
        if (waiting) return Position.Hold.STALE
        if (position is Position.Highlight) {
            binding = Binding(target, show, hide)
            dismiss = hide
            show(position)
        }
        return position
    }
}
