package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriColors
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/** 카드의 윗선. 그 위에는 토리만 있다. 다른 앱 위의 창이 토리의 양옆을 비워 둘 때 읽는다. */
internal val CardTop = HorizontalAlignmentLine(::min)

/** 카드의 종류. 무엇이 카드에서 가장 큰지가 다르다. */
enum class CardKind {
    /** 묻는 카드. 묻는 말은 작게, 확인할 값이 가장 크게(204 · 206 · 313). */
    Ask,

    /** 알리는 카드. 제목과 까닭(306 · 307 · 310 · 315 · 402 · 404 · 406 · 503). */
    Tell,

    /** 끝난 카드. 제목과 토리가 가장 크게(501). */
    Done,

    /** 도토리 앱 안의 다이얼로그([DotoriDialog]). 토리가 앉지 않아 위아래를 조금 더 비운다(110.20 · 114). */
    Dialog,
}

/**
 * 공통 카드. 다른 앱 위에서 묻거나 알릴 때 쓴다. 위에서부터 제목, 값이나 까닭, 버튼이고 토리가 카드 위쪽 끝에 걸터앉는다.
 * 가장 큰 글은 하나다: 값이 있으면 값, 없으면 제목. 뒤 앱을 흐릴 수 있으면([LocalGlass]) 뒤의 색이 은은히 비치는 맑은 면이 된다.
 * 숫자와 색은 [DotoriTokens]에 있다. 화면 끝에서의 여백 [DotoriTokens.OVERLAY_SCREEN_MARGIN_DP]는 부르는 쪽이 [modifier]로 준다.
 *
 * 자리가 모자라면 토리를 줄이고, 그래도 모자라면 토리를 빼고, 그래도 모자라면 가운데(값 · 까닭 · 줄)만 카드 안에서 스크롤한다.
 * 제목과 버튼은 늘 보인다.
 *
 * @param body 까닭. [values]와 함께 주면 값 아래에 온다.
 * @param maxHeight 카드와 토리를 더한 높이의 상한. 주지 않으면 부모가 허락하는 만큼 쓴다.
 * @param leading 제목 앞에 둘 그림. 지금 쓰는 카드는 없다(206의 앱 아이콘은 12/27에 뺐다).
 * @param values 확인할 값. 주면 묻는 카드가 된다.
 * @param loadingRows 읽는 중에 옅은 막대로 보일 줄 수. [kind]가 [CardKind.Ask]면 값의 줄, 아니면 까닭의 줄 높이라
 *   글이 와도 카드의 높이가 그대로다.
 * @param tori 토리의 자세. null이면 토리를 두지 않는다. [ToriPose.Down]은 사용자를 한 번 본 뒤 아래를 내려다본다.
 * @param offline 인터넷이 끊긴 카드(406). 토리의 오른쪽 위에 끊김 표시가 나온다. false로 바꾸면 사라진다.
 * @param retryFailures 다시 시도가 안 된 횟수. 늘 때마다 토리가 고개를 젓는다.
 * @param dimmed 뒤에 딤([DotoriScrim])이 있는지. 지금은 모양이 같다. 부르는 쪽을 고치지 않게 자리만 남겼다. 딤은 부르는 쪽이 그린다.
 * @param onClose 주면 오른쪽 위에 닫기가 생긴다. 아래에 이미 「닫기」 버튼이 있는 카드에는 주지 않는다.
 * @param rows 누르는 줄([ChoiceRow]). 제목 아래에 위에서부터 붙여 놓는다.
 */
