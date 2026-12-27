package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

private val strongName = DotoriType.row.copy(fontWeight = FontWeight.Bold)

/**
 * 줄의 바깥: 최소 높이와 안쪽 여백. 앞에 [leading](아이콘 · 앱 아이콘)이 있으면 이름과의 사이를 띄운다.
 * [noted]는 아래에 설명이 이어지는 줄이라 위아래를 부르는 쪽이 비운다.
 */
@Composable
private fun RowFrame(
    leading: (@Composable () -> Unit)?,
    end: Float = DotoriTokens.SETTING_ROW_PADDING_DP,
    noted: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .then(if (noted) Modifier else Modifier.heightIn(min = DotoriTokens.SETTING_ROW_HEIGHT_DP.dp).padding(vertical = DotoriTokens.SETTING_ROW_PADDING_Y_DP.dp))
        .padding(start = DotoriTokens.SETTING_ROW_PADDING_DP.dp, end = end.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (leading != null) {
        leading()
        Gap()
    }
    content()
}

@Composable
private fun RowScope.Gap(dp: Float = DotoriTokens.ROW_ICON_GAP_DP) = Spacer(Modifier.width(dp.dp))

/**
 * 설정 한 줄. 이름은 왼쪽, 지금 값은 오른쪽이라 들어가 보지 않아도 상태를 안다. TalkBack은 「소리, 보통」으로 이어 읽는다.
 * 화살표가 누를 수 있다는 표시다. 보기만 하는 줄(「로그인 방법」)에는 [onClick]을 주지 않는다.
 *
 * @param strong 첫 줄의 사람 이름처럼 다른 줄보다 먼저 보일 이름이면 true.
 * @param leading 이름 앞의 그림. [RowIcon] · [RowAppIcon]을 쓴다.
 */
@Composable
fun SettingRow(
    name: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    strong: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val colors = LocalDotoriColors.current
    val style = if (strong) strongName else DotoriType.row
    if (onClick == null) {
        Box(modifier.semantics(mergeDescendants = true) {}) { RowFrame(leading) { NameAndValue(name, style, value, Modifier.weight(1f)) } }
        return
    }
    PressSurface(onClick, colors.soft.copy(alpha = 0f), colors.soft, colors.ink, modifier.fillMaxWidth(), shape = RectangleShape) {
        RowFrame(leading, end = DotoriTokens.SETTING_ROW_PADDING_DP - DotoriTokens.SETTING_ARROW_OUT_DP) {
            NameAndValue(name, style, value, Modifier.weight(1f))
            Gap(DotoriTokens.SETTING_ARROW_GAP_DP)
            Icon(painterResource(R.drawable.ic_go), contentDescription = null, Modifier.size(DotoriTokens.ROW_ARROW_DP.dp), colors.faint)
        }
    }
}

/** 이름과 오른쪽 값. 글자를 키워 한 줄에 안 들어가면 [RowFit]의 차례로 접는다. */
@Composable
private fun NameAndValue(name: String, style: TextStyle, value: String?, modifier: Modifier) {
    val colors = LocalDotoriColors.current
    val shown = name.keepTogether()
    val nameWord = widestWord(shown, style)
    val valueWord = widestWord(value.orEmpty(), DotoriType.note)
    Layout(
        contents = listOf(
            { Text(shown, color = colors.ink, style = style) },
            { if (value != null) Text(value, color = colors.sub, style = DotoriType.note, textAlign = TextAlign.End) },
        ),
        modifier = modifier,
    ) { (names, values), constraints ->
        val width = constraints.maxWidth
        val left = names.first()
        val right = values.firstOrNull()
        val gap = DotoriTokens.ROW_ICON_GAP_DP.dp.roundToPx()
        val leftWidth = left.maxIntrinsicWidth(Constraints.Infinity)
        val rightWidth = right?.maxIntrinsicWidth(Constraints.Infinity) ?: 0
        val fit = if (right == null) RowFit.BELOW else RowFit.of(leftWidth, nameWord, rightWidth, valueWord, gap, width)
        val v = right?.measure(Constraints(maxWidth = if (fit == RowFit.VALUE_WRAPS) width - gap - leftWidth else minOf(rightWidth, width)))
        val n = left.measure(Constraints(maxWidth = if (fit == RowFit.BELOW || v == null) width else width - gap - v.width))
        if (fit == RowFit.BELOW) {
            layout(width, n.height + (v?.height ?: 0)) {
                n.placeRelative(0, 0)
                v?.placeRelative(0, n.height)
            }
        } else {
            val height = maxOf(n.height, v?.height ?: 0)
            layout(width, height) {
                n.placeRelative(0, (height - n.height) / 2)
                v?.placeRelative(width - v.width, (height - v.height) / 2)
            }
        }
    }
}

/** 가장 긴 낱말의 너비(px). 이보다 좁은 자리에서는 낱말 가운데에서 줄이 바뀐다. */
@Composable
private fun widestWord(text: String, style: TextStyle): Int {
    val measurer = rememberTextMeasurer()
    return remember(text, style, measurer) { text.split(' ').maxOf { measurer.measure(it, style).size.width } }
}

/**
 * 켜고 끄는 한 줄. 줄 전체가 눌리고, TalkBack은 「코레일+, 켜짐, 스위치」 하나로 읽는다. [name]은 켰을 때 하는 일로 쓴다.
 * 색만으로는 켜진 것인지 알기 어려워 「켜짐」 · 「꺼짐」을 글로도 붙인다. 글자를 많이 키우면 그 글을 이름 아래로 내려,
 * 긴 앱 이름이 스위치를 화면 밖으로 밀지 않게 한다.
 *
 * @param description 이름 아래의 설명. 주면 이름이 굵어진다.
 */
@Composable
fun SwitchRow(
    name: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = LocalDotoriColors.current
    val state = stringResource(if (checked) R.string.design_on else R.string.design_off)
    val below = description == null && LocalDensity.current.fontScale >= DotoriTokens.SETTING_LARGE_SCALE
    val stateText = @Composable { Text(state, Modifier.clearAndSetSemantics {}, colors.sub, style = DotoriType.small) }
    Column(
        modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .semantics { stateDescription = state }
            .padding(vertical = if (description == null) 0.dp else DotoriTokens.SETTING_NOTE_ROW_PADDING_Y_DP.dp),
    ) {
        RowFrame(leading, noted = description != null) {
            Column(Modifier.weight(1f)) {
                Text(name.keepTogether(), color = colors.ink, style = if (description == null) DotoriType.row else strongName)
                if (below) stateText()
            }
            Gap()
            if (!below) {
                stateText()
                Gap(DotoriTokens.SETTING_STATE_GAP_DP)
            }
            SwitchMark(checked)
        }
        if (description != null) {
            val start = DotoriTokens.SETTING_ROW_PADDING_DP + if (leading == null) 0f else DotoriTokens.ROW_ICON_DP + DotoriTokens.ROW_ICON_GAP_DP
            Text(
                text = description.keepTogether(),
                modifier = Modifier.padding(start = start.dp, end = DotoriTokens.SETTING_ROW_PADDING_DP.dp, top = DotoriTokens.SETTING_NOTE_GAP_DP.dp),
                color = colors.sub,
                style = DotoriType.note,
            )
        }
    }
}

/** 지울 수 있는 한 줄(110.11). 줄은 눌리지 않고 「지우기」만 눌린다. TalkBack은 무엇을 지우는지까지 읽는다. */
@Composable
fun DeleteRow(name: String, onDelete: () -> Unit, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) = Box(modifier) {
    RowFrame(leading) {
        Text(name.keepTogether(), Modifier.weight(1f), LocalDotoriColors.current.ink, style = DotoriType.spoken)
        Gap()
        DotoriSmallButton(stringResource(R.string.design_delete), onDelete, spoken = stringResource(R.string.design_delete_item, name))
    }
}

/** 줄 앞의 선 아이콘(24). */
@Composable
fun RowIcon(painter: Painter) = Icon(painter, contentDescription = null, Modifier.size(DotoriTokens.ROW_ICON_DP.dp), LocalDotoriColors.current.ink)

/** 줄 앞의 앱 아이콘(44). 폰에 설치된 그림이라 색과 모양을 그대로 둔다. 그림을 못 읽었으면 같은 자리를 옅게 채워 이름의 자리를 지킨다. */
@Composable
fun RowAppIcon(painter: Painter?) {
    val size = Modifier.size(DotoriTokens.ROW_APP_ICON_DP.dp)
    if (painter != null) Image(painter, contentDescription = null, size) else AppIconPlace(size)
}

@Composable
private fun AppIconPlace(modifier: Modifier) =
    Spacer(modifier.background(LocalDotoriColors.current.soft, RoundedCornerShape(DotoriTokens.APP_ICON_CORNER_DP.dp)))

/** 묶음 사이. 상자로 싸지 않고 간격과 가는 선 하나로 나눈다. */
@Composable
fun GroupLine() {
    val line = LocalDotoriColors.current.line
    Spacer(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = DotoriTokens.SETTING_ROW_PADDING_DP.dp)
            .height((DotoriTokens.SETTING_GROUP_GAP_DP * 2).dp)
            .drawBehind { drawRect(line, Offset(0f, center.y), Size(size.width, DotoriTokens.SETTING_GROUP_LINE_DP.dp.toPx())) },
    )
}

