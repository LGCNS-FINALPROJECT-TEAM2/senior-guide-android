package kr.co.lgcns.dotori.ui.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/** 값의 종류마다 하나인 아이콘. 앱마다 새로 만들지 않는다. [slot]은 서버가 주는 `goal.slots`의 이름과 맞춘다. */
enum class ValueIcon(@param:DrawableRes val drawable: Int, vararg val slot: String) {
    DEPARTURE(R.drawable.ic_value_departure, "departure"),
    ARRIVAL(R.drawable.ic_value_arrival, "arrival"),
    DATE(R.drawable.ic_value_date, "date"),
    TIME(R.drawable.ic_value_time, "time"),
    PASSENGERS(R.drawable.ic_value_passengers, "passengers"),
    TRAIN_TYPE(R.drawable.ic_value_train_type, "train_type"),
    SEAT(R.drawable.ic_value_seat_class, "seat_class", "seat"),
    TICKET(R.drawable.ic_value_ticket, "ticket"),
    MENU(R.drawable.ic_value_menu, "menu"),
    GOODS(R.drawable.ic_value_goods, "goods"),
    ADDRESS(R.drawable.ic_value_address, "address"),
    STORE(R.drawable.ic_value_store, "store"),
    AMOUNT(R.drawable.ic_value_amount, "amount"),
    PHOTO(R.drawable.ic_value_photo, "photo"),
    RECIPIENT(R.drawable.ic_value_recipient, "recipient"),
    MESSAGE(R.drawable.ic_value_message, "message"),
    SEARCH(R.drawable.ic_value_search, "search");

    companion object {
        /** 모르는 이름이면 null. 그때는 아이콘 없이 글만 둔다. */
        fun of(name: String): ValueIcon? = entries.firstOrNull { name in it.slot }
    }
}

/**
 * 묻는 카드의 값 한 줄. [text]는 「대전 도착」처럼 이름표 없이도 무엇인지 알 수 있게 쓴다.
 * [changed]는 지난번에 확인한 값과 달라진 줄이다(313.7). 하나라도 있으면 그 줄만 크고 나머지는 본문 크기로 물러난다.
 */
@Immutable
data class CardValue(val icon: ValueIcon?, val text: String, val changed: Boolean = false)

/** 달라지지 않은 줄. 달라진 줄과 나란히 서도록 줄 높이와 자간의 비율은 같고, 크기만 본문(20)이다. */
private val QuietValue = DotoriType.title.copy(fontSize = DotoriTokens.BODY_SP.sp, fontWeight = FontWeight.Normal)

/**
 * 값의 줄. 카드에서 가장 큰 글이고 누를 수 없다. 줄끼리는 왼쪽을 맞추고 묶음은 카드 가운데에 둔다.
 * 폰 글자를 키워 값이 두 줄로 접히면 아이콘을 모두 빼고 글에 자리를 준다. 키우지 않은 폰에서는 하나가 길어 접혀도 아이콘을 남긴다.
 */
@Composable
internal fun ValueRows(values: List<CardValue>, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    val differs = values.any { it.changed }
    val many = values.size >= DotoriTokens.KEY_MANY_FROM
    val row = if (many) DotoriTokens.VALUE_ROW_MANY_HEIGHT_DP else DotoriTokens.VALUE_ROW_HEIGHT_DP
    Layout(
        contents = listOf(
            {
                values.forEach { value ->
                    if (value.icon == null) {
                        Spacer(Modifier.size(DotoriTokens.VALUE_ICON_DP.dp))
                    } else {
                        Icon(painterResource(value.icon.drawable), contentDescription = null, Modifier.size(DotoriTokens.VALUE_ICON_DP.dp), colors.iconValue)
                    }
                }
            },
            {
                values.forEach {
                    val quiet = differs && !it.changed
                    Text(it.text, color = if (quiet) colors.sub else colors.ink, style = if (quiet) QuietValue else if (many) DotoriType.keyMany else DotoriType.key)
                }
            },
        ),
        modifier = modifier,
    ) { (icons, texts), constraints ->
        val iconSpace = (DotoriTokens.VALUE_ICON_DP + DotoriTokens.VALUE_ICON_GAP_DP).dp.roundToPx()
        val roomy = values.any { it.icon != null } &&
            (fontScale <= 1f || texts.all { it.maxIntrinsicWidth(Constraints.Infinity) + iconSpace <= constraints.maxWidth })
        val start = if (roomy) iconSpace else 0
        val lines = texts.map { it.measure(Constraints(maxWidth = (constraints.maxWidth - start).coerceAtLeast(0))) }
        val marks = if (roomy) icons.map { it.measure(Constraints()) } else emptyList()
        val heights = lines.map { maxOf(it.height, row.dp.roundToPx()) }
        val gap = DotoriTokens.VALUE_ROW_GAP_DP.dp.roundToPx()
        layout(start + (lines.maxOfOrNull { it.width } ?: 0), heights.sum() + gap * (lines.size - 1).coerceAtLeast(0)) {
            var y = 0
            lines.forEachIndexed { i, line ->
                marks.getOrNull(i)?.let { it.placeRelative(0, y + (heights[i] - it.height) / 2) }
                line.placeRelative(start, y + (heights[i] - line.height) / 2)
                y += heights[i] + gap
            }
        }
    }
}