@Suppress("UNUSED_PARAMETER")
@Composable
fun DotoriCard(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    maxHeight: Dp? = null,
    leading: (@Composable () -> Unit)? = null,
    values: List<CardValue> = emptyList(),
    kind: CardKind = if (values.isEmpty()) CardKind.Tell else CardKind.Ask,
    loadingRows: Int = 0,
    tori: ToriPose? = ToriPose.Down,
    offline: Boolean = false,
    retryFailures: Int = 0,
    dimmed: Boolean = true,
    onClose: (() -> Unit)? = null,
    rows: (@Composable ColumnScope.() -> Unit)? = null,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val colors = LocalDotoriColors.current
    val screen = LocalWindowInfo.current.containerSize.height
    val enter = rememberEnter()
    val glass = LocalGlass.current
    Layout(
        contents = listOf(
            { if (tori != null) SeatedTori(tori, retryFailures) },
            { if (tori != null && offline) OfflineSign() },
            {
                Box(
                    Modifier
                        .cardSurface(colors, glass)
                        .semantics { isTraversalGroup = true; paneTitle = title },
                ) {
                    // 색을 정하지 않고 넣은 글(actions · rows · leading)도 어두운 카드에서 보이게 한다.
                    CompositionLocalProvider(LocalContentColor provides colors.ink) {
                        CardContent(title, body, leading, values, kind, loadingRows, closable = onClose != null, rows, actions)
                    }
                    // 닫기는 눈에는 맨 위지만 맨 끝에 읽는다. 누르는 줄이 있는 카드(306)에서는 아래의 「끝내기」보다 먼저 읽는다.
                    if (onClose != null) CloseButton(onClose, Modifier.align(Alignment.TopEnd).semantics { traversalIndex = if (rows == null) 2f else .5f })
                }
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .ignoreEarlyPress()
            .rise(enter),
    ) { (seats, marks, cards), constraints ->
        val parent = if (constraints.hasBoundedHeight) constraints.maxHeight else (screen * DotoriTokens.CARD_MAX_HEIGHT_RATIO).toInt()
        val room = minOf(maxHeight?.roundToPx() ?: parent, parent)
        val card = cards.first().measure(Constraints.fixedWidth(constraints.maxWidth).copy(maxHeight = room))
        val overlap = DotoriTokens.CARD_TORI_OVERLAP_DP.dp.roundToPx()
        val full = if (kind == CardKind.Done) DotoriTokens.CARD_TORI_DONE_DP else DotoriTokens.CARD_TORI_DP
        val seat = if (seats.isEmpty()) 0 else CardLayout.seat(card.height, room, overlap, listOf(full, DotoriTokens.CARD_TORI_SMALL_DP).map { it.dp.roundToPx() })
        val top = (seat - overlap).coerceAtLeast(0)
        val toriBox = if (seat > 0) seats.first().measure(Constraints.fixed(constraints.maxWidth, seat)) else null
        val mark = if (seat > 0) marks.firstOrNull()?.measure(Constraints()) else null
        layout(constraints.maxWidth, top + card.height, mapOf(CardTop to top)) {
            card.place(0, top)
            toriBox?.place(0, 0)
            mark?.place(
                x = constraints.maxWidth / 2 + (DotoriTokens.SIGN_RIGHT_DP * seat / full).toInt() - mark.width / 2,
                y = seat - (DotoriTokens.SIGN_UP_DP * seat / full).toInt() - mark.height / 2,
            )
        }
    }
}

internal val EaseOut = CubicBezierEasing(DotoriTokens.EASE_X1, DotoriTokens.EASE_Y1, DotoriTokens.EASE_X2, DotoriTokens.EASE_Y2)

/** 처음 나올 때 [ms] 동안 한 번 0에서 1로. 폰에서 애니메이션을 껐거나 미리보기면 처음부터 1이다. */
@Composable
internal fun rememberEnter(ms: Int = DotoriTokens.CARD_ENTER_MS): () -> Float {
    val moving = motionAllowed()
    val value = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) { value.animateTo(1f, tween(ms, easing = EaseOut)) }
    return { value.value }
}

/** 조금 아래에서 제자리로 떠오른다. [enter]는 [rememberEnter]가 주는 0 ~ 1이다. */
internal fun Modifier.rise(enter: () -> Float): Modifier = graphicsLayer {
    alpha = enter()
    translationY = (1f - enter()) * DotoriTokens.CARD_ENTER_SHIFT_DP.dp.toPx()
}

private val CardShape = RoundedCornerShape(DotoriTokens.CARD_CORNER_DP.dp)

/** 뒤 앱을 흐리고 있으면 true. 그때만 카드가 비친다. 다른 앱 위의 카드 창([kr.co.lgcns.dotori.interaction.overlay.CardStage])이 정한다. */
internal val LocalGlass = staticCompositionLocalOf { false }

private val CardShades = listOf(
    Shade(DotoriTokens.CARD_LIFT_Y_DP, DotoriTokens.CARD_LIFT_RADIUS_DP, DotoriTokens.CARD_LIFT_ARGB),
    Shade(DotoriTokens.CARD_SHADOW_Y_DP, DotoriTokens.CARD_SHADOW_RADIUS_DP, DotoriTokens.CARD_SHADOW_ARGB),
)

/** 카드의 면: 그림자, 둥근 모서리, 면. [glass]이고 밝은 화면이면 위에서 아래로 조금 더 비치는 흰 면에 안쪽 흰 선을 두른다. */
internal fun Modifier.cardSurface(colors: DotoriColors, glass: Boolean = false): Modifier {
    val base = outerShadow(CardShape, if (colors.dark) emptyList() else CardShades).clip(CardShape)
    if (!glass || colors.dark) return base.background(colors.card)
    return base
        .background(Brush.verticalGradient(listOf(Color(DotoriTokens.GLASS_TOP_ARGB), Color(DotoriTokens.GLASS_BOTTOM_ARGB))))
        .border(DotoriTokens.GLASS_EDGE_DP.dp, Color(DotoriTokens.GLASS_EDGE_ARGB), CardShape)
}

@Composable
private fun CardContent(
    title: String,
    body: String?,
    leading: (@Composable () -> Unit)?,
    values: List<CardValue>,
    kind: CardKind,
    loadingRows: Int,
    closable: Boolean,
    rows: (@Composable ColumnScope.() -> Unit)?,
    actions: (@Composable ColumnScope.() -> Unit)?,
) {
    val colors = LocalDotoriColors.current
    val side = DotoriTokens.CARD_PADDING_DP.dp
    val top = when (kind) {
        CardKind.Done -> DotoriTokens.CARD_DONE_PADDING_TOP_DP
        CardKind.Dialog -> DotoriTokens.DIALOG_PADDING_TOP_DP
        else -> when {
            !closable -> DotoriTokens.CARD_PADDING_TOP_DP
            kind == CardKind.Ask -> DotoriTokens.CARD_PADDING_TOP_CLOSE_DP
            else -> DotoriTokens.CARD_PADDING_TOP_CLOSE_TELL_DP
        }
    }
    // 버튼은 누르는 자리가 위아래로 2씩 넓다. 보이는 여백이 토큰과 같게 그만큼 뺀다.
    val bottom = if (actions == null) side else side - ButtonSpill
    Column(Modifier.fillMaxWidth().padding(start = side, end = side, top = top.dp, bottom = bottom)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_LEADING_GAP_DP.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            SnugText(
                text = title.keepTogether(),
                style = when (kind) {
                    CardKind.Ask -> DotoriType.question
                    CardKind.Tell, CardKind.Done -> DotoriType.key
                    CardKind.Dialog -> DotoriType.title
                },
                modifier = Modifier.weight(1f, fill = false).semantics(mergeDescendants = true) { heading() },
                color = if (kind == CardKind.Ask) colors.sub else colors.ink,
            )
        }
        Column(
            modifier = Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (loadingRows > 0) {
                val large = kind == CardKind.Ask
                LoadingBars(loadingRows, large, Modifier.padding(top = if (large) DotoriTokens.CARD_VALUES_GAP_DP.dp else DotoriTokens.CARD_BODY_GAP_DP.dp))
            }
            if (values.isNotEmpty()) ValueRows(values, Modifier.padding(top = DotoriTokens.CARD_VALUES_GAP_DP.dp))
            if (!body.isNullOrBlank()) {
                BodyText(body, Modifier.fillMaxWidth().padding(top = DotoriTokens.CARD_BODY_GAP_DP.dp), DotoriType.cardBody)
            }
            if (rows != null) {
                Column(Modifier.fillMaxWidth().padding(top = DotoriTokens.CARD_ROWS_GAP_DP.dp)) { rows() }
            }
        }
        if (actions != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = (if (kind == CardKind.Dialog) DotoriTokens.DIALOG_ACTIONS_GAP_DP else DotoriTokens.CARD_ACTIONS_GAP_DP).dp)
                    .semantics { isTraversalGroup = true; traversalIndex = 1f },
                verticalArrangement = Arrangement.spacedBy(DotoriTokens.STACKED_BUTTON_GAP_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { actions() }
        }
    }
}