/** 묶음의 이름(「못 끝낸 일」). */
@Composable
fun GroupTitle(text: String) = Text(
    text = text,
    modifier = Modifier
        .padding(horizontal = DotoriTokens.SETTING_ROW_PADDING_DP.dp)
        .padding(top = DotoriTokens.GROUP_TITLE_TOP_DP.dp, bottom = DotoriTokens.GROUP_TITLE_BOTTOM_DP.dp)
        .semantics { heading() },
    color = LocalDotoriColors.current.ink,
    style = DotoriType.smallStrong,
)

/** 앱 목록을 읽는 중. 실제 줄과 같은 자리에 옅은 아이콘과 이름 막대를 둔다. TalkBack은 막대 대신 [label]을 한 번 읽는다. */
@Composable
fun LoadingAppRows(label: String) = Column(Modifier.clearAndSetSemantics { contentDescription = label; liveRegion = LiveRegionMode.Polite }) {
    val soft = LocalDotoriColors.current.soft
    DotoriTokens.LOADING_APP_WIDTHS_DP.forEach { width ->
        RowFrame(leading = { AppIconPlace(Modifier.size(DotoriTokens.ROW_APP_ICON_DP.dp)) }) {
            Spacer(Modifier.size(width.dp, DotoriTokens.LOADING_BODY_BAR_DP.dp).background(soft, RoundedCornerShape(DotoriTokens.LOADING_BAR_CORNER_DP.dp)))
        }
    }
}

@Preview(name = "설정 줄", widthDp = 360)
@Preview(name = "설정 줄 200%", widthDp = 360, fontScale = 2f)
@Preview(name = "설정 줄, 좁은 폰 200%", widthDp = 320, fontScale = 2f)
@Composable
private fun RowsPreview() {
    DotoriTheme {
        Column(Modifier.background(LocalDotoriColors.current.background)) {
            SettingRow("영희님", value = "카카오로 로그인", strong = true, onClick = {})
            SettingRow("로그인 방법", value = "카카오", leading = { RowIcon(painterResource(R.drawable.ic_setting_login)) })
            GroupLine()
            SwitchRow("NH스마트뱅킹", checked = false, onCheckedChange = {}, leading = { RowAppIcon(null) })
            SwitchRow("외부 인공지능 이용", true, {}, description = "끄면 안내를 받을 수 없어요", leading = { RowIcon(painterResource(R.drawable.ic_setting_ai)) })
            DeleteRow("내일 대전 가는 기차표 예매해 줘", onDelete = {}, leading = { RowAppIcon(null) })
        }
    }
}