/**
 * 카드 안에서 누르는 줄. 고르는 줄(204.3의 앱 이름)과 할 일 줄(306의 「다시 듣기」)이 같은 모양이다.
 * 오른쪽 화살표가 누를 수 있다는 표시라, 누를 수 없는 값의 줄에는 쓰지 않는다. 면은 누르는 동안에만 보인다.
 * 줄마다 옅은 면을 깔면 아래의 보조 버튼과 같은 막대로 보인다.
 *
 * @param icon 할 일의 선 아이콘(24). INK로 물들인다.
 * @param appIcon 폰에 설치된 앱의 아이콘(44). 색과 모양을 그대로 둔다. 둘 다 주면 [appIcon]을 쓴다.
 */
@Composable
fun ChoiceRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    appIcon: Painter? = null,
) {
    val colors = LocalDotoriColors.current
    PressSurface(onClick, colors.soft.copy(alpha = 0f), colors.soft, colors.ink, modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .heightIn(min = DotoriTokens.CHOICE_ROW_HEIGHT_DP.dp)
                .padding(start = DotoriTokens.CHOICE_ROW_PADDING_START_DP.dp)
                .padding(vertical = DotoriTokens.CHOICE_ROW_PADDING_Y_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (appIcon != null) {
                Image(appIcon, contentDescription = null, Modifier.size(DotoriTokens.ROW_APP_ICON_DP.dp))
                Spacer(Modifier.width(DotoriTokens.ROW_APP_ICON_GAP_DP.dp))
            } else if (icon != null) {
                Icon(icon, contentDescription = null, Modifier.size(DotoriTokens.ROW_ICON_DP.dp))
                Spacer(Modifier.width(DotoriTokens.ROW_ICON_GAP_DP.dp))
            }
            Text(label, Modifier.weight(1f), style = DotoriType.row)
            Icon(painterResource(R.drawable.ic_go), contentDescription = null, Modifier.size(DotoriTokens.ROW_ARROW_DP.dp), colors.faint)
        }
    }
}

private val CandidateShades = listOf(
    Shade(DotoriTokens.CANDIDATE_SHADOW_Y_DP, DotoriTokens.CANDIDATE_SHADOW_RADIUS_DP, DotoriTokens.CANDIDATE_SHADOW_ARGB),
    Shade(DotoriTokens.ACTION_2_SHADOW_Y_DP, DotoriTokens.ACTION_2_SHADOW_RADIUS_DP, DotoriTokens.ACTION_2_SHADOW_ARGB),
)
private val CandidateLook = SurfaceLook(CandidateShades, SecondaryShades) { it.action2Line }

/**
 * 여럿 가운데 하나를 고르는 버튼(204.3 · 404.3). 값이 있던 자리에 같은 무게로 놓는다. 하나를 진하게 하면 권하는 것으로 보인다.
 * [appIcon]은 폰에 설치된 앱의 아이콘(44)이고, 없으면 이름을 가운데에 둔다.
 */
