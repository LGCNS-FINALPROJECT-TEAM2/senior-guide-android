package kr.co.lgcns.dotori.interaction.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.tori.ToriMotion
import kr.co.lgcns.dotori.ui.tori.ToriPainter
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kotlin.math.abs

/**
 * 302 · 303 · 305 강조와 말풍선을 다른 앱 위에 그린다(3.4.1.3). 누를 곳만 밝고 나머지에는 딤을 깐다.
 *
 * 무엇을 언제 보일지는 [kr.co.lgcns.dotori.guide.highlight.HighlightSession]이 정하고, 이 클래스는 받은 명령대로 그리기만 한다.
 * 창은 [SingleOverlay]로 하나만 둔다. 화면 터치는 막지 않는다(FLAG_NOT_TOUCHABLE): 사용자가 강조된 버튼을 직접 누른다.
 * 접근성 서비스와의 연결은 충돌 정리 뒤 석주님이 한다(12/23 안내). 지금은 [apply]만 열어 둔다.
 *
 * 카드가 떠 있는 동안에는 이 창을 내린다. 이 창의 딤이 카드를 덮기 때문이다. 누를 곳은 카드 뒤의 딤이 대신 밝히고([OverlayStage.behindCard]),
 * 카드가 닫히면 이 창이 돌아온다. 그래서 [apply]가 돌려주는 값은 카드가 있든 없든 같다.
 *
 * @param context 접근성 서비스(TYPE_ACCESSIBILITY_OVERLAY를 쓰려면 서비스 Context여야 한다).
 * @param onArea 강조가 차지한 곳(테두리 바깥 끝, 말풍선. 화면 기준 px)이 바뀔 때마다 부른다. 지우면 빈 목록.
 *   토리 버튼 창의 [ToriButtonOverlay.avoid]에 이으면 겹칠 때 토리 버튼이 비켜 준다.
 */
class HighlightOverlay(
    private val context: Context,
    private val windowManager: WindowManager,
    private val onArea: (List<Box>) -> Unit = {},
    private val allowInteriorGap: Boolean = false,
) : HighlightDisplay {
    private val overlay = SingleOverlay<HighlightView>(
        add = { windowManager.addView(it, highlightWindow()) },
        remove = { windowManager.removeViewImmediate(it) },
    )
    private val main = Handler(Looper.getMainLooper())

    /** 지금의 강조. 카드 뒤에 있어도 남아 있다. */
    private var scene: HighlightScene? = null
    private val cards = CardWatcher { open -> if (open) goBehindCard() else comeBack() }

    val isShowing: Boolean get() = scene != null

    /**
     * [command]를 그린다. Show를 띄우는 데 성공했을 때만 true를 돌려준다. 그때 [onShown]을 부른다
     * (부르는 쪽은 여기서 [HighlightSession.displayed]와 음성을 처리한다. 표시 성공 후에만 발화).
     *
     * @param neighbors 같은 화면의 다른 누를 곳들. 바깥 테두리가 이웃을 덮으면 안쪽 테두리로 그린다.
     * @param keepClear 말풍선이 덮으면 안 되는 곳(가는날 줄, 토리 버튼 등). [neighbors]도 함께 피한다.
     * @param also 함께 밝힐 누를 곳. 여러 줄 가운데 하나를 고르는 화면(303)에서 [HighlightCommand.Show.target] 말고 나머지 줄이다.
     * @param look 볼 곳(302.9 · 312의 출발역과 인원). 누르는 곳이 아니라서 딤만 옅게 하고 테두리는 두르지 않는다.
     * @param direction 누를 곳이 화면 밖이라 밀어야 할 때(305) 그곳이 있는 방향. 누를 곳이 없는 말풍선에만 화살표가 붙는다.
     */
    fun apply(
        command: HighlightCommand,
        neighbors: List<Box> = emptyList(),
        keepClear: List<Box> = emptyList(),
        also: List<Box> = emptyList(),
        look: List<Box> = emptyList(),
        direction: ScrollDirection? = null,
        onShown: (HighlightCommand.Show) -> Unit = {},
    ): Boolean = when (command) {
        is HighlightCommand.Show -> {
            // 말은 한 번에 하나만 보인다. 토리 옆의 말이 남아 있으면 지운다.
            OverlayStage.tori?.say(null)
            val shown = present(HighlightScene(
                command.target, command.message, neighbors, keepClear, also + command.choices, look,
                direction = direction.takeIf { it != ScrollDirection.UNKNOWN }, stationHint = command.step == "e03d-scroll-station",
                yields = command.yields, trainCards = command.step == "e09-pick-train",
            ))
            if (shown) onShown(command) else hide()
            shown
        }
        is HighlightCommand.Hide -> {
            hide()
            false
        }
        HighlightCommand.Keep -> false
    }

    override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean =
        apply(command, neighbors, keepClear, look = command.look, direction = command.direction)

    private fun present(next: HighlightScene): Boolean {
        // 이미 떠 있으면 창을 두고 내용만 바꾼다. 창을 지웠다 띄우면 딤이 한 번 번쩍인다.
        val current = overlay.current?.takeIf { it.isAttachedToWindow }
        if (current == null) overlay.hide()
        val view = current?.apply { update(next) } ?: HighlightView(context, next, onArea, allowInteriorGap)
        // 말풍선만 보일 때는 창을 띄우기 전에 놓을 자리를 본다. 자리가 없으면 화면에 아무것도 보이지 않으므로 실패로 돌려준다.
        // 창 추가 성공만으로 표시 성공 · 발화를 확정하지 않는다(12/24 석주님 리뷰 ②). 강조선이 있으면 말풍선만 생략하고 성공이다.
        if (!view.aloneFits(windowManager)) return false
        scene = next
        OverlayStage.watch(cards)
        if (OverlayStage.cardOpen) {
            goBehindCard()
            return true
        }
        return current != null || overlay.show { view }
    }

    private fun goBehindCard() {
        overlay.hide()
        onArea(emptyList())
        OverlayStage.behindCard = scene?.takeIf { it.aims.isNotEmpty() }
    }

    /** 카드가 다른 카드로 바뀌는 중일 수 있어, 지금 하던 일이 끝난 뒤에 돌아온다. */
    private fun comeBack() {
        main.post {
            val waiting = scene ?: return@post
            if (!OverlayStage.cardOpen && !overlay.isShowing && !present(waiting)) hide()
        }
    }

    override fun hide() {
        if (scene != null && OverlayStage.behindCard === scene) OverlayStage.behindCard = null
        scene = null
        OverlayStage.unwatch(cards)
        overlay.hide()
        onArea(emptyList())
    }
}

