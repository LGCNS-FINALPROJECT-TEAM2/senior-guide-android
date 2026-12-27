package kr.co.lgcns.dotori.data.remote

import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.data.route.SensitiveScreen
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.bounds.PixelBox

/** The reader retains this object only while the verified window and target are unchanged. */
internal class BookingButton(val index: Int, val label: String, val bounds: PixelBox)

internal class BookingScreen(
    val button: BookingButton, val env: RailEnvironment, val elements: List<UiText>, val journey: Journey?,
) {
    // Keep the journey, arbitrary text and input values on the device.
    fun payload(): JsonObject? {
        if (button.index < 0 || button.label !in setOf("예매", "바로 예매") ||
            !button.bounds.valid || !PixelBox(0, 0, env.screenW, env.screenH).contains(button.bounds) ||
            SensitiveScreen.isSensitive(elements) || elements.any { it.editable } ||
            elements.any { "결제할티켓" in it.text.filterNot(Char::isWhitespace) } ||
            elements.count { it.role == "BUTTON" && it.text == button.label } != 1
        ) return null
        return buildJsonObject {
            putJsonArray("elements") {
                addJsonObject {
                    put("idx", button.index)
                    put("text", button.label)
                    put("role", "BUTTON")
                    put("src", "A11Y")
                    put("clickable", true)
                    putJsonArray("bounds") { button.bounds.pixels().forEach { add(it) } }
                }
            }
        }
    }
}

