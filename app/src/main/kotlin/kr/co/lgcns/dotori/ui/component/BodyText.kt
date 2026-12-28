package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 가운데로 맞춘 본문(까닭). 글에 「뒤로 가기」가 있으면 바로 뒤에 폰의 뒤로 가기 그림을 괄호로 붙인다: 「뒤로 가기(‹)로 …」.
 * 폰 아래의 어느 버튼인지 알려 주는 그림이라 TalkBack은 읽지 않는다.
 */
@Composable
internal fun BodyText(text: String, modifier: Modifier = Modifier, style: TextStyle = DotoriType.body) {
    val color = LocalDotoriColors.current.sub
    val shown = withBackArrow(text.keepTogether())
    Text(
        text = shown,
        modifier = if (shown.text.length == text.length) modifier else modifier.clearAndSetSemantics { contentDescription = text },
        color = color,
        style = style,
        textAlign = TextAlign.Center,
        inlineContent = mapOf(
            ARROW to InlineTextContent(Placeholder(ARROW_EM.em, ARROW_EM.em, PlaceholderVerticalAlign.Center)) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = null, Modifier.fillMaxSize(), color)
            },
        ),
    )
}

/** 「뒤로 가기(‹)로」는 줄이 갈라지지 않게 보이지 않는 이음 글자로 붙인다. */
internal fun withBackArrow(text: String): AnnotatedString = buildAnnotatedString {
    var from = 0
    BackWord.findAll(text).forEach { word ->
        append(text, from, word.range.last + 1)
        append(JOINER + "(" + JOINER)
        appendInlineContent(ARROW)
        append(JOINER + ")" + JOINER)
        from = word.range.last + 1
    }
    append(text, from, text.length)
}

private val BackWord = Regex("뒤로[ \u00A0]가기")
private const val JOINER = "\u2060"
private const val ARROW = "back"
private const val ARROW_EM = 0.8f