/**
 * 화면 전체를 덮고 터치는 받지 않는 창. 강조([HighlightOverlay])와 카드 뒤의 딤([CardDim])이 쓴다.
 * 다른 앱 위의 창은 모두 fitInsetsTypes를 0으로 둔다. 그대로 두면 안드로이드 11이 창을 내비게이션 바 위까지만 놓아,
 * 화면 끝부터 계산한 자리가 바의 높이만큼 어긋난다.
 */
internal fun highlightWindow() = WindowManager.LayoutParams(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = Gravity.TOP or Gravity.START
    fitInsetsTypes = 0
    // 딤이 카메라 구멍이 있는 맨 위까지 깔리게 한다. 두지 않으면 상태 표시줄만 밝게 남는다.
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    title = "DotoriHighlight"
}

/**
 * 강조 한 벌(딤 + 흰 선과 옅은 테 + 말풍선 + 토리). 좌표는 화면 기준 px로 받아 창 위치만큼 옮겨 그린다.
 *
 * 토리 버튼은 이 창보다 아래에 있어 딤에 덮인다. 그래서 딤 위의 같은 자리에 토리를 한 번 더 그린다. 눌리는 것은 아래의 버튼이다
 * (이 창은 터치를 받지 않는다). 버튼 창을 지웠다 다시 띄워 위로 올리면 「창이 사라짐」 이벤트가 나가 지금 안내가 취소될 수 있다.
 */