/** 카드 안 오른쪽 위의 닫기. 보이는 높이는 40, 누르는 자리는 56이다. */
@Composable
internal fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = LocalDotoriColors.current
    val spill = ((DotoriTokens.MIN_TOUCH_TARGET_DP - DotoriTokens.CLOSE_HEIGHT_DP) / 2).dp
    val inset = DotoriTokens.CLOSE_INSET_DP.dp
    PressSurface(
        onClick = onClick, color = colors.action2, pressedColor = colors.action2Pressed, contentColor = colors.ink,
        modifier = modifier.padding(top = inset - spill, end = inset - spill).heightIn(min = DotoriTokens.MIN_TOUCH_TARGET_DP.dp),
        enabled = enabled, shape = CircleShape, look = SecondaryLook, spill = PaddingValues(spill),
    ) {
        Box(Modifier.padding(horizontal = spill + DotoriTokens.CLOSE_PADDING_DP.dp), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.start_close), style = DotoriType.label)
        }
    }
}

/** 카드 위쪽 끝에 걸터앉은 토리. 내려다보는 자세는 먼저 사용자를 본 뒤에 한 번 고개를 숙이고 멈춘다. */
@Composable
private fun SeatedTori(pose: ToriPose, shake: Int) {
    val moving = motionAllowed()
    val dark = LocalDotoriColors.current.dark
    var looked by remember { mutableStateOf(!moving) }
    LaunchedEffect(Unit) {
        delay(DotoriTokens.TORI_LOOK_DOWN_MS)
        looked = true
    }
    BoxWithConstraints(Modifier.drawBehind { if (!dark) foot() }, contentAlignment = Alignment.BottomCenter) {
        Tori(if (pose == ToriPose.Down && !looked) ToriPose.Calm else pose, maxHeight, shake = shake)
    }
}

