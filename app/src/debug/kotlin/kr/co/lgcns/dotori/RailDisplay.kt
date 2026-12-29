package kr.co.lgcns.dotori

import android.graphics.Rect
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
    /** 알려 준 곳을 맞게 눌렀을 때. 표시마다 한 번만 부른다. */
    var onCorrect: () -> Unit = {}
    private var shownChoices = emptyList<PixelBox>()

    /** 맞게 누른 뒤 다음 화면을 기다리는 동안, 누를 때 있던 화면의 글. 같은 화면이 다시 읽혀도 방금 누른 곳을 또 밝히지 않는다. */
    private var leaving: Int? = null
    private var lastRead: Int? = null
    val waitingForNext get() = leaving != null

    fun waitForNext() {
        leaving = lastRead ?: return
        hide()
    }

    fun stopWaiting() { leaving = null }

    private var felt = false
    val presenter = HighlightPresenter(overlay) { _, line, started ->
        if (allowSpeech()) speech.readScreen(line, started)
    }
    private val map by lazy(loadMap)
    private var trial: KorailTrial? = null
    private var tapTarget: Pair<PixelBox, UiText>? = null
    private var highlightedTarget: PixelBox? = null
    private var homeWindow: Int? = null
    private var arrivalWindow: Int? = null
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
        leaving = null
        lastRead = null
        presenter.restart()
        trial = KorailTrial.create(map, goal)
        return trial != null
    }

    fun tap(bounds: Rect) = feel(PixelBox(bounds.left, bounds.top, bounds.right, bounds.bottom))

    internal fun feel(hit: PixelBox) {
        if (!hit.valid) return
        val target = highlightedTarget
        if (target != null && target.overlaps(hit)) {
            correct()
            tapTarget?.second?.let { trial?.clicked(it) }
        } else if (target == null && shownChoices.any { it.holdsCenterOf(hit) }) correct()
    }

    private fun correct() {
        if (felt) return
        felt = true
        onCorrect()
    }

    // 옆자리와 모서리가 닿아 있어 가운데로 가른다.
    private fun PixelBox.holdsCenterOf(hit: PixelBox) =
        (hit.left + hit.right) / 2 in left until right && (hit.top + hit.bottom) / 2 in top until bottom

    fun clearTap() {
        tapTarget = null
        highlightedTarget = null
        shownChoices = emptyList()
        felt = false
        homeWindow = null
        arrivalWindow = null
    }

    fun continueFromHere() = trial?.continueFromHere()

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
            hide()
            return null
        }
        val read = screen.labels.hashCode()
        if (leaving == read) return null
        leaving = null
        lastRead = read
        val display = current.next(screen)
        if (display == null || display.unreadTrains.isEmpty()) discardChoices()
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
                fun showChoices(choices: List<PixelBox>) {
                    val train = display.id == "e09-pick-train"
                    // An unknown list extent cannot provide a safe area for the bubble.
                    val list = if (train) screen.trainListBounds.ifEmpty { listOf(screen.viewport) } else emptyList()
                    val adjacent = if (train) screen.visibleTrainCards.map { it.area() } else emptyList()
                    if (presenter.showBubble(display.id, display.say, display.keep, choices.map { it.area() },
                            yields = display.yields, neighbors = adjacent + list.map { it.area() })) {
                        shownChoices = choices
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
                        screen.visibleList?.frameSig, screen.visibleList?.keys, display.choices, display.unreadTrains, route,
                        screen.trainListBounds, screen.visibleTrainCards)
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
            if (presenter.show(display.id, area, display.say, display.keep - area, display.keep,
                    display.look, display.yields)) {
                highlightedTarget = display.target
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
        /** 누르지 않고 볼 곳(312). 말풍선이 덮지 않고 딤만 옅다. */
        val look: List<Box> = emptyList(),
        /** 말풍선을 놓을 빈 자리가 없을 때만 덮어도 되는 버튼. */
        val yields: List<Box> = emptyList(),
    ) {
        val isArrival get() = id == "e03b-arrival"
    }
    private val engine = ContinuousGuide { map }.apply { start("book_ticket", slots) }
    private val stationDirection = StationDirection()
    val onHome get() = engine.screen == "K1_MAIN"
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
        val route = if (currentChoiceScreen && edge.id == "e09-pick-train") RailTrainRoute.from(
            slots["departure"]?.takeIf(String::isNotBlank) ?: engine.homeValues[HomeField.DEPARTURE],
            slots["arrival"],
        ) else null
        val candidates = route?.let { expected -> screen.choices.trains.filter { it.stops.agreesWith(expected) } }.orEmpty()
        val (confirmed, unread) = candidates.partition { it.available && route != null && it.stops.matches(route) }
        val choices = when (edge.id.takeIf { currentChoiceScreen }) {
            "e09-pick-train" -> confirmed.map { it.box }
            "e10a-pick-seat" -> screen.choices.seats
            else -> emptyList()
        }
        val line = if (edge.id == "e03d-scroll-station") when (direction) {
            ScrollDirection.UP -> "위에 있어요. 화면을 내려 주세요"
            ScrollDirection.UNKNOWN -> "위아래로 천천히 밀어 주세요"
            else -> step.say
        } else step.say
        // 조회 버튼 차례에는 도토리가 말로 알린 칸을 함께 밝힌다. 말풍선은 예매 칸이 아닌 버튼(정기권 등)만 덮을 수 있다.
        val fields = if (edge.id != "e08-search") emptyList() else screen.labels.mapNotNull { label ->
            // 「출발역 도착역 바꾸기」는 두 칸의 이름이 함께 들어 있어 칸으로 보지 않는다.
            HomeField.entries.filter { it.label in label.text }.singleOrNull()?.let { it to (label.button ?: return@mapNotNull null).area() }
        }
        val look = fields.filter { (field) -> field == HomeField.DEPARTURE || field == HomeField.PASSENGERS || field == HomeField.SEAT }
            .map { it.second }.distinct()
        val yields = when {
            edge.id == "e08-search" && fields.isNotEmpty() ->
                keep - fields.map { it.second }.toSet() - listOfNotNull(target?.area()).toSet() -
                    (screen.swapBounds + screen.labels.filter { "바꾸기" in it.text }.mapNotNull { it.button }).map { it.area() }.toSet()
            // 글자 인식으로만 확인하는 열차도 있다. 확인되기 전부터 말풍선이 목록 위에 설 자리를 둔다.
            choices.isNotEmpty() || unread.isNotEmpty() -> keep - (choices + unread.map { it.box }).map { it.area() }.toSet()
            else -> emptyList()
        }
        return Display(edge.id, line, target, keep, direction, choices, unread, route, look, yields)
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
