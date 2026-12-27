package kr.co.lgcns.dotori.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kr.co.lgcns.dotori.guide.menu.GuideLine
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.interaction.overlay.HighlightScene
import kr.co.lgcns.dotori.interaction.overlay.HighlightView
import kr.co.lgcns.dotori.interaction.overlay.OverlayStage
import kr.co.lgcns.dotori.interaction.overlay.ToriButtonView
import kr.co.lgcns.dotori.interaction.overlay.ToriOnStage
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.menu.GuideNotice
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kr.co.lgcns.dotori.interaction.overlay.Box as Area

/** 대상 앱의 화면 위에 실제 창으로 띄워 보는 것은 「강조 시험」이다. 여기서는 같은 그림을 이 화면 안에 그린다. */
internal val overlayPages = SampleGroup("다른 앱 위") {
    screen("플로팅 버튼")
    state("201.1", "평소") { OnTarget(home) }
    screen("누르기")
    state("302.1", "첫 번째 누를 곳") { OnTarget(home, "도착역을 눌러 보세요", listOf(ARRIVAL)) }
    state("302.9", "조회 버튼 차례") { OnTarget(home, "서울에서 출발, 어른 1명이에요\n다르면 그 칸을 눌러 바꿔 주세요", listOf(SEARCH), look = listOf(DEPARTURE, PASSENGERS)) }
    screen("고르기")
    state("303.3", "열차") { OnTarget(trains, "타실 열차를 골라 주세요", trains) }
    screen("화면 밖")
    state("305.1", "아래에 있음") { OnTarget(trains, "화면을 위로 밀어 주세요\n누를 곳이 아래에 있어요", direction = ScrollDirection.DOWN) }
    state("305.2", "위에 있음") { OnTarget(trains, "화면을 아래로 밀어 주세요\n누를 곳이 위에 있어요", direction = ScrollDirection.UP) }
    screen("다른 곳을 눌렀을 때")
    state("310.1", "처음, 토리 옆에 자리가 없을 때") { OnApp(dimmed = false) { GuideNotice(GuideLine.OFF_TRACK_FIRST) } }
}

/** 대상 앱의 누를 곳 하나. 너비 360인 화면에서의 자리(dp)다. */
private class Place(val label: String, val x: Float, val y: Float, val width: Float, val height: Float)

private val DEPARTURE = Place("서울", 16f, 150f, 156f, 84f)
private val ARRIVAL = Place("도착역", 188f, 150f, 156f, 84f)
private val PASSENGERS = Place("어른 1명", 16f, 318f, 328f, 60f)
private val SEARCH = Place("열차 조회하기", 16f, 394f, 328f, 56f)
private val home = listOf(DEPARTURE, ARRIVAL, Place("내일 17일(목)", 16f, 246f, 328f, 60f), PASSENGERS, SEARCH)
private val trains = listOf("15:28", "15:45", "16:10").mapIndexed { i, time -> Place("KTX $time", 16f, 150f + 92f * i, 328f, 80f) }

/** 접근성 서비스가 꺼져 있으면 토리 버튼이 없다. 말풍선이 비킬 자리를 알도록 대신 서 있는다. */
private class StandIn(override val box: Area) : ToriOnStage {
    override val dragging = false
    override var pose = ToriPose.Calm
    override fun boxWith(areas: List<Area>) = box
    override fun say(text: String?, pose: ToriPose) = false
    override fun hideForCard(open: Boolean) = Unit
}

/** [places]를 그리고 [aims]를 밝힌다. [aims]가 비면 말풍선만, [message]까지 없으면 토리 버튼만 보인다. */
@Composable
private fun OnTarget(
    places: List<Place>,
    message: String? = null,
    aims: List<Place> = emptyList(),
    look: List<Place> = emptyList(),
    direction: ScrollDirection? = null,
) =
    BoxWithConstraints(Modifier.fillMaxSize().background(TargetApp)) {
        val scale = maxWidth.value / 360f
        val density = LocalDensity.current.density
        fun Place.area() = Area(x * scale * density, y * scale * density, (x + width) * scale * density, (y + height) * scale * density)
        places.forEach {
            Box(
                Modifier.offset((it.x * scale).dp, (it.y * scale).dp).size((it.width * scale).dp, (it.height * scale).dp)
                    .background(if (it === SEARCH) Color(0xFF1B6BEA) else Color.White, RoundedCornerShape(12.dp)),
                Alignment.Center,
            ) { Text(it.label, color = if (it === SEARCH) Color.White else Color(0xFF1F2023), style = DotoriType.body) }
        }
        if (OverlayStage.tori == null || OverlayStage.tori is StandIn) {
            val left = maxWidth - (DotoriTokens.TORI_BUTTON_DP + DotoriTokens.OVERLAY_SCREEN_MARGIN_DP).dp
            val top = maxHeight * SEAT_RATIO
            val seat = StandIn(
                Area(left.value * density, top.value * density, (left.value + DotoriTokens.TORI_BUTTON_DP) * density, (top.value + DotoriTokens.TORI_BUTTON_HEIGHT_DP) * density),
            )
            DisposableEffect(seat.box) {
                OverlayStage.enter(seat)
                onDispose { OverlayStage.leave(seat) }
            }
            val space = DotoriTokens.TORI_SHADOW_SPACE_DP
            AndroidView(
                factory = { ToriButtonView(it, onTap = {}, onGrab = {}, onMove = { _, _ -> }, onDrop = {}) },
                Modifier.offset(left - space.dp, top - space.dp)
                    .size((DotoriTokens.TORI_BUTTON_DP + space * 2).dp, (DotoriTokens.TORI_BUTTON_HEIGHT_DP + space * 2).dp),
            )
        }
        if (message != null) {
            val all = places.map { it.area() }
            val scene = HighlightScene(
                target = aims.firstOrNull()?.area(), message = message, neighbors = all, keepClear = all,
                also = aims.drop(1).map { it.area() }, look = look.map { it.area() }, direction = direction,
            )
            AndroidView(factory = { HighlightView(it, scene) }, Modifier.fillMaxSize())
        }
    }

private const val SEAT_RATIO = .72f