@SuppressLint("ViewConstructor")
internal class HighlightView(
    context: Context,
    private var scene: HighlightScene,
    private val onArea: (List<Box>) -> Unit = {},
    private val allowInteriorGap: Boolean = false,
) : View(context) {
    /** 한 번 셈해 둔 자리. 좌표는 이 화면 기준 px다. */
    private class Plan(
        /** 누를 곳이 없으면 딤을 깔지 않는다. */
        val sheet: DimSheet?,
        val say: SayBubble?,
        val spot: BubbleSpot?,
        /** 이 화면의 왼쪽 위가 있는 자리(화면 기준). */
        val x: Float,
        val y: Float,
    )

    private val dp = resources.displayMetrics.density
    private var plan: Plan? = null
    private var lastArea: List<Box>? = null

    // 딤 위의 토리는 바로 끝 모습으로 그린다. 화면만 한 창이라, 움직이면 온 화면을 되풀이해 그리게 된다.
    private val painter = ToriPainter()
    private var pose = ToriPose.Calm
    private var still = ToriMotion(pose)

    /** 누를 곳이 없는 말은 토리 옆에 있으므로, 토리가 움직이면 자리를 다시 셈한다. */
    private val redraw = {
        if (scene.aims.isEmpty()) plan = null
        invalidate()
    }

    init {
        // 테두리 · 말풍선은 TalkBack이 읽지 않는다. 안내 문장은 음성으로 따로 읽는다.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    fun update(scene: HighlightScene) {
        this.scene = scene
        plan = null
        lastArea = null // 그사이 토리가 제자리로 돌아왔을 수 있어, 자리가 같아도 다시 알린다
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        OverlayStage.onToriMoved = redraw
        fadeIn()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (OverlayStage.onToriMoved === redraw) OverlayStage.onToriMoved = null
        OverlayStage.tori?.pose = ToriPose.Calm
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        plan = null
    }

    /**
     * 강조 없이 말풍선만 그릴 때, 이 화면에서 비켜야 할 곳을 덮지 않고 놓을 자리가 있는지. 창을 띄우기 전에 본다.
     * 강조 대상이 있으면 강조선은 보이므로 늘 true다(말풍선만 생략하는 기존 동작).
     */
    fun aloneFits(windowManager: WindowManager): Boolean {
        // 고를 곳만 있을 때(303)도 테두리는 보인다. 열차 차례는 말풍선을 놓을 자리가 없어도 음성으로 안내한다(3.4.1.5).
        if (scene.aims.isNotEmpty() || scene.trainCards) return true
        if (scene.message.isBlank()) return false
        val metrics = windowManager.currentWindowMetrics
        val screen = Screen(metrics.bounds.width().toFloat(), metrics.bounds.height().toFloat(), windowManager)
        return alone(screen, avoided(), OverlayStage.tori?.boxWith(emptyList())).second.clear
    }

    /** 말풍선을 놓을 화면. 창이 시스템 바 위까지 덮으므로 시계 · 배터리 · 내비게이션 바를 가리지 않게 그 높이를 뺀다. */
    private class Screen(val width: Float, val height: Float, windowManager: WindowManager) {
        private val bars = windowManager.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
        val top = bars.top.toFloat()
        val bottom = bars.bottom.toFloat()
    }

    private val margin = DotoriTokens.OVERLAY_SCREEN_MARGIN_DP * dp

    /** 말풍선이 덮으면 안 되는 곳(화면 기준). 같은 화면의 다른 선택지도 덮지 않는다(305 역 목록, 303 열차 목록). */
    private fun avoided(): List<Box> = scene.keepClear + scene.neighbors + listOfNotNull(OverlayStage.banner)

    /** 누를 곳이 없는 말: 토리 옆이 먼저고, 거기가 막히면 화면 맨 위부터 찾는다. */
    private fun alone(screen: Screen, avoid: List<Box>, seat: Box?): Pair<SayBubble, BubbleSpot> {
        if (seat != null) {
            val width = SayBubble.widthBeside(context, seat, screen.width, arrow = scene.direction != null)
            val say = SayBubble(context, scene.message, width, direction = scene.direction)
            val spot = BubblePlacement.besideTori(
                seat, say.width, say.height, screen.width, screen.height, margin,
                gap = DotoriTokens.BUBBLE_TORI_GAP_DP * dp,
                tailWidth = DotoriTokens.BUBBLE_TAIL_WIDTH_DP * dp,
                tailHeight = DotoriTokens.BUBBLE_TAIL_HEIGHT_DP * dp,
                keepClear = avoid, safeTop = screen.top, safeBottom = screen.bottom,
            )
            if (spot.clear) return say to spot
        }
        val interior = allowInteriorGap || scene.trainCards
        fun at(compact: Boolean, arrow: Boolean = true): Pair<SayBubble, BubbleSpot> {
            val say = SayBubble(context, scene.message, SayBubble.widthNear(context, screen.width), direction = scene.direction.takeIf { arrow }, compact = compact)
            val spot = BubblePlacement.alone(
                say.width, say.height, screen.width, screen.height, margin,
                keepClear = avoid, safeTop = screen.top, safeBottom = screen.bottom, allowInteriorGap = interior,
            )
            return say to spot
        }
        val usual = at(compact = false)
        // 밀라는 말은 버튼 사이의 좁은 틈에도 놓는다. 글자는 그대로 두고 위아래 여백만 줄이고, 그래도 안 들어가면 화살표를 뺀다.
        val (say, spot) = if (!interior || usual.second.clear) usual
        else at(compact = true).takeIf { it.second.clear } ?: at(compact = true, arrow = false)
        if (!scene.stationHint || !spot.clear) return say to spot
        val box = BubblePlacement.balanceStationHint(spot.box, screen.width, screen.top + margin, resources.configuration.fontScale, avoid)
        return say to spot.copy(box = box)
    }

    /** 밝힌 곳([holes]) 곁의 말풍선 자리. 같은 줄에서 토리([seat])도 덮지 않을 수 있으면 그렇게 하고, 안 되면 토리가 비킨다. */
    private fun near(say: SayBubble, screen: Screen, holes: List<Box>, avoid: List<Box>, seat: Box?): BubbleSpot {
        fun at(keep: List<Box>) = BubblePlacement.place(
            highlight = around(holes).expand((DotoriTokens.HIGHLIGHT_LINE_DP + DotoriTokens.HIGHLIGHT_HALO_DP) * dp), bubbleWidth = say.width, bubbleHeight = say.height,
            screenWidth = screen.width, screenHeight = screen.height, margin = margin,
            gap = DotoriTokens.BUBBLE_TARGET_GAP_DP * dp, tailHeight = 0f, tailHalfWidth = 0f, corner = 0f,
            keepClear = keep, safeTop = screen.top, safeBottom = screen.bottom,
            tightGap = DotoriTokens.BUBBLE_TARGET_GAP_TIGHT_DP * dp, shift = DotoriTokens.BUBBLE_SHIFT_DP * dp,
        )
        val spot = at(avoid)
        val sparing = at(avoid + listOfNotNull(seat))
        return if (sparing.clear && sparing.tail == spot.tail) sparing else spot
    }

    /**
     * 여러 곳을 밝혔을 때의 말풍선: 화면 맨 위 가운데, 꼬리 없이. 꼬리가 한 곳을 가리키면 그것을 권하는 것으로 보이고,
     * 곁에 두면 고를 때 볼 글(좌석의 「창측 · 내측」)을 가린다. 밝힌 곳에 닿으면 null.
     */
    private fun over(say: SayBubble, screen: Screen, holes: List<Box>, avoid: List<Box>): BubbleSpot? {
        val left = (screen.width - say.width) / 2
        val top = screen.top + margin
        val box = Box(left, top, left + say.width, top + say.height)
        val near = (DotoriTokens.HIGHLIGHT_LINE_MANY_DP + DotoriTokens.HIGHLIGHT_OUTER_LINE_DP) * dp
        if (holes.any { it.expand(near).overlaps(box) } || avoid.any { it.overlaps(box) }) return null
        return BubbleSpot(box, TailDirection.NONE, screen.width / 2, clear = true)
    }

    private fun arrange(): Plan {
        val origin = IntArray(2)
        getLocationOnScreen(origin)
        val (x, y) = origin.map { it.toFloat() }
        fun Box.local() = moved(-x, -y)
        fun Box.onScreen() = moved(x, y)
        val screen = Screen(width.toFloat(), height.toFloat(), context.getSystemService(WindowManager::class.java))
        val aims = scene.aims
        val avoid = avoided().filterNot { it in aims }
        // 토리가 비킬 곳: 볼 곳과, 지금 단계에서 읽어야 하는 칸(덮어도 되는 버튼을 따로 받은 화면에서만 가려낼 수 있다).
        // 열차 목록은 화면의 대부분이라 토리까지 비키면 갈 곳이 없다. 목록은 말풍선만 비킨다.
        val reading = scene.look + if (scene.yields.isEmpty()) emptyList()
        else avoid.filterNot { it in scene.yields || scene.trainCards && it in scene.neighbors }
        val side = scene.side(dp)
        fun reach(aim: Box) = HighlightLook.reach(aim, side, dp)
        fun bright(aim: Box) = HighlightLook.of(aim.local(), side, aims.size > 1, dp, screen.width, screen.height)
        fun hole(aim: Box) = if (side == HighlightSide.INSIDE) aim.local() else bright(aim).hole

        if (aims.isEmpty()) {
            val (say, spot) = alone(screen, avoid.map { it.local() }, OverlayStage.tori?.boxWith(emptyList())?.local())
            // 놓을 자리가 없으면(가는날 · 역 교환 아이콘 등을 덮게 되면) 말풍선은 보류한다. 안내는 음성으로 간다.
            report(if (spot.clear) listOf(spot.box.onScreen()) else emptyList())
            return Plan(null, say.takeIf { spot.clear }, spot, x, y)
        }
        val say = scene.message.takeIf { it.isNotBlank() }?.let { SayBubble(context, it, SayBubble.widthNear(context, screen.width)) }
        val (shown, spot) = if (say == null) {
            aims to null
        } else {
            fun find(avoid: List<Box>) = BubblePlacement.amongRows(aims) { rows ->
                val holes = rows.map(::hole)
                val keep = (avoid + rows).map { it.local() }
                fun beside() = near(say, screen, holes, keep, OverlayStage.tori?.boxWith(rows.map(::reach) + reading)?.local())
                val clearOf = avoid.map { it.local() }
                // 열차 카드는 하나만 맞아도 목록 밖에 말한다. 곁에 두면 다른 카드의 글자를 가린다(3.4.1.5).
                if (scene.trainCards) over(say, screen, holes, clearOf) ?: BubblePlacement.alone(
                    say.width, say.height, screen.width, screen.height, margin,
                    keepClear = keep, safeTop = screen.top, safeBottom = screen.bottom, allowInteriorGap = true,
                ).copy(tail = TailDirection.NONE)
                else if (aims.size == 1) beside() else over(say, screen, holes, clearOf) ?: beside().copy(tail = TailDirection.NONE)
            }
            // 누를 곳 곁이 먼저다. 곁에 빈 자리가 없으면 지금 단계와 관계없는 버튼([HighlightScene.yields])을 덮고라도 곁에 둔다.
            // 화면 반대쪽에 떨어져 있으면 어디를 말하는지 이어지지 않는다. 이 창은 터치를 받지 않아 덮인 버튼도 눌린다.
            val usual = find(avoid)
            fun Pair<List<Box>, BubbleSpot>.good() = second.clear && (aims.size > 1 || scene.trainCards || second.tail != TailDirection.NONE)
            if (scene.yields.isEmpty() || usual.good()) usual
            else find(avoid.filterNot { it in scene.yields }).takeIf { it.good() || !usual.second.clear } ?: usual
        }
        val placed = spot?.takeIf { it.clear }
        report(shown.map(::reach) + reading + listOfNotNull(placed?.box?.onScreen())) // 볼 곳도 토리가 가리지 않게 알린다
        val brights = shown.map(::bright)
        aimTori(around(brights.map { it.hole }).onScreen())
        val sheet = DimSheet(context, screen.width, screen.height, brights, scene.look.map { it.local() }, scene.lineFree.map { it.local() })
        return Plan(sheet, say?.takeIf { placed != null }, placed, x, y)
    }

    /** 그린 곳을 화면 기준으로 알린다. 같은 값이면 다시 부르지 않는다. */
    private fun report(area: List<Box>) {
        if (area == lastArea) return
        lastArea = area
        onArea(area)
    }

    /** 누를 곳이 토리보다 아래에 있으면 내려다본다. */
    private fun aimTori(aim: Box) {
        val seat = OverlayStage.tori?.box ?: return
        val down = (aim.top + aim.bottom - seat.top - seat.bottom) / 2
        val across = abs(aim.left + aim.right - seat.left - seat.right) / 2
        val next = if (down > across) ToriPose.Down else ToriPose.Calm
        OverlayStage.tori?.pose = next
        if (next == pose) return
        pose = next
        still = ToriMotion(next)
    }

    override fun onDraw(canvas: Canvas) {
        val plan = plan ?: arrange().also { plan = it }
        plan.sheet?.draw(canvas)
        val beside = plan.spot?.tail == TailDirection.LEFT || plan.spot?.tail == TailDirection.RIGHT
        // 토리를 끄는 동안에는 토리 옆의 말을 숨기고, 손을 떼면 새 자리에 다시 보인다.
        if (plan.spot != null && !(beside && OverlayStage.tori?.dragging == true)) {
            val near = plan.spot.tail == TailDirection.UP || plan.spot.tail == TailDirection.DOWN
            plan.say?.draw(
                canvas, plan.spot.box, tail = if (beside) plan.spot.tailArea else null,
                point = plan.spot.tailX.takeIf { near }, pointUp = plan.spot.tail == TailDirection.UP,
            )
        }
        if (plan.sheet != null) drawTori(canvas, plan)
    }

    private fun drawTori(canvas: Canvas, plan: Plan) {
        val box = OverlayStage.tori?.box?.moved(-plan.x, -plan.y) ?: return
        painter.draw(canvas, still, (box.left + box.right) / 2, box.bottom, box.width, box.width / dp, DotoriTokens.TORI_DETAIL_MIN_WIDTH_DP)
    }
}