@Composable
internal fun CandidateButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, appIcon: Painter? = null) {
    val colors = LocalDotoriColors.current
    PressSurface(
        onClick, if (colors.dark) colors.action2 else colors.card, colors.action2Pressed, colors.ink,
        modifier.fillMaxWidth().heightIn(min = DotoriTokens.CANDIDATE_HEIGHT_DP.dp), shape = CircleShape, look = CandidateLook,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(
                start = (if (appIcon == null) DotoriTokens.CANDIDATE_PADDING_END_DP else DotoriTokens.CANDIDATE_PADDING_START_DP).dp,
                end = DotoriTokens.CANDIDATE_PADDING_END_DP.dp, top = DotoriTokens.CANDIDATE_PADDING_Y_DP.dp, bottom = DotoriTokens.CANDIDATE_PADDING_Y_DP.dp,
            ),
            horizontalArrangement = if (appIcon == null) Arrangement.Center else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (appIcon != null) {
                Image(appIcon, contentDescription = null, Modifier.size(DotoriTokens.ROW_APP_ICON_DP.dp))
                Spacer(Modifier.width(DotoriTokens.CANDIDATE_ICON_GAP_DP.dp))
            }
            Text(label, style = DotoriType.keyMany)
        }
    }
}

/**
 * 읽는 중. 값이나 까닭이 들어올 줄과 높이가 같아서, 글이 오면 그 자리에 들어가고 카드의 높이는 그대로다.
 * 무엇을 하고 있는지는 카드의 제목이 말하므로 TalkBack은 읽지 않는다.
 *
 * @param large true면 값의 줄([ValueRows])처럼 동그라미(아이콘 자리)와 막대, false면 본문의 줄 높이에 막대만 둔다.
 */
@Composable
internal fun LoadingBars(rows: Int, large: Boolean, modifier: Modifier = Modifier) {
    val glint = if (motionAllowed()) {
        rememberInfiniteTransition(label = "loading")
            .animateFloat(0f, 1f, infiniteRepeatable(tween(DotoriTokens.LOADING_MS, easing = LinearEasing)), label = "glint")
    } else {
        null
    }
    val soft = LocalDotoriColors.current.soft
    val quiet = modifier.clearAndSetSemantics {}
    if (large) {
        Column(quiet, Arrangement.spacedBy(DotoriTokens.VALUE_ROW_GAP_DP.dp)) {
            repeat(rows) { i ->
                Row(Modifier.height(DotoriTokens.VALUE_ROW_HEIGHT_DP.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(DotoriTokens.VALUE_ICON_DP.dp).background(soft, CircleShape))
                    Spacer(Modifier.width(DotoriTokens.VALUE_ICON_GAP_DP.dp))
                    val width = DotoriTokens.LOADING_VALUE_WIDTHS_DP[i % DotoriTokens.LOADING_VALUE_WIDTHS_DP.size]
                    LoadingBar(glint, Modifier.size(width.dp, DotoriTokens.LOADING_VALUE_BAR_DP.dp))
                }
            }
        }
    } else {
        Column(quiet.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            repeat(rows) { i ->
                val width = DotoriTokens.LOADING_BODY_WIDTH_RATIOS[i % DotoriTokens.LOADING_BODY_WIDTH_RATIOS.size]
                Box(Modifier.fillMaxWidth(width).height(DotoriTokens.LOADING_BODY_ROW_DP.dp), contentAlignment = Alignment.Center) {
                    LoadingBar(glint, Modifier.fillMaxWidth().height(DotoriTokens.LOADING_BODY_BAR_DP.dp))
                }
            }
        }
    }
}

/** 옅은 막대 하나. 옅은 빛이 왼쪽 밖에서 오른쪽 밖으로 지나간다. [glint]가 null이면 멈춰 있다. */
@Composable
private fun LoadingBar(glint: State<Float>?, modifier: Modifier) {
    val colors = LocalDotoriColors.current
    Box(
        modifier.clip(RoundedCornerShape(DotoriTokens.LOADING_BAR_CORNER_DP.dp)).drawBehind {
            drawRect(colors.soft)
            val at = glint?.value ?: return@drawBehind
            val x = size.width * (2f * at - .5f)
            val half = size.width * GLINT_HALF
            drawRect(Brush.horizontalGradient(listOf(colors.soft, colors.softPressed, colors.soft), x - half, x + half))
        },
    )
}

private const val GLINT_HALF = .6f
