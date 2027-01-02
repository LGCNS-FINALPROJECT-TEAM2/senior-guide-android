package kr.co.lgcns.dotori

import java.util.UUID
import kr.co.lgcns.dotori.data.remote.MaplessAnswer
import kr.co.lgcns.dotori.data.remote.MaplessScreen
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect
import kr.co.lgcns.dotori.guide.baemin.BaeminGuideFlow
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.TapPolicy
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position

/** 지금 배민 화면. 읽을 수 없거나 배민이 아니면 null · false · STALE이다. */
internal interface BaeminSource {
    fun read(snapshotId: String): MaplessScreen?

    /** 지금 앞에 있는 배민 창 번호. 화면 내용은 읽지 않는다. */
    fun window(): Int?

    /** 마지막으로 읽은 [snapshotId] 화면의 창과 칸 배치가 그대로인지. */
    fun unchanged(snapshotId: String, compareCovers: Boolean = true): Boolean

    /** 화면을 다시 읽어 확인한 [target]의 위치. 화면이나 그 칸의 글자가 바뀌었으면 STALE이다. */
    fun locate(target: C1Target, snapshotId: String): Position
}

internal interface BaeminOutput {
    /** 메뉴 등이 떠 있어 안내를 보이면 안 되는 동안 false다. */
    val ready: Boolean

    /** 요청을 보냈으면 true. 보낼 수 없으면 요청 없이 false다. */
    fun ask(screen: MaplessScreen, answer: (MaplessAnswer) -> Unit): Boolean
    fun cancelRequest()

    /** [target]이 null이면 말풍선만 보인다. 같은 [step]은 한 번만 읽는다. 말풍선은 되도록 [avoid]를 덮지 않는다. */
    fun show(step: String, line: String, target: PixelBox?, avoid: List<PixelBox>)

    /** 이 안내의 첫 답이다. 「익히는 중」을 한 번 알린다. */
    fun firstLearning()
    fun hide()

    /** 화면 위 안내가 아닌 답(질문, 멈춤, 끝). 이때 배민 안내는 이미 멈춰 있다. */
    fun other(action: GuideAction)
    fun status(value: BaeminStatus)

    /** 서버 답이 주문 전 화면과 맞지 않았다. 종류만 기록한다. */
    fun misjudged(value: BaeminMisjudge)

    /** 사용자가 요청을 확인했고 배민이 앞에 있는지. 확인 전이나 다른 앱 위에는 멈춤 알림을 띄우지 않는다. */
    val canNotify: Boolean

    /** 안내가 멈춘 이유를 배민 위에 보인다. [hide]로 지운다. */
    fun notice(value: BaeminNotice)
}

/** 말없이 멈추지 않도록 알리는 이유(화면을 못 읽음, 계속 바뀜, 통신 실패). */
internal enum class BaeminNotice { UNREADABLE, UNSTABLE, FAILED }

internal enum class BaeminStatus { ASKING, GUIDING, WAITING_SCREEN, UNSTABLE, ORDER_GUIDED }

/**
 * 배민 화면 읽기 → 다음 안내 요청 → 위치 확인 → 표시를 잇는다(3.5.4.2). 앱은 누르거나 넘기지 않는다.
 *
 * - 화면은 짧은 간격으로 두 번 읽어 배치가 같을 때만 보낸다.
 * - 배민의 광고는 스스로 바뀐다. 그래서 변경 알림만으로 안내를 버리지 않고 다시 읽어 달라졌을 때만 버린다.
 * - 사용자가 배민을 누르면 배치가 같아 보여도 새로 읽어 묻는다.
 * - 사용자가 누르지 않았는데 같은 창에서 [MAX_AUTOMATIC]번 잇달아 다시 묻게 되면 멈추고, 누르면 다시 시작한다.
 * - 직접 고르라고 했거나 막힌 화면이면, 눌러도 화면이 실제로 바뀌었을 때만 다시 묻는다(3.5.4.4).
 * - 메뉴를 직접 밀어 화면이 옮겨 가면 이 횟수에 넣지 않는다. 대신 누르지 않고 [MAX_SCROLLED]번까지만 따라간다.
 * - 배민은 다음 화면으로 넘어가는 누름을 알려 주지 않을 때가 있다(16.36.1 실측). 그래서 창이 바뀌면 누른 것으로 본다.
 * - 「주문하기」를 짚은 뒤 다른 창으로 가거나, 같은 창에서 장바구니임을 확인할 수 없게 되면 묻지도 짚지도 않는다.
 *   장바구니로 돌아오면 이어 간다.
 * - 멈추면 배민이 앞에 있는 동안 이유를 화면에 보인다. 배민을 벗어나면 지운다.
 * - [flow]가 있으면 대기(WAIT) · 402 직접 선택(PICK_BY_USER)은 그 흐름으로 보인다(3.4.2.2). 이전 테두리를 먼저 지우고,
 *   402에는 후보 이름 · 위치 · 번호를 넘기지 않으며, 같은 안내를 다시 받으면 다시 그리지도 읽지도 않는다.
 *
 * 메인 스레드에서만 부른다.
 */
