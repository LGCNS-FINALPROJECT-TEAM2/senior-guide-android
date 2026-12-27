package kr.co.lgcns.dotori.ui.signup

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DotoriListScreen
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 약관이나 안내 하나. 글은 법률 검토를 거쳐 바뀌므로 앱의 글자 자원에 넣지 않고 부르는 쪽이 준다. */
@Immutable
internal data class Terms(val title: String, val summary: List<String>, val sections: List<TermsSection>)

/** 조 하나. [title]이 없으면 맨 앞의 머리글이다. */
@Immutable
internal data class TermsSection(val title: String?, val lines: List<String>, val mark: TermsMark = TermsMark.NONE)

/** 줄 앞의 표시. */
internal enum class TermsMark { NONE, DOT, NUMBER }

/**
 * 약관 전문(103.4 · 110.17). 화면 전체를 쓴다. 위의 몇 줄 요약만 읽어도 되게 선으로 싸서 먼저 보이고, 전문은 그 아래에 있다.
 *
 * @param onAgree 동의를 받는 자리면 준다. 아래에 [agreeLabel] 버튼이 고정된다. 설정에서 다시 볼 때는 주지 않는다.
 */
@Composable
internal fun TermsScreen(
    terms: Terms,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onAgree: (() -> Unit)? = null,
    agreeLabel: String = stringResource(R.string.design_agree),
) {
    DotoriListScreen(
        title = terms.title,
        onBack = onBack,
        modifier = modifier,
        fade = DotoriTokens.TERMS_FADE_DP,
        bottom = onAgree?.let { agree -> { SingleButton(agreeLabel, agree, Modifier.padding(top = DotoriTokens.DOCK_GAP_DP.dp)) } },
    ) {
        item { Summary(terms.summary) }
        terms.sections.forEachIndexed { i, section ->
            if (section.title != null) item { SectionTitle(section.title, first = i == 0) }
            itemsIndexed(section.lines) { n, line -> SectionLine(line, n, section.mark) }
        }
    }
}

private val Side = Modifier.padding(horizontal = DotoriTokens.SCREEN_SIDE_DP.dp)

@Composable
private fun Summary(lines: List<String>) {
    val colors = LocalDotoriColors.current
    Column(
        modifier = Side
            .padding(bottom = DotoriTokens.TERMS_SUMMARY_BOTTOM_DP.dp)
            .fillMaxWidth()
            .border(DotoriTokens.READ_BOX_EDGE_DP.dp, colors.edge, RoundedCornerShape(DotoriTokens.READ_BOX_CORNER_DP.dp))
            .padding(DotoriTokens.TERMS_SUMMARY_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.TERMS_SUMMARY_GAP_DP.dp),
    ) {
        lines.forEach { line ->
            Row {
                Marker(DotoriTokens.TERMS_SUMMARY_INDENT_DP, DotoriType.body) { Dot(DotoriTokens.TERMS_SUMMARY_DOT_DP, colors.sub) }
                Text(line.keepTogether(), color = colors.ink, style = DotoriType.body)
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, first: Boolean) = Text(
    text = text,
    modifier = Side.padding(top = if (first) 0.dp else DotoriTokens.TERMS_TITLE_TOP_DP.dp, bottom = DotoriTokens.TERMS_TITLE_BOTTOM_DP.dp).semantics { heading() },
    color = LocalDotoriColors.current.ink,
    style = DotoriType.question,
)

@Composable
private fun SectionLine(text: String, index: Int, mark: TermsMark) {
    val colors = LocalDotoriColors.current
    val gap = if (mark == TermsMark.NONE) DotoriTokens.TERMS_PARAGRAPH_GAP_DP else DotoriTokens.TERMS_LINE_GAP_DP
    Row(Side.padding(top = if (index == 0) 0.dp else gap.dp)) {
        when (mark) {
            TermsMark.NONE -> Unit
            TermsMark.DOT -> Marker(DotoriTokens.TERMS_INDENT_DP, DotoriType.terms) { Dot(DotoriTokens.TERMS_DOT_DP, colors.faint) }
            TermsMark.NUMBER -> Text("${index + 1}. ", color = colors.sub, style = DotoriType.terms)
        }
        Text(text.keepTogether(), color = colors.sub, style = DotoriType.terms)
    }
}

/** 글 앞에 점을 둘 자리. 글자를 키워도 점이 첫 줄의 가운데에 온다. */
@Composable
private fun Marker(indent: Float, style: TextStyle, dot: @Composable () -> Unit) {
    val firstLine = with(LocalDensity.current) { style.fontSize.toDp() } * style.lineHeight.value
    Box(Modifier.width(indent.dp).height(firstLine), contentAlignment = Alignment.CenterStart) { dot() }
}

@Composable
private fun Dot(size: Float, color: Color) = Box(Modifier.size(size.dp).background(color, CircleShape))

@Preview(name = "103.4 약관 전문", widthDp = 360, heightDp = 780)
@Preview(name = "103.4 약관 전문 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun TermsPreview() {
    val terms = Terms(
        "외부 인공지능 이용", listOf("부탁한 말과 화면 글자를 다른 회사의 AI에 보내요", "설정에서 끄면 안내를 받을 수 없어요"),
        listOf(
            TermsSection("보내는 나라", listOf("미국")),
            TermsSection("보내는 정보", listOf("부탁한 말을 글자로 바꾼 것. 목소리는 보내지 않습니다", "화면의 버튼 이름과 글자"), TermsMark.DOT),
        ),
    )
    DotoriTheme { TermsScreen(terms, onBack = {}, onAgree = {}) }
}
