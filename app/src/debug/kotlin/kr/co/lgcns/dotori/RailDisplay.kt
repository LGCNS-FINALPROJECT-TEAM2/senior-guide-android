package kr.co.lgcns.dotori

import android.view.WindowManager
import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.data.route.*
import kr.co.lgcns.dotori.guide.engine.*
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.guide.menu.GuideMenuSession
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.perception.resolver.RailTrainCard
import kr.co.lgcns.dotori.perception.resolver.RailTrainRoute

internal fun PixelBox.area() = Box(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())

private const val SEARCH_TRAINS = "e08-search"
private const val PICK_SEAT = "e10a-pick-seat"

internal class RailDisplay(
    overlay: HighlightDisplay,
    private val speech: GuideSpeech,
    private val trainReader: TrainReader? = null,
    loadMap: () -> Connectome?,
) {
    constructor(
        service: DotoriAccessibilityService, speech: GuideSpeech,
        menu: () -> GuideMenuSession?, soundOn: () -> Boolean,
    ) : this(
        HighlightOverlay(service, service.getSystemService(WindowManager::class.java), service::avoid),
        speech,
        RailTrainReader(service),
        {
            (ConnectomeLoader.loadInstalled(service, "connectome/ok01-korail-map_v6.json",
                PrivacyGuard.RAIL) as? ConnectomeLoad.Ready)?.map
        },
    ) {
        this.menu = menu
        allowSpeech = { soundOn() && menu()?.canGuide == true }
    }

    private var menu: () -> GuideMenuSession? = { null }
    private var allowSpeech: () -> Boolean = { true }
    val presenter = HighlightPresenter(overlay) { _, line, started ->
        if (allowSpeech()) speech.readScreen(line, started)
    }
    private val map by lazy(loadMap)
    private var trial: KorailTrial? = null
    private var tapTarget: Pair<PixelBox, UiText>? = null
    private var highlightedTarget: PixelBox? = null
    private var homeWindow: Int? = null
    private var arrivalWindow: Int? = null
    private var trainSearchTarget: PixelBox? = null
    private enum class TrainSearch { READY, LOADING }
    private var trainSearch: TrainSearch? = null
    val watchingTrainSearch get() = trainSearch != null
    val awaitingTrainList get() = trainSearch == TrainSearch.LOADING
    private data class SeatFrame(val window: Int, val car: Int?, val choices: List<PixelBox>)
    private var shownSeats: SeatFrame? = null
    private var tappedSeats: SeatFrame? = null
    private data class TrainFrame(
        val window: Int, val viewport: PixelBox, val covers: List<PixelBox>,
        val labelsHash: Int, val signature: String?, val keys: List<Long>?,
        val known: List<PixelBox>, val unread: List<RailTrainCard>, val route: RailTrainRoute,
        val listBounds: List<PixelBox>, val visibleCards: List<PixelBox>,
    )
    private class TrainScan(val frame: TrainFrame) {
        var pending = false
        var found = emptyList<PixelBox>()
    }
    private var scan: TrainScan? = null

    fun showsArrivalIn(window: Int) = arrivalWindow == window && presenter.isShowing
    fun showsHomeIn(window: Int) = homeWindow == window && presenter.isShowing

    fun start(goal: JsonObject?): Boolean {
        hide()
        finishTrainSearch()
        tappedSeats = null
        presenter.restart()
        trial = KorailTrial.create(map, goal)
        return trial != null
    }

    fun tap(hit: PixelBox): Boolean {
        if (!hit.valid) return false
        if (presenter.isShowing && trainSearchTarget?.contains(hit) == true) {
            trainSearch = TrainSearch.LOADING
            hide()
            return true
        }
        val seats = shownSeats
        if (seats != null && seats.choices.count { it.contains(hit) } == 1) {
            // The click can arrive before the seat node reflects the new selection.
            tappedSeats = seats
            hide()
            return true
        }
        if (highlightedTarget?.overlaps(hit) == true) {
            tapTarget?.second?.let { trial?.clicked(it) }
        }
        return false
    }

    fun clearTap() {
        tapTarget = null
        highlightedTarget = null
        homeWindow = null
        arrivalWindow = null
        trainSearchTarget = null
        shownSeats = null
    }

    fun finishTrainSearch() { trainSearch = null }

    fun continueFromHere() {
        finishTrainSearch()
        trial?.continueFromHere()
    }

    fun discardChoices() { scan = null }

    fun hide() {
        discardChoices()
        clearTap()
        presenter.hide()
        speech.cancelScreen()
    }

    fun render(screen: RailTargets?): GuideTurn? {
        val current = trial ?: return null
        if (screen == null || screen.scrolling || screen.labels.isEmpty()) {
            if (watchingTrainSearch) trainSearch = TrainSearch.LOADING
            hide()
            return null
        }
        val display = current.next(screen)
        if (watchingTrainSearch) {
            when {
                !current.isTrainSearchLoading -> finishTrainSearch()
                awaitingTrainList -> return null
                !current.onHome -> {
                    trainSearch = TrainSearch.LOADING
                    hide()
                    return null
                }
            }
        }
        if (display == null || display.unreadTrains.isEmpty()) discardChoices()
        if (!current.onSeats || tappedSeats?.window != screen.window) tappedSeats = null
        if (current.offTrack) {
            hide()
            menu()?.offTrack()
            return null
        }
        if (display == null) {
            hide()
            if (current.event != null) menu()?.stopDirection()
        } else if (display.target == null) {
            clearTap()
            val activeMenu = menu()
            if (display.direction != null && activeMenu != null) {
                presenter.hide()
                activeMenu.scroll(display.id, display.say, display.direction, display.keep)
            } else {
                val seats = if (display.id == PICK_SEAT) {
                    SeatFrame(screen.window, screen.choices.seatCar, display.choices)
                } else null
                if (seats != null) {
                    // An enabled reserve button also signals a selection, even if the seat node does not.
                    val reserve = screen.uniqueButton(screen.labels.filter { it.text.trim().removeSuffix(", 버튼") == "예매" })
                    val picked = screen.choices.seatSelected || reserve != null
                    val pending = tappedSeats
                    val awaitingChoice = pending != null && when {
                        seats.choices.isEmpty() -> true
                        seats.car != null && pending.car != null -> seats.car == pending.car
                        else -> seats.choices == pending.choices
                    }
                    if (picked || awaitingChoice) {
                        if (picked) tappedSeats = null
                        hide()
                        return current.event
                    }
                    tappedSeats = null
                }
                fun showChoices(choices: List<PixelBox>) {
                    val train = display.id == "e09-pick-train"
                    // An unknown list extent cannot provide a safe area for the bubble.
                    val list = if (train) screen.trainListBounds.ifEmpty { listOf(screen.viewport) } else emptyList()
                    val adjacent = if (train) screen.visibleTrainCards.map { it.area() } else emptyList()
                    if (presenter.showBubble(display.id, display.say, display.keep + list.map { it.area() },
                            choices.map { it.area() }, neighbors = adjacent)) {
                        shownSeats = seats
                        menu()?.stepChanged(display.id, display.say)
                    }
                }
                val route = display.trainRoute
                if (display.unreadTrains.isEmpty() || trainReader == null || route == null) {
                    showChoices(display.choices)
                } else {
                    // Keep a matching frame visible during revalidation. Repeated events must
                    // neither restart the capture delay nor revive a scan discarded on scroll.
                    val frame = TrainFrame(screen.window, screen.viewport, screen.covers, screen.labels.hashCode(),
                        screen.visibleList?.frameSig, screen.visibleList?.keys, display.choices, display.unreadTrains,
                        route, screen.trainListBounds, screen.visibleTrainCards)
                    val active = scan?.takeIf { it.frame == frame } ?: TrainScan(frame).also { scan = it }
                    showChoices(display.choices + active.found)
                    if (!active.pending) {
                        active.pending = true
                        trainReader.find(screen.window, route, display.unreadTrains, { scan === active }) { found ->
                            if (scan === active) {
                                active.pending = false
                                if (found == null) {
                                    hide()
                                } else if (active.found != found) {
                                    active.found = found
                                    showChoices(display.choices + found)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (arrivalWindow != null && !display.isArrival) speech.cancelScreen()
            clearTap()
            val area = display.target.area()
            if (presenter.show(display.id, area, display.say, display.keep - area, display.keep)) {
                highlightedTarget = display.target
                if (display.id == SEARCH_TRAINS) {
                    trainSearchTarget = display.target
                    trainSearch = TrainSearch.READY
                } else finishTrainSearch()
                if (current.onHome) homeWindow = screen.window
                if (display.isArrival) arrivalWindow = screen.window
                current.highlightShown()
                menu()?.stepChanged(display.id, display.say)
                // Only home field and date taps affect the route. Do not retain arbitrary labels.
                val label = screen.labels.firstOrNull {
                    it.button == display.target && current.tracksTap(it.text)
                }
                if (label != null) tapTarget = display.target to UiText("BUTTON", label.text)
            }
        }
        return current.event
    }
}

// One engine for the embedded route. No screen is sent via /next in this mode.
internal class KorailTrial private constructor(map: Connectome, private val slots: Map<String, String>) {
    companion object {
        fun create(map: Connectome?, goal: JsonObject?): KorailTrial? {
            if (map == null || goal?.string("package") != PrivacyGuard.RAIL ||
                goal.string("task") != "book_ticket") return null
            val data = goal["slots"] as? JsonObject ?: return null
            val values = data.keys.mapNotNull { key -> data.string(key)?.let { key to it } }.toMap()
            if ((data["arrival"] as? JsonPrimitive)?.isString != true || values["arrival"].isNullOrBlank()) return null
            return KorailTrial(map, KorailDate.fill(values, LocalDate.now()))
        }
    }
    data class Display(
        val id: String, val say: String, val target: PixelBox?, val keep: List<Box>,
        val direction: ScrollDirection? = null,
        val choices: List<PixelBox> = emptyList(),
        val unreadTrains: List<RailTrainCard> = emptyList(),
        val trainRoute: RailTrainRoute? = null,
    ) {
        val isArrival get() = id == "e03b-arrival"
    }
    private val engine = ContinuousGuide { map }.apply { start("book_ticket", slots) }
    private val stationDirection = StationDirection()
    val onHome get() = engine.screen == "K1_MAIN"
    val onSeats get() = engine.screen == "K6_RESERVE"
    val isTrainSearchLoading get() = onHome || engine.screen == "K0_LOADING" || engine.screen == null
    private var last: GuideTurn? = null
    private var lastWindow: Int? = null
    private var displayedEdge: Connectome.Edge? = null
    private var returnTo: String? = null
    var offTrack = false
        private set
    val waiting get() = last is GuideTurn.Wait || last == GuideTurn.WaitLogin
    var event: GuideTurn? = null
        private set

    fun tracksTap(text: String): Boolean {
        val edge = (last as? GuideTurn.Show)?.step?.edge ?: return false
        return when (edge.from) {
            "K1_MAIN" -> HomeField.entries.any { it.label in text }
            "K3_DATE" -> KorailDate.goal(slots)?.let { KorailDate.sameCell(text, it) } == true
            else -> false
        }
    }

    fun clicked(button: UiText) {
        engine.onTap(button)
    }

    fun highlightShown() {
        displayedEdge = (last as? GuideTurn.Show)?.step?.edge?.takeIf { it.action == "TAP" }
    }

    fun continueFromHere() {
        returnTo = null
        displayedEdge = null
        engine.repeatLast()
    }

    fun next(screen: RailTargets): Display? {
        event = null
        offTrack = false
        if (!engine.isGuiding || screen.scrolling || screen.labels.isEmpty()) return null
        val elements = screen.labels.map { UiText(if (it.button == null) "TEXT" else "BUTTON", it.text) }
        event = engine.onScreen(UUID.randomUUID().toString(), elements)
        if (engine.screen != "K2_STATION") stationDirection.reset()
        val turn = event
        returnTo?.let { origin ->
            if (engine.screen != origin) return null
            returnTo = null
        }
        displayedEdge?.let { edge ->
            val screenKey = engine.screen
            if (turn == GuideTurn.WaitLogin || turn is GuideTurn.Confirm || turn is GuideTurn.Done) {
                displayedEdge = null
            } else if (screenKey != null && screenKey != edge.from) {
                displayedEdge = null
                offTrack = screenKey != edge.to && turn is GuideTurn.Show
                if (offTrack) returnTo = edge.from
            }
        }
        val previous = (last as? GuideTurn.Show)?.step?.edge
        // The compact train header remains visible after the full match tokens scroll off screen.
        // Only restore the current window's pick-by-user bubble, which has no target coordinates.
        val compactTrain = (turn == null || turn is GuideTurn.Wait && turn.step.screen == "K0_LOADING") &&
            lastWindow == screen.window && previous?.id == "e09-pick-train" && isCompactTrainList(elements)
        if (compactTrain) {
            event = null
        } else if (turn != null) {
            last = turn
            lastWindow = screen.window
        }
        val step = (last as? GuideTurn.Show)?.step ?: return null
        val edge = step.edge
        if (step.confirm || edge.id.startsWith("e11") || edge.id.startsWith("e10-") ||
            edge.id.startsWith("e10c") || edge.id == "e09c-quick-reserve" ||
            edge.from !in setOf("K0N_NOTICE","K1_MAIN","K2_STATION","K3_DATE","K4_PASSENGER",
                "K4S_SEAT_TYPE","K5_TRAIN_LIST","K5S_TRAIN_SHEET","K6_RESERVE")) return null
        val buttons = screen.labels.mapNotNull { it.button }.distinct()
        val target = when {
            !step.highlight -> null
            edge.id == "e05-pick-date" -> {
                val date = KorailDate.goal(slots) ?: return null
                screen.uniqueButton(screen.labels.filter { KorailDate.sameCell(it.text, date) == true })
            }
            else -> edge.selector?.let { screen.selection(it, slots) }
        }
        if (step.highlight && target == null) return null
        if (edge.id == "e03c-pick-arrival") stationDirection.remember(screen, target)
        val direction = if (edge.id == "e03d-scroll-station") stationDirection.resolve(screen)
        else if (edge.action == "SCROLL") when (edge.scrollDirection) {
            "NEXT" -> ScrollDirection.DOWN
            "PREVIOUS", "PREV" -> ScrollDirection.UP
            else -> null
        } else null
        // On a scroll screen, the full-window ancestor is not an individual control.
        val keep = buttons.filterNot { direction != null && it.contains(screen.viewport) }.map { it.area() } +
            listOfNotNull(screen.stationSearchBounds?.takeIf { edge.id == "e03d-scroll-station" }?.area())
        val currentChoiceScreen = compactTrain || (turn as? GuideTurn.Show)?.step?.edge?.id == edge.id ||
            (turn == null && lastWindow == screen.window && engine.screen == edge.from)
        if (edge.id == PICK_SEAT && !currentChoiceScreen) return null
        val route = if (currentChoiceScreen && edge.id == "e09-pick-train") RailTrainRoute.from(
            slots["departure"]?.takeIf(String::isNotBlank) ?: engine.homeValues[HomeField.DEPARTURE],
            slots["arrival"],
        ) else null
        val candidates = route?.let { expected -> screen.choices.trains.filter { it.stops.agreesWith(expected) } }.orEmpty()
        val (confirmed, unread) = candidates.partition { it.available && route != null && it.stops.matches(route) }
        val choices = when (edge.id.takeIf { currentChoiceScreen }) {
            "e09-pick-train" -> confirmed.map { it.box }
            PICK_SEAT -> screen.choices.seats
            else -> emptyList()
        }
        val line = if (edge.id == "e03d-scroll-station") when (direction) {
            ScrollDirection.UP -> "위에 있어요. 화면을 내려 주세요"
            ScrollDirection.UNKNOWN -> "위아래로 천천히 밀어 주세요"
            else -> step.say
        } else step.say
        return Display(edge.id, line, target, keep, direction, choices, unread, route)
    }

    private fun isCompactTrainList(elements: List<UiText>): Boolean {
        val labels = elements.map { it.text.removeSuffix(", 버튼") }.toSet()
        return labels.containsAll(listOf("이전", "수정", "새로고침", "장바구니")) &&
            labels.any { label ->
                val departure = label.indexOf("출발")
                departure >= 0 && departure < label.indexOf("도착")
            }
    }
}