internal class BaeminGuide(
    private val source: BaeminSource,
    private val output: BaeminOutput,
    private val timer: RetryTimer,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val flow: BaeminGuideFlow? = null,
) {
    enum class Event { CLICK, SCROLL, CONTENT, WINDOW }
    private enum class State { OFF, SETTLING, ASKED, GUIDING, HALTED, CONNECTION_LOST }

    private var state = State.OFF
    private var task: Cancelable? = null
    private var scheduled: Any? = null
    private var screen: MaplessScreen? = null
    private var action: GuideAction? = null
    private var request: Any? = null
    private var tries = 0
    private var automatic = 0
    private var countedWindow: Int? = null
    private var scrolled = false
    private var scrolls = 0
    private var asked: MaplessScreen? = null
    private var step = 0
    private var lastLine: String? = null
    private var tapped = false
    /** 직접 고르기나 막힘 안내 중에 사용자가 화면을 눌렀는지. */
    private var picked = false
    /** 「주문하기」를 짚은 창. */
    private var ordered: Int? = null
    private var halted: BaeminNotice? = null
    private var notice: BaeminNotice? = null
    private var noticeShown = false
    private var noticeTask: Cancelable? = null

    /** [fresh]는 요청이 바뀌었을 때다. 「주문하기」까지 안내한 것을 잊는다. 「이어서 하기」로는 잊지 않는다. */
    fun start(fresh: Boolean = false) {
        if (fresh) ordered = null
        automatic = 0
        scrolls = 0
        settle()
    }

    /** 더 안내하지 않는다. [start]로만 다시 시작한다. */
    fun stop() = drop(State.OFF)

    /**
     * 인터넷이 끊겼다(406). 강조 · 말풍선을 지우고 읽어 둔 화면 · 좌표 · 보낸 요청을 버린다.
     * 멈춤 알림은 띄우지 않는다(406 카드 · 배너가 알린다). 늦게 온 이전 응답은 보이지 않는다.
     * 「다시 해 보기」의 [start]가 지금 화면을 새로 읽어 새 snapshotId로 한 번 묻는다.
     */
    fun pause() {
        if (state == State.OFF) return
        output.cancelRequest()
        drop(State.CONNECTION_LOST)
    }

    /** 요청이 실패했다. 사용자가 배민을 누르거나 [start]를 부를 때까지 묻지 않는다. */
    fun halt() {
        if (state != State.OFF) halt(BaeminNotice.FAILED)
    }

    private fun halt(reason: BaeminNotice) {
        drop(State.HALTED)
        halted = reason
        notify(reason)
    }

    private fun notify(reason: BaeminNotice) {
        if (notice == reason) return
        clearNotice()
        notice = reason
        checkNotice()
    }

    /** 배민을 벗어났거나 메뉴가 떴는지 잠깐씩 확인한다. 알림이 없으면 확인하지 않는다. */
    private fun checkNotice() {
        val reason = notice ?: return
        if (!output.canNotify) return clearNotice()
        if (output.ready != noticeShown) {
            noticeShown = output.ready
            if (noticeShown) output.notice(reason) else output.hide()
        }
        noticeTask = timer.schedule(NOTICE_MS) { if (notice != null) checkNotice() }
    }

    private fun clearNotice() {
        noticeTask?.cancel()
        noticeTask = null
        notice = null
        if (noticeShown) output.hide()
        noticeShown = false
    }

    /** 화면이 꺼지는 등 배민을 벗어난 것이 확실할 때. */
    fun leave() {
        if (state == State.ASKED || state == State.GUIDING) changed()
    }

    /** 메뉴가 떴다. 표시만 지우고 답은 남겨 두었다가 메뉴가 닫히면 다시 확인해 보인다. */
    fun menuOpened() {
        if (state != State.ASKED && state != State.GUIDING) return
        hide()
        schedule(MENU_MS, ::recheck)
    }

    fun event(kind: Event) {
        if (state == State.OFF || state == State.CONNECTION_LOST) return
        if (kind == Event.CLICK && state == State.GUIDING && waitsForChange()) {
            picked = true
            if (task == null) schedule(SETTLE_MS, ::recheck)
            return
        }
        if (kind == Event.CLICK) {
            tapped = true
            output.cancelRequest()
            start()
            return
        }
        if (kind == Event.SCROLL) scrolled = true
        when (state) {
            State.SETTLING -> if (task == null) {
                tries = 0
                schedule(SETTLE_MS, ::firstRead)
            }
            // 이미 잡힌 확인이 있으면 미루지 않는다. 계속 움직이는 화면에서도 확인이 돌아온다.
            State.ASKED, State.GUIDING -> if (task == null) {
                schedule(if (kind == Event.SCROLL) SCROLL_MS else CONTENT_MS, ::recheck)
            }
            // 멈춘 채로 배민에 돌아오면 다시 알린다.
            State.HALTED -> if (kind == Event.WINDOW) {
                val window = source.window()
                if (halted == BaeminNotice.UNSTABLE && window != null && window != countedWindow) start()
                else if (notice == null) halted?.let(::notify)
            } else if (kind == Event.SCROLL && halted == BaeminNotice.UNSTABLE && scrolls < MAX_SCROLLED && task == null) {
                schedule(SETTLE_MS, ::resumeIfMoved)
            }
            State.OFF, State.CONNECTION_LOST -> Unit
        }
    }

    private fun drop(next: State) {
        task?.cancel()
        task = null
        scheduled = null
        request = null
        screen = null
        action = null
        picked = false
        halted = null
        clearNotice()
        state = next
        hide()
    }

    /** 화면 위 안내를 지운다. 흐름도 지운 것으로 알아 다음 안내를 다시 그린다(읽은 기록은 남긴다). */
    private fun hide() {
        output.hide()
        flow?.cleared()
    }

    /**
     * 서버가 같은 요청을 잠깐 뒤 다시 묻겠다고 했다(WAIT). 이전 테두리를 지우고 대기 안내만 보인다.
     * 요청을 보냈거나 안내 중일 때만 보인다. 재조회 순서는 [kr.co.lgcns.dotori.data.remote.GuideSession]이 그대로 맡는다.
     */
    fun waiting(line: String? = null) {
        val active = flow ?: return
        if (state != State.ASKED && state != State.GUIDING) return
        if (!output.ready) return
        val effects = active.waiting(line)
        val text = effects.filterIsInstance<BaeminEffect.Waiting>().firstOrNull()?.line
            ?: line?.takeIf { it.isNotBlank() } ?: BaeminGuideFlow.WAITING
        apply(effects, "baemin-wait-$step", text)
    }

    /**
     * 흐름이 이전 테두리를 지우라고 하면 먼저 지우고, [line]을 말풍선으로 보인다.
     * 다시 그리기 · 읽기는 [BaeminOutput.show]가 단계([name])마다 한 번만 하므로 같은 응답을 다시 받아도 더 읽지 않는다.
     * 말풍선을 둘 곳이 없어 못 그렸어도 다음 확인 때 다시 시도하도록 흐름의 결과와 상관없이 보낸다.
     */
    private fun apply(effects: List<BaeminEffect>, name: String, line: String) {
        if (BaeminEffect.ClearHighlight in effects) output.hide()
        output.show(name, line, null, screen?.let(::avoidOf).orEmpty())
    }

    private fun avoidOf(current: MaplessScreen): List<PixelBox> =
        current.localAvoid ?: current.elements.filter { it.canTap || it.text != null || it.desc != null }.map { it.bounds }

    private fun settle() {
        drop(State.SETTLING)
        tries = 0
        schedule(SETTLE_MS, ::firstRead)
    }

    private fun changed() {
        // 밀어 달라고 했으면 화면이 바뀌는 것이 맞다.
        if (action is GuideAction.Scroll) automatic = 0
        output.cancelRequest()
        settle()
    }

    private fun schedule(delay: Long, run: () -> Unit) {
        task?.cancel()
        // 취소와 엇갈려 늦게 온 알림은 버린다.
        val key = Any()
        scheduled = key
        task = timer.schedule(delay) {
            if (scheduled !== key) return@schedule
            scheduled = null
            task = null
            run()
        }
    }

    private fun firstRead() {
        if (!output.ready) return schedule(MENU_MS, ::firstRead)
        val window = source.window()
        // 주문은 사용자가 정한다. 결제로 넘어간 창은 읽지도 묻지도 않는다.
        if (ordered != null && window != null && window != ordered) return output.status(BaeminStatus.ORDER_GUIDED)
        val read = source.read(newId()) ?: return again()
        screen = read
        schedule(STABLE_MS, ::secondRead)
    }

    private fun secondRead() {
        if (!output.ready) return schedule(MENU_MS, ::firstRead)
        val id = screen?.snapshotId ?: return again()
        if (!source.unchanged(id)) return again()
        val current = source.read(id) ?: return again()
        // 창 번호와 「주문하기」가 그대로여도 장바구니임을 확인할 수 없으면 결제로 넘어간 것으로 본다.
        if (ordered != null && !BaeminOrder.inCart(current)) return output.status(BaeminStatus.ORDER_GUIDED)
        if (current.window != countedWindow) {
            countedWindow = current.window
            automatic = 0
            scrolls = 0
            tapped = true
        } else if (scrolled && current.movedFrom(asked) && scrolls < MAX_SCROLLED) {
            automatic = 0
            scrolls++
        }
        scrolled = false
        if (automatic >= MAX_AUTOMATIC) {
            halt(BaeminNotice.UNSTABLE)
            output.status(BaeminStatus.UNSTABLE)
            return
        }
        send(current)
    }

    /** 멈춘 뒤 메뉴를 직접 밀었으면 이어 간다. 광고만 넘어갔으면 멈춘 채로 둔다. */
    private fun resumeIfMoved() {
        if (source.read(newId())?.movedFrom(asked) != true) return
        settle()
    }

    /** 앞서 물은 화면의 글자가 절반 넘게 자리를 옮겼는지. 저절로 넘어가는 광고는 나머지 글자가 그대로다. */
    private fun MaplessScreen.movedFrom(before: MaplessScreen?): Boolean {
        fun MaplessScreen.placed() = elements.filter { it.text != null || it.desc != null }
            .map { Triple(it.text, it.desc, it.bounds) }
        val old = before?.placed()?.toSet() ?: return false
        val now = placed()
        return now.isNotEmpty() && now.count { it in old } * 2 < now.size
    }

    private fun again() {
        screen = null
        if (++tries < MAX_READS) return schedule(READ_AGAIN_MS, ::firstRead)
        // 결제 화면은 읽지 못하는 것이 맞다. 멈춤 알림을 띄우지 않는다.
        if (ordered != null && source.window() != null) return output.status(BaeminStatus.ORDER_GUIDED)
        // 다음 화면 변경 알림이 오면 다시 읽는다.
        output.status(BaeminStatus.WAITING_SCREEN)
        notify(BaeminNotice.UNREADABLE)
    }

    private fun send(current: MaplessScreen) {
        val owner = Any()
        request = owner
        screen = current
        state = State.ASKED
        val sent = output.ask(current) { if (request === owner) receive(it) }
        if (request !== owner) return
        if (sent) {
            clearNotice()
            asked = current
            automatic++
            if (state == State.ASKED) output.status(BaeminStatus.ASKING)
        } else {
            request = null
            state = State.SETTLING
            again()
        }
    }

    private fun receive(answer: MaplessAnswer) {
        request = null
        val wrong = BaeminOrder.misjudge(answer.action, answer.screen)
        if (wrong != null) output.misjudged(wrong)
        // 완료로 넘기지도, 완료라고 말하지도 않는다. 사용자가 배민을 누르면 다시 묻는다.
        if (wrong == BaeminMisjudge.DONE_BEFORE_ORDER) return halt(BaeminNotice.FAILED)
        val next = if (wrong == BaeminMisjudge.ORDER_WHEN_BLOCKED)
            GuideAction.Stop("SCREEN_BLOCKED", null, BaeminOrder.blocked(answer.screen)) else answer.action
        if (!staysOnScreen(next)) {
            stop()
            output.other(next)
            return
        }
        if (answer.firstLearning) output.firstLearning()
        action = next
        state = State.GUIDING
        val line = line(next)
        // 누르지 않았는데 같은 말을 다시 받았으면 같은 단계로 보아 또 읽지 않는다.
        if (tapped || line != lastLine) step++
        tapped = false
        lastLine = line
        output.status(BaeminStatus.GUIDING)
        render()
    }

    /** 이 화면에 말을 띄워 두고, 화면이 바뀌면 다시 묻는 답(C1: 품절 · 마감 등으로 막혀도 세션은 이어진다). */
    private fun staysOnScreen(action: GuideAction) = when (action) {
        is GuideAction.Highlight, is GuideAction.PickByUser, is GuideAction.Scroll, is GuideAction.OpenApp -> true
        is GuideAction.Stop -> action.reason in setOf("SCREEN_BLOCKED", "RISK_SCREEN", "USER_DECLINED")
        else -> false
    }

    private fun recheck() {
        if (!output.ready) {
            hide()
            return schedule(MENU_MS, ::recheck)
        }
        if (state == State.GUIDING) {
            if (!picked || !movedAfterPick()) return render()
            tapped = true
            return start()
        }
        val id = screen?.snapshotId
        if (id == null || !source.unchanged(id)) changed()
    }

    /** 사용자가 화면을 바꾸기 전에는 다시 물어도 달라질 것이 없는 답인지. */
    private fun waitsForChange() = when (val now = action) {
        is GuideAction.PickByUser -> true
        is GuideAction.Stop -> now.reason == "SCREEN_BLOCKED"
        else -> false
    }

    /** 옵션이나 수량을 고르면 배치는 그대로이고 글자나 체크 표시만 바뀔 수 있어, 물어본 화면과 그것들, 주문 상태까지 견준다. */
    private fun movedAfterPick(): Boolean {
        val before = screen ?: return true
        if (!source.unchanged(before.snapshotId, compareCovers = false)) return true
        val now = source.read(before.snapshotId) ?: return true
        return now.window != before.window || now.elements != before.elements || now.picks != before.picks ||
            now.orderNotice != before.orderNotice || now.cartTitle != before.cartTitle
    }

    private fun render() {
        val current = screen ?: return
        val now = action ?: return
        if (!output.ready) return menuOpened()
        val avoid = avoidOf(current)
        val name = "baemin-$step"
        if (now is GuideAction.Highlight && now.tapPolicy == TapPolicy.GUIDE) {
            when (val position = source.locate(now.target, current.snapshotId)) {
                is Position.Highlight -> {
                    // 대기 · 402 말풍선 뒤에 다시 강조할 때, 흐름도 지금 강조 중인 것을 안다.
                    flow?.highlight(name, now.target.idx, line(now))
                    if (BaeminOrder.pointsAtOrder(now, current)) ordered = current.window
                    output.show(name, line(now), position.bounds, avoid)
                }
                Position.Hold.STALE -> changed()
                // 가려졌거나 잘렸으면 짚지 않고, 화면이 바뀔 때 다시 확인한다.
                else -> hide()
            }
        } else if (source.unchanged(current.snapshotId, compareCovers = !waitsForChange())) {
            val active = flow
            if (now is GuideAction.PickByUser && active != null) {
                // 402: 이전 테두리를 지우고 후보 없이 직접 선택 안내만 보인다.
                apply(active.directPick(now.say, now.canRetry), name, line(now))
            } else output.show(name, line(now), null, avoid)
        }
        else changed()
    }

    private fun line(action: GuideAction): String = when (action) {
        is GuideAction.Highlight -> action.say ?: action.sub ?:
            if (action.tapPolicy == TapPolicy.GUIDE) "표시된 버튼을 눌러 주세요." else "직접 써 주세요."
        is GuideAction.Scroll -> action.say ?: if (action.forward) "아래로 밀어 주세요." else "위로 밀어 주세요."
        is GuideAction.PickByUser -> action.say ?: "직접 골라 주세요."
        is GuideAction.Stop -> action.blocked?.message ?: action.say ?: "이 화면에서는 더 안내할 수 없어요."
        is GuideAction.OpenApp -> action.say ?: "안내하던 화면으로 돌아가 주세요."
        else -> ""
    }

    internal companion object {
        const val SETTLE_MS = 500L
        const val STABLE_MS = 200L
        const val READ_AGAIN_MS = 400L
        const val CONTENT_MS = 300L
        const val SCROLL_MS = 100L
        const val MENU_MS = 500L
        const val NOTICE_MS = 1_000L
        const val MAX_READS = 10
        const val MAX_AUTOMATIC = 5
        const val MAX_SCROLLED = 30
    }
}