/** Main-thread adapter. Only ConfirmingGuide issues requests and authorizes a highlight. */
internal class BookingFlow(
    private val continuous: ContinuousGuide,
    private val timer: RetryTimer,
    private val read: () -> BookingScreen?,
    private val emit: (ConfirmCommand) -> Unit,
    private val send: (BookingFlow, ConfirmRequest, BookingScreen) -> Boolean,
    private val cancel: () -> Unit,
    private val newId: () -> String,
    private val settleCardWindow: Boolean = false,
) {
    private var screen: BookingScreen? = null
    private fun newConfirmation() = ConfirmingGuide(continuous, { screen?.journey }, newId)
    private var guide = newConfirmation()
    private var snapshot = newId()
    private var card: C1Confirm? = null
    private var expiry: Cancelable? = null
    private var expiring: C1Confirm? = null
    private var poll: Cancelable? = null
    private var cardRead: Cancelable? = null
    val waitingForInput get() = stopped || continuous.waiting
    private var stopped = false
    private var generation = 0L

    // Call invalidate before navigation. A repeated read on the same screen keeps its ID.
    fun onScreen(elements: List<UiText>, login: LoginFacts = LoginFacts.UNKNOWN, soundEnabled: Boolean = true) {
        if (stopped) return
        // 보호 화면은 확인 카드 상태에 전달하지 않는다. 이전 승인과 대기 타이머부터 버린다.
        if (continuous.isProtected(elements)) {
            if (!continuous.waiting || screen != null) {
                invalidate()
                // 일반 화면 변경과 달리 미완료 편집도 폐기한다. 여정 진행 상태는 유지한다.
                guide = newConfirmation()
            }
            continuous.onScreen(snapshot, elements, login, soundEnabled)?.let { emit(ConfirmCommand.Guide(it)) }
            return
        }
        val commands = guide.onScreen(snapshot, elements.filterNot { it.editable }, login)
        if (commands.isNotEmpty() && screen != null) clearPending()
        dispatch(commands)
    }

    fun onChoice(confirmId: String, choice: ConfirmChoice) =
        submitAnswer(confirmId) { guide.onChoice(confirmId, choice) }

    fun onVoice(confirmId: String, text: String) =
        submitAnswer(confirmId) { guide.onVoice(confirmId, text) }

    private fun submitAnswer(confirmId: String, answer: () -> List<ConfirmCommand>) {
        if (waitingForInput || card?.confirmId != confirmId) return
        val commands = answer()
        if (commands.isEmpty()) return
        card = null
        val readAt = commands.indexOf(ConfirmCommand.ReadScreen)
        if (!settleCardWindow || readAt < 0) {
            dispatch(commands)
            return
        }
        // The accessibility window list can still contain 313 immediately after its view is removed.
        val before = generation
        dispatch(commands.take(readAt))
        if (stopped || generation != before) return
        cardRead = timer.schedule(120L) {
            cardRead = null
            if (!stopped && generation == before) dispatch(commands.drop(readAt))
        }
    }

    fun onEdited(changes: Map<String, String>) {
        if (stopped || continuous.waiting) return
        val commands = guide.onEdited(changes)
        if (commands.isEmpty()) return
        clearPending()
        snapshot = newId()
        commands.forEach(emit)
    }

    fun onTap(button: UiText) {
        if (stopped || button.editable) return
        if (continuous.waiting) {
            continuous.onTap(button)
            return
        }
        val commands = guide.onTap(button)
        if (commands.isNotEmpty()) clearPending()
        dispatch(commands)
    }

    private fun current(newSnapshot: Boolean = false): BookingScreen? {
        val before = generation
        val fresh = read() ?: return null
        val old = screen
        if (before != generation || stopped || continuous.waiting ||
            continuous.isProtected(fresh.elements) || fresh.payload() == null) return null
        if (old != null && (fresh.button !== old.button || fresh.journey != old.journey ||
                (!newSnapshot && fresh.env != old.env))) return null
        return fresh
    }

    private fun dispatch(commands: List<ConfirmCommand>) {
        val before = generation
        for (command in commands) {
            if (stopped || before != generation) return
            when (command) {
                ConfirmCommand.ReadScreen -> {
                    val fresh = current(newSnapshot = true) ?: return invalidate()
                    snapshot = newId()
                    screen = fresh
                    dispatch(guide.onScreen(snapshot, fresh.elements))
                }
                is ConfirmCommand.Send -> {
                    val fresh = current() ?: return invalidate()
                    screen = fresh
                    if (command.request.snapshotId != snapshot || !send(this, command.request, fresh))
                        return invalidate()
                }
                is ConfirmCommand.Wait -> {
                    poll = timer.schedule(command.retryAfterMs) {
                        if (stopped || generation != before || guide.pending?.requestId != command.requestId)
                            return@schedule
                        poll = null
                        if (current() == null) invalidate()
                        else dispatch(guide.askWaiting(command.requestId))
                    }
                }
                is ConfirmCommand.ShowCard -> {
                    val question = command.confirm
                    card = question
                    expiring = question
                    expiry?.cancel()
                    expiry = timer.schedule(question.expiresInMs ?: 120_000L) {
                        if (generation == before && !stopped && expiring === question) invalidate()
                    }
                    emit(command)
                }
                else -> emit(command)
            }
        }
    }

    internal fun receive(reply: InterpretedResponse): Boolean {
        if (stopped) return false
        val expected = screen ?: return false
        val action = reply.action
        val target = when (action) {
            is GuideAction.ConfirmBeforeTap -> {
                val c = action.confirm
                if (c.kind != "BOOK" || c.confirmId == expiring?.confirmId || c.confirmId.isBlank() || c.confirmId.length > 64 ||
                    c.say.isBlank() || (c.expiresInMs ?: 1) <= 0 || guide.pending == null) return false
                action.target
            }
            is GuideAction.Highlight -> action.target
            is GuideAction.Stop -> {
                if (action.reason == "USER_DECLINED" && guide.pending == null) {
                    clearPending()
                    emit(ConfirmCommand.Other(action))
                    return true
                }
                null
            }
            is GuideAction.Wait -> if (guide.pending == null) return false else null
            else -> return false
        }
        if (current() == null) {
            invalidate()
            return false
        }
        if (target != null && (target.idx != expected.button.index ||
                !target.text.isNullOrBlank() && target.text != expected.button.label)) return false
        val commands = guide.onResponse(reply)
        if (commands.isEmpty() || ConfirmCommand.Refused in commands) return false
        if (action !is GuideAction.Wait && action !is GuideAction.ConfirmBeforeTap) {
            expiring = null
            expiry?.cancel()
            expiry = null
        }
        dispatch(commands)
        return true
    }

    private fun clearPending() {
        generation++
        expiring = null
        poll?.cancel()
        expiry?.cancel()
        cardRead?.cancel()
        poll = null
        expiry = null
        cardRead = null
        card = null
        screen = null
        cancel()
    }

    fun invalidate() {
        if (stopped) return
        clearPending()
        guide.invalidateScreen()
        snapshot = newId()
        emit(ConfirmCommand.Clear)
    }

    internal fun stop() {
        if (stopped) return
        stopped = true
        clearPending()
        guide.stop()
        emit(ConfirmCommand.Clear)
    }
}
