package kr.co.lgcns.dotori.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPose

internal val basicPages = SampleGroup("토큰 · 글꼴 · 테마") {
    state("색", "") { Colors() }
    state("글자", "") { Letters() }
}

internal val toriPages = SampleGroup("토리") {
    state("토리", "자세와 크기") { Poses() }
}

/** 견본을 위에서부터 쌓는 화면. */
@Composable
internal fun Stack(gap: Int = 16, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier
        .fillMaxSize()
        .background(LocalDotoriColors.current.background)
        .systemBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(DotoriTokens.SCREEN_SIDE_DP.dp),
    verticalArrangement = Arrangement.spacedBy(gap.dp),
    content = content,
)

/** 이름은 [DotoriTokens]의 것이다. */
@Composable
private fun Colors() = Stack(gap = 10) {
    val colors = LocalDotoriColors.current
    listOf(
        "INK" to colors.ink, "INK_PRESSED" to colors.inkPressed, "ON_INK" to colors.onInk, "SUB" to colors.sub, "FAINT" to colors.faint, "HINT" to colors.hint,
        "LINE" to colors.line, "EDGE" to colors.edge, "SOFT" to colors.soft, "SOFT_PRESSED" to colors.softPressed, "BACKGROUND" to colors.background,
        "CARD" to colors.card, "WORKING" to colors.working, "ON_WORKING" to colors.onWorking, "SAY" to colors.say, "ON_SAY" to colors.onSay,
        "ERROR" to colors.error, "SEGMENT_SELECTED" to colors.segmentSelected, "DIM" to colors.dim,
    ).forEach { (name, color) ->
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            val shape = RoundedCornerShape(12.dp)
            Spacer(Modifier.size(56.dp, 40.dp).background(color, shape).border(1.dp, colors.line, shape))
            Text(name, color = colors.ink, style = DotoriType.small)
        }
    }
}

@Composable
private fun Letters() = Stack {
    val colors = LocalDotoriColors.current
    listOf(
        "titleLarge" to DotoriType.titleLarge, "title" to DotoriType.title, "question" to DotoriType.question, "say" to DotoriType.say,
        "body" to DotoriType.body, "row" to DotoriType.row, "label" to DotoriType.label, "labelStrong" to DotoriType.labelStrong,
        "small" to DotoriType.small, "smallStrong" to DotoriType.smallStrong, "note" to DotoriType.note, "terms" to DotoriType.terms,
    ).forEach { (name, style) ->
        Column {
            Text(name, color = colors.sub, style = DotoriType.small)
            Text("내일 17일(목) 15:45, 대전 가는 기차표", color = colors.ink, style = style)
        }
    }
}

@Composable
private fun Poses() = Stack {
    val colors = LocalDotoriColors.current
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp), Arrangement.spacedBy(20.dp)) {
        ToriPose.entries.forEach { pose ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Tori(pose, 90.dp)
                Text(pose.name, color = colors.sub, style = DotoriType.small)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Tori(ToriPose.Lost, 90.dp, offline = true)
            Text("offline", color = colors.sub, style = DotoriType.small)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        listOf(30, 44, 70, 110).forEach { Tori(ToriPose.Calm, it.dp) }
    }
}
