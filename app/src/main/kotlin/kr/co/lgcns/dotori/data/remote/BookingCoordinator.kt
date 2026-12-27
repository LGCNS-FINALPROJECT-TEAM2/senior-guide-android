package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.data.route.Connectome
import kr.co.lgcns.dotori.data.route.ScreenMatch
import kr.co.lgcns.dotori.data.route.ScreenMatcher
import kr.co.lgcns.dotori.data.route.SensitiveScreen
import kr.co.lgcns.dotori.data.route.UiText
import kr.co.lgcns.dotori.guide.confirm.*
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.PaymentNotice

/** A callback belongs to one rendering, even if the server reuses a confirmation ID. */
internal interface BookingDisplay {
    fun clear()
    fun card(card: ReserveCard, select: (Boolean) -> Unit, beginVoice: () -> ((String) -> Unit)?)
    fun highlight(box: PixelBox, step: String)
    fun edit()
    fun paymentEntry(line: String, button: PixelBox, started: () -> Unit)
}

internal class BookingCoordinator(
    val map: Connectome,
    private val observe: () -> BookingObservation?,
    private val environment: () -> RailEnvironment?,
    private val display: BookingDisplay,
    private val settleCardWindow: Boolean = false,
) {
    private val journey = BookingJourney(map)
    private val guide = ContinuousGuide { map }
    private var flow: BookingFlow? = null
    private var previous: BookingObservation? = null
    private var lastScreen: BookingScreen? = null
    private var currentCard: ReserveConfirmFlow? = null
    private var editing: Journey? = null
    private var checkedPaymentNotice: PaymentNotice? = null
    private var paymentEntryWindow: Int? = null
    var paymentEntrySpoken = false
        private set
    val window get() = previous?.window ?: checkedPaymentNotice?.window

    fun attach(session: GuideSession, slots: Map<String, String>): Boolean {
        if (!guide.start("book_ticket", slots)) return false
        flow = session.bindBooking(guide, ::read, ::render, settleCardWindow)
        if (flow == null) guide.stop()
        return flow != null
    }

    fun recoverProtection(session: GuideSession, slots: Map<String, String>): Boolean {
        val frame = observe() ?: return false
        if (SensitiveScreen.isSensitive(frame.elements)) return false
        val expected = if (frame.elements.containsAll(listOf(UiText("BUTTON", "바로 예매"), UiText("BUTTON", "좌석 선택"))))
            setOf("K5S_TRAIN_SHEET") else emptySet()
        val screen = ScreenMatcher.identify(map, frame.elements, expected) as? ScreenMatch.Found ?: return false
        if (screen.key !in setOf("K5_TRAIN_LIST", "K5S_TRAIN_SHEET", "K6_RESERVE")) return false
        if (!session.recoverBookingProtection(frame.window)) return false
        attach(session, slots)
        return true
    }

    fun inspectPaymentNotice(
        session: GuideSession, notice: PaymentNotice, read: () -> PaymentNotice?,
        beforeRequest: () -> Unit, answer: (GuideAction) -> Unit,
    ): Boolean {
        val active = flow ?: return false
        if (checkedPaymentNotice?.let { it.window == notice.window && it.bounds == notice.bounds } == true) return true
        val env = environment() ?: return false
        beforeRequest()
        invalidate()
        checkedPaymentNotice = notice
        if (session.askAboutClose(active, env, notice, read, answer)) return true
        checkedPaymentNotice = null
        return false
    }

    // Never answer a question using an older screen, even during the event debounce.
    private fun read(): BookingScreen? {
        val frame = observe() ?: return null
        if (frame != previous) return null
        return journey.update(frame, environment() ?: return null)
    }

    fun refresh() {
        val active = flow ?: return
        val frame = observe() ?: return invalidate()
        if (checkedPaymentNotice != null) {
            checkedPaymentNotice = null
            active.invalidate()
        }
        val payment = frame.paymentEntry
        val line = map.edges.singleOrNull { it.id == "e10c-to-payment" }?.say
        if (payment != null && line != null && !SensitiveScreen.isSensitive(frame.elements)) {
            if (paymentEntryWindow != frame.window) {
                invalidate()
                paymentEntryWindow = frame.window
                paymentEntrySpoken = false
                previous = frame
                display.paymentEntry(line, payment) {
                    if (previous === frame) paymentEntrySpoken = true
                }
            }
            return
        }
        if (frame.elements.isNotEmpty()) {
            paymentEntryWindow = null
            paymentEntrySpoken = false
        }
        val env = environment() ?: return invalidate()
        if (frame == previous && lastScreen?.env == env) return
        if (previous != null && (previous != frame || lastScreen?.env?.let { it != env } == true)) {
            active.invalidate()
        }
        previous = frame
        val page = journey.update(frame, env)
        lastScreen = page
        val before = editing
        val selected = page?.journey?.seat
        if (before != null && selected != null && selected != before.seat) {
            editing = null
            active.onEdited(mapOf("seat" to selected))
        }
        active.onScreen(frame.elements)
        if (guide.screen == "K6_RESERVE") {
            guide.onPicked(page?.button?.label == "예매")
            if (page != null) active.onScreen(frame.elements)
        }
    }

    fun invalidate() {
        previous = null
        lastScreen = null
        editing = null
        journey.clear()
        flow?.invalidate()
    }

    fun close() {
        flow?.stop()
        flow = null
        checkedPaymentNotice = null
        paymentEntryWindow = null
        paymentEntrySpoken = false
        invalidate()
        clearCard()
    }

    private fun clearCard() {
        currentCard?.close()
        currentCard = null
        display.clear()
    }

    private fun render(command: ConfirmCommand) {
        when (command) {
            is ConfirmCommand.ShowCard -> {
                clearCard()
                val card = ReserveConfirmFlow(deliverVoice = { id, text -> flow?.onVoice(id, text) }) { id, choice ->
                    if (id != null) flow?.onChoice(id, when (choice) {
                        ReserveChoice.APPROVE -> ConfirmChoice.APPROVE
                        ReserveChoice.CHECKED -> ConfirmChoice.CHECKED
                        ReserveChoice.EDIT -> ConfirmChoice.EDIT
                    })
                }
                currentCard = card
                val data = command.journey
                val state = card.show(ReserveJourney(data.section, data.dateTime, data.seatAndPassengers),
                    command.confirm.confirmId)
                display.card(state, select = { primary ->
                    if (currentCard === card) {
                        if (primary) card.approve() else card.edit()
                    }
                }, beginVoice = {
                    card.listeningFor()?.takeIf { currentCard === card }?.let { id ->
                        { text -> if (currentCard === card) card.heard(id, text) }
                    }
                })
            }
            is ConfirmCommand.Highlight -> {
                clearCard()
                val live = read() ?: return invalidate()
                if (live.button === lastScreen?.button && live.journey == lastScreen?.journey &&
                    command.target.idx == live.button.index) {
                    // A fresh approval gets a new snapshot. Redraws keep the same speech key.
                    display.highlight(live.button.bounds, "booking:${command.snapshotId}")
                }
            }
            ConfirmCommand.AskWhatToChange -> {
                editing = lastScreen?.journey
                display.edit()
            }
            ConfirmCommand.Clear, ConfirmCommand.Refused, is ConfirmCommand.Other -> clearCard()
            else -> Unit
        }
    }
}
