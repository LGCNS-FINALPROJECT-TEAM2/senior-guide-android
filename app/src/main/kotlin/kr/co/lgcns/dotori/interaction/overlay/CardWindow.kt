package kr.co.lgcns.dotori.interaction.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.component.CardTop
import kr.co.lgcns.dotori.ui.component.LocalGlass
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.tori.ToriPainter
import kotlin.math.roundToInt

/** 카드 창이 쓸 수 있는 세로 범위(px): 시계 아래부터 내비게이션 바 위까지. [top]이면 화면 위쪽에서 조금 내려온 데서 시작한다. */
private class CardRoom(context: Context, top: Boolean) {
    private val metrics = context.getSystemService(WindowManager::class.java).currentWindowMetrics
    private val bars = metrics.windowInsets.getInsets(WindowInsets.Type.systemBars())
    private val screen = metrics.bounds.height()

    /** 창을 붙인 쪽(위나 아래) 화면 끝에서의 거리. */
    val y = if (top) maxOf(bars.top, (screen * DotoriTokens.CARD_UP_TOP_RATIO).roundToInt()) else bars.bottom
    val height = screen - y - if (top) bars.bottom else bars.top
}

/**
 * 다른 앱 위의 카드가 뜨는 창의 설정(306 · 307 · 310 · 313 · 315 · 503). 카드 밖의 터치는 대상 앱으로 간다([CardTouch]).
 *
 * 뒤의 딤은 [CardDim]이 따로 그린다. 접근성 창은 시스템 바보다 위에 떠서 화면 끝까지 간다. 시계와 뒤로 가기 버튼을 가리지 않게 그 높이만큼 안쪽에 둔다([CardRoom]).
 *
 * @param name 창 이름. 화면을 읽는 쪽이 아는 이름(DotoriMenu · DotoriBooking)만 쓴다.
 * @param top 화면 아래쪽을 봐 달라는 카드(313.3)면 true. 카드를 화면 위에 둔다.
 */
internal fun cardWindow(context: Context, name: String, top: Boolean = false) = WindowManager.LayoutParams(
    WindowManager.LayoutParams.MATCH_PARENT,
    WindowManager.LayoutParams.WRAP_CONTENT,
    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_SECURE,
    PixelFormat.TRANSLUCENT,
).apply {
    gravity = if (top) Gravity.TOP else Gravity.BOTTOM
    y = CardRoom(context, top).y
    fitInsetsTypes = 0
    // 카메라 구멍이 있는 폰에서도 거리를 화면 끝부터 계산한다.
    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    title = name
}

/**
 * 카드 창에서 터치를 받는 곳. 창은 네모라서 토리의 양옆과 화면 끝 여백까지 차지하는데, 거기를 눌러도 대상 앱으로 가야 한다.
 * 안드로이드 13부터 된다. 그 아래에서는 창 전체가 받는다.
 */
internal class CardTouch(private val view: View) {
    private var last: List<Box>? = null

    /** 창 안의 px로 받는다. [cardTop]은 카드의 윗선([CardTop]), [below]는 카드 아래에 비운 높이다. */
    fun limit(width: Int, height: Int, cardTop: Int, margin: Int, below: Int, overlap: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || cardTop == AlignmentLine.Unspecified) return
        val next = areas(width, height, cardTop, margin, below, overlap)
        if (next == last) return
        last = next
        val region = Region()
        next.forEach { region.union(Rect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())) }
        view.rootSurfaceControl?.setTouchableRegion(region)
    }

    companion object {
        /** 카드와, 카드 뒤로 [overlap]만큼 가려진 토리. 토리가 없으면 카드뿐이다. */
        fun areas(width: Int, height: Int, cardTop: Int, margin: Int, below: Int, overlap: Int): List<Box> {
            val card = Box(margin.toFloat(), cardTop.toFloat(), (width - margin).toFloat(), (height - below).toFloat())
            val shown = cardTop - margin
            if (shown <= 0) return listOf(card)
            val half = (shown + overlap) / ToriPainter.RATIO / 2
            return listOf(card, Box(width / 2f - half, margin.toFloat(), width / 2f + half, cardTop.toFloat()))
        }
    }
}

/**
 * 카드 창의 안쪽. [card]에 화면 끝 여백을 넘긴다. 뒤를 흐리지 않는 카드(501)는 [glass]를 false로 준다. 비치는 면은 뒤가 흐려져 있어야 읽힌다. 카드가 시계까지 올라가지 않게 높이를 막는다. 넘치면 카드가 토리를 줄이고 가운데를 스크롤한다.
 */
@Composable
internal fun CardStage(top: Boolean = false, glass: Boolean = true, card: @Composable (Modifier) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    // 화면을 돌리면 바의 자리와 화면의 높이가 달라져 다시 계산한다.
    val configuration = LocalConfiguration.current
    val room = remember(configuration) { CardRoom(context, top) }
    LaunchedEffect(room) { view.moveWindow(room.y) }
    val touch = remember(view) { CardTouch(view) }
    val margin = DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp
    // 위쪽의 카드(313.3)는 딤이 없어 넓은 그림자를 쓴다. 그림자가 창의 아래 끝에서 잘리지 않게 그만큼 더 비운다.
    val below = if (top) (DotoriTokens.CARD_LIFT_Y_DP + DotoriTokens.CARD_LIFT_RADIUS_DP + DotoriTokens.CARD_LIFT_SPREAD_DP).dp else margin
    val stage = Modifier.heightIn(max = with(LocalDensity.current) { room.height.toDp() }).layout { content, constraints ->
        val placed = content.measure(constraints)
        layout(placed.width, placed.height) {
            placed.place(0, 0)
            touch.limit(
                placed.width, placed.height, cardTop = placed[CardTop],
                margin = margin.roundToPx(), below = below.roundToPx(), overlap = DotoriTokens.CARD_TORI_OVERLAP_DP.dp.roundToPx(),
            )
        }
    }
    CompositionLocalProvider(LocalGlass provides (glass && !top && context.canBlur())) {
        Box(stage) { card(Modifier.padding(start = margin, top = margin, end = margin, bottom = below)) }
    }
}

/** 이 화면이 든 창을 화면 끝에서 [y]만큼 떨어진 곳으로 옮긴다. */
private fun View.moveWindow(y: Int) {
    val params = rootView.layoutParams as? WindowManager.LayoutParams ?: return
    if (params.y == y) return
    params.y = y
    context.getSystemService(WindowManager::class.java).updateViewLayout(rootView, params)
}
