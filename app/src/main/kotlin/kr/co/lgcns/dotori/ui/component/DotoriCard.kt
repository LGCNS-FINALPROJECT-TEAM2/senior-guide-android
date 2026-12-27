package kr.co.lgcns.dotori.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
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
import kotlin.math.min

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
 * 공통 카드. 다른 앱 위에서 묻거나 알릴 때 쓴다. 위에서부터 제목, 값이나 까닭, 버튼이고 토리가 카드 윗선에 앉는다.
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
 * @param offline 인터넷이 끊긴 카드(406). 토리의 색이 빠지고 끊김 표시가 붙는다. false로 바꾸면 돌아온다.
 * @param retryFailures 다시 시도가 안 된 횟수. 늘 때마다 토리가 고개를 젓는다.
 * @param dimmed 뒤에 딤([DotoriScrim])이 있는지. 딤 없이 띄우는 카드(402)는 false로 두면 넓은 그림자가 생긴다. 딤은 부르는 쪽이 그린다.
 * @param onClose 주면 오른쪽 위에 닫기가 생긴다. 아래에 이미 「닫기」 버튼이 있는 카드에는 주지 않는다.
 * @param rows 누르는 줄([ChoiceRow]). 제목 아래에 위에서부터 붙여 놓는다.
 */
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
    Layout(
        contents = listOf(
            { if (tori != null) SeatedTori(tori, offline, retryFailures) },
            { if (tori != null && offline) OfflineMark() },
            {
                Box(
                    Modifier
                        .cardSurface(colors, dimmed)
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
            toriBox?.place(0, 0)
            mark?.place(
                x = constraints.maxWidth / 2 + (seat * DotoriTokens.OFFLINE_MARK_SIDE_RATIO).toInt() - DotoriTokens.OFFLINE_MARK_RING_DP.dp.roundToPx(),
                y = seat - (DotoriTokens.OFFLINE_MARK_UP_DP + DotoriTokens.OFFLINE_MARK_RING_DP).dp.roundToPx(),
            )
            card.place(0, top)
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

/** 카드의 면: 그림자, 1dp 선, 둥근 모서리. 딤 위에서는 그림자를 작게 둔다(큰 그림자는 저사양 폰에서 느리다). */
internal fun Modifier.cardSurface(colors: DotoriColors, dimmed: Boolean): Modifier {
    val shadow = if (dimmed) {
        Shadow(
            radius = DotoriTokens.CARD_SHADOW_RADIUS_DP.dp, color = Color(DotoriTokens.CARD_SHADOW_ARGB),
            offset = DpOffset(0.dp, DotoriTokens.CARD_SHADOW_Y_DP.dp),
        )
    } else {
        Shadow(
            radius = DotoriTokens.CARD_LIFT_RADIUS_DP.dp, color = colors.cardLift,
            spread = DotoriTokens.CARD_LIFT_SPREAD_DP.dp, offset = DpOffset(0.dp, DotoriTokens.CARD_LIFT_Y_DP.dp),
        )
    }
    val edge = if (dimmed) Color(DotoriTokens.CARD_EDGE_ARGB) else colors.cardEdge
    return dropShadow(CardShape, shadow)
        .dropShadow(CardShape, Shadow(radius = 0.dp, color = edge, spread = 1.dp))
        .clip(CardShape)
        .background(colors.card)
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
        else -> DotoriTokens.CARD_PADDING_TOP_DP
    }
    Column(Modifier.fillMaxWidth().padding(start = side, end = side, top = top.dp, bottom = side)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = if (closable) DotoriTokens.CLOSE_TITLE_GAP_DP.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_LEADING_GAP_DP.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading?.invoke()
            SnugText(
                text = title.keepTogether(),
                style = when (kind) {
                    CardKind.Ask -> DotoriType.question
                    CardKind.Tell, CardKind.Dialog -> DotoriType.title
                    CardKind.Done -> DotoriType.titleLarge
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
                BodyText(body, Modifier.fillMaxWidth().padding(top = DotoriTokens.CARD_BODY_GAP_DP.dp))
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

/** 카드 안 오른쪽 위의 닫기. */
@Composable
internal fun CloseButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = LocalDotoriColors.current
    val name = stringResource(R.string.start_close)
    PressSurface(
        onClick = onClick,
        color = Color.Transparent,
        pressedColor = Color.Transparent,
        contentColor = colors.sub,
        modifier = modifier.padding(DotoriTokens.CLOSE_INSET_DP.dp).size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp).semantics { contentDescription = name },
        enabled = enabled,
        shape = CircleShape,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = null, Modifier.size(DotoriTokens.CLOSE_ICON_DP.dp))
        }
    }
}

/** 카드 윗선에 앉은 토리. 내려다보는 자세는 먼저 사용자를 본 뒤에 한 번 고개를 숙이고 멈춘다. */
@Composable
private fun SeatedTori(pose: ToriPose, offline: Boolean, shake: Int) {
    val moving = motionAllowed()
    var looked by remember { mutableStateOf(!moving) }
    LaunchedEffect(Unit) {
        delay(DotoriTokens.TORI_LOOK_DOWN_MS)
        looked = true
    }
    // Tori에 붙은 끊김 표시는 카드 뒤에 반쯤 가려지는 자리라 숨기고, 카드 윗선에 맞춘 것([OfflineMark])을 따로 놓는다.
    val hidden = LocalDotoriColors.current.copy(ink = Color.Transparent, card = Color.Transparent)
    CompositionLocalProvider(LocalDotoriColors provides hidden) {
        BoxWithConstraints(contentAlignment = Alignment.BottomCenter) {
            Tori(if (pose == ToriPose.Down && !looked) ToriPose.Calm else pose, maxHeight, offline = offline, shake = shake)
        }
    }
}

/** 토리 오른쪽 아래의 끊김 표시. 뜻은 카드의 글이 말하므로 TalkBack은 읽지 않는다. */
@Composable
private fun OfflineMark() {
    val colors = LocalDotoriColors.current
    Box(
        Modifier
            .size((DotoriTokens.OFFLINE_MARK_DP + DotoriTokens.OFFLINE_MARK_RING_DP * 2).dp)
            .background(colors.card, CircleShape)
            .padding(DotoriTokens.OFFLINE_MARK_RING_DP.dp)
            .background(colors.say, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, Modifier.size(DotoriTokens.OFFLINE_MARK_ICON_DP.dp), colors.onSay) }
}

private val previewValues = listOf(CardValue(ValueIcon.ARRIVAL, "대전 도착"), CardValue(ValueIcon.DATE, "내일 17일(목)"))

@Preview(name = "묻는 카드", widthDp = 360)
@Preview(name = "묻는 카드 200%", widthDp = 360, fontScale = 2f)
@Preview(name = "묻는 카드, 어두운 화면", widthDp = 360, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AskPreview() {
    DotoriTheme {
        DotoriCard("기차표 예매, 맞으세요?", values = previewValues, onClose = {}) { ChoiceButtons("수정하기", "네, 맞아요", onChoice = {}) }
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