/** 토리의 발밑 그늘. 떠 있지 않고 앉아 있게 보인다. */
private fun DrawScope.foot() {
    val radius = DotoriTokens.FOOT_WIDTH_DP.dp.toPx() / 2
    val center = Offset(size.width / 2, size.height)
    val shade = Color(DotoriTokens.FOOT_ARGB)
    scale(1f, DotoriTokens.FOOT_HEIGHT_DP / DotoriTokens.FOOT_WIDTH_DP, center) {
        drawCircle(Brush.radialGradient(listOf(shade, shade.copy(alpha = 0f)), center, radius), radius, center)
    }
}

/** 토리의 오른쪽 위에 나오는 끊김 표시: 흰 말풍선에 깍정이 색. 뜻은 카드의 글이 말하므로 TalkBack은 읽지 않는다. */
@Composable
private fun OfflineSign() {
    val bubble = remember { PathParser().parsePathString(SIGN_PATH).toPath() }
    Box(
        Modifier.size(DotoriTokens.SIGN_WIDTH_DP.dp, DotoriTokens.SIGN_HEIGHT_DP.dp).drawBehind {
            val unit = size.width / SIGN_WIDTH
            withTransform({ translate(size.width / 2, size.height / 2 - SIGN_CENTER * unit); scale(unit, unit, Offset.Zero) }) {
                translate(top = 16f) { scale(1.05f, 1.05f, Offset.Zero) { drawPath(bubble, Color(DotoriTokens.INK_ARGB), alpha = .07f) } }
                translate(top = 7f) { scale(1.02f, 1.02f, Offset.Zero) { drawPath(bubble, Color(DotoriTokens.INK_ARGB), alpha = .10f) } }
                drawPath(bubble, Color(DotoriTokens.BUBBLE_ARGB))
            }
        },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, Modifier.offset(y = (-2).dp).size(DotoriTokens.SIGN_ICON_DP.dp), Color(DotoriTokens.ICON_VALUE_ARGB)) }
}

/** 말풍선의 윤곽. 가운데가 (0, 0)이고 꼬리는 왼쪽 아래의 토리를 향한다. 너비 [SIGN_WIDTH], 세로 가운데 [SIGN_CENTER]. */
private const val SIGN_PATH = "M-144 -4C-144 -84 -84 -134 0 -134S144 -84 144 -4S84 124 0 124C-20 124 -38 121 -56 115C-78 140 -112 160 -152 164C-134 142 -122 116 -118 86C-134 62 -144 32 -144 -4Z"
private const val SIGN_WIDTH = 296f
private const val SIGN_CENTER = 15f

private val previewValues = listOf(CardValue(ValueIcon.ARRIVAL, "대전 도착"), CardValue(ValueIcon.DATE, "내일 17일(목)"))

@Preview(name = "묻는 카드", widthDp = 360)
@Preview(name = "묻는 카드 200%", widthDp = 360, fontScale = 2f)
@Preview(name = "묻는 카드, 어두운 화면", widthDp = 360, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AskPreview() {
    DotoriTheme {
        DotoriCard("기차표 예매, 맞으세요?", values = previewValues, onClose = {}) { ChoiceButtons("수정하기", "네, 맞아요", onChoice = {}, check = true) }
    }
}

@Preview(name = "알리는 카드, 인터넷 끊김", widthDp = 360)
@Composable
private fun OfflinePreview() {
    DotoriTheme {
        DotoriCard("지금 연결이 안 돼요", body = "인터넷이 연결되면 이어서 도와드릴게요", tori = ToriPose.Lost, offline = true) {
            ChoiceButtons("끝내기", "다시 해 보기", onChoice = {})
        }
    }
}

@Preview(name = "끝난 카드", widthDp = 360)
@Composable
private fun DonePreview() {
    DotoriTheme {
        DotoriCard("다 됐어요", body = "대전 가는 표가 나왔어요", kind = CardKind.Done, tori = ToriPose.Joy) { SingleButton("닫기", onClick = {}) }
    }
}
