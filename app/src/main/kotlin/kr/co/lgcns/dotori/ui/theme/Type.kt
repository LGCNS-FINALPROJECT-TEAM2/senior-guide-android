package kr.co.lgcns.dotori.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens as T

/**
 * 카카오 큰글씨(OFL, assets/licenses). 굵기는 Regular와 Bold 둘뿐이다.
 * 원본을 고친 파일이다. 빈칸의 폭을 0.07em 넓혔고(글마다 낱말 간격을 넣지 않으려고), 쉼표는 LINE Seed KR(OFL)의 모양이다.
 * 거의 쓰이지 않는 한글 6,187자는 뺐다. 그 글자는 폰의 기본 글꼴로 보인다.
 */
val KakaoBigSans = FontFamily(
    Font(R.font.kakao_big_sans_regular, FontWeight.Normal),
    Font(R.font.kakao_big_sans_bold, FontWeight.Bold),
)

private val centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * 두 줄이 되면 길이를 비슷하게 나눈다. 한국어를 낱말 가운데에서 끊지 않는 것은 안드로이드 15에서 확인했고, 13에서는 끊긴다.
 * 자간이 1px보다 작아서, 글자의 자리를 정수 px로 맞추는 기본값(Static)으로는 자간이 0으로 반올림된다. 그래서 소수 자리를 쓴다(Animated).
 */
private fun style(size: Float, line: Float, weight: FontWeight, tracking: Float) = TextStyle(
    localeList = LocaleList(Locale("ko-KR")), // 폰의 언어가 한국어가 아니어도 낱말 단위로 줄을 바꾸게 한다
    fontFamily = KakaoBigSans, fontSize = size.sp, fontWeight = weight, lineHeight = line.em, letterSpacing = tracking.em,
    lineHeightStyle = centered, lineBreak = LineBreak.Heading, textMotion = TextMotion.Animated,
)

/** 두 줄의 길이를 맞추지 않고 첫 줄부터 채운다. 낱말 가운데에서 끊지 않는 것은 같다. */
private val filled = LineBreak(LineBreak.Strategy.Simple, LineBreak.Strictness.Normal, LineBreak.WordBreak.Phrase)

/** 글자 모양. 카드의 큰 글(27 · 22) 말고는 28 · 24 · 20 · 18 넷이고, 강조는 크기가 아니라 굵기와 색으로 한다. 색은 쓰는 곳에서 정한다. */
object DotoriType {
    /** 28 굵게. 홈의 인사, 화면 이름, 끝난 카드의 제목. */
    val titleLarge = style(T.TITLE_LARGE_SP, T.TITLE_LARGE_LINE_EM, FontWeight.Bold, T.TITLE_LARGE_TRACKING_EM)

    /** 24 굵게. 알리는 카드의 제목, 다이얼로그, 묻는 카드의 값. */
    val title = style(T.TITLE_SP, T.TITLE_LINE_EM, FontWeight.Bold, T.TITLE_TRACKING_EM)

    /** 27 굵게. 카드에서 가장 큰 글 하나: 값, 값이 없으면 제목. */
    val key = style(T.KEY_SP, T.KEY_LINE_EM, FontWeight.Bold, T.KEY_TRACKING_EM)

    /** 22 굵게. 값이 세 줄 이상일 때. */
    val keyMany = style(T.KEY_MANY_SP, T.KEY_MANY_LINE_EM, FontWeight.Bold, T.KEY_MANY_TRACKING_EM)

    /** 24 굵게. 홈의 인사. */
    val greeting = style(T.GREETING_SP, T.GREETING_LINE_EM, FontWeight.Bold, T.KEY_TRACKING_EM)

    /** 20. 묻는 카드의 묻는 말. */
    val question = style(T.BODY_SP, T.ROW_LINE_EM, FontWeight.Normal, T.KEY_MANY_TRACKING_EM)

    /** 18. 카드의 본문. */
    val cardBody = style(T.SMALL_SP, T.NOTE_LINE_EM, FontWeight.Normal, T.STRONG_TRACKING_EM)

    /** 20. 본문과 까닭. */
    val body = style(T.BODY_SP, T.BODY_LINE_EM, FontWeight.Normal, T.BODY_TRACKING_EM)

    /** 18. 목록의 값과 설명, 상태, 배너. */
    val small = style(T.SMALL_SP, T.SMALL_LINE_EM, FontWeight.Normal, 0f)

    /** 18 굵게. 목록의 묶음 이름, 안 된 까닭 한 줄. */
    val smallStrong = small.copy(fontWeight = FontWeight.Bold)

    /** 18, 줄 사이가 조금 좁다. 이름 아래의 설명, 배너와 스낵바. */
    val note = style(T.SMALL_SP, T.NOTE_LINE_EM, FontWeight.Normal, 0f)

    /** 18, 줄 사이가 넓다. 약관의 본문. 길어서 첫 줄부터 채운다. */
    val terms = style(T.SMALL_SP, T.TERMS_LINE_EM, FontWeight.Normal, 0f).copy(lineBreak = filled)

    /** 18. 보조 버튼, 그리고 기다리거나 쓸 수 없는 버튼. */
    val label = style(T.BUTTON_LABEL_SP, T.LABEL_LINE_EM, FontWeight.Normal, T.STRONG_TRACKING_EM)

    /** 18 굵게. 주요 버튼. */
    val labelStrong = label.copy(fontWeight = FontWeight.Bold)

    /** 20. 고르는 줄과 목록의 이름. */
    val row = style(T.BODY_SP, T.ROW_LINE_EM, FontWeight.Normal, T.BODY_TRACKING_EM)

    /** 20. 사용자가 한 말(기록의 이름). 두 줄의 길이를 맞추면 「짜장면 두 / 그릇」처럼 갈라져서 첫 줄부터 채운다. */
    val spoken = row.copy(lineBreak = filled)

    /** 20 굵게. 토리가 하는 말의 첫 줄. */
    val say = style(T.BODY_SP, T.ROW_LINE_EM, FontWeight.Bold, T.KEY_MANY_TRACKING_EM)
}

/** Material 컴포넌트도 네 단계 안에서만 나오게 한다. */
internal val DotoriTypography = Typography(
    displayLarge = DotoriType.titleLarge, displayMedium = DotoriType.titleLarge, displaySmall = DotoriType.titleLarge,
    headlineLarge = DotoriType.titleLarge, headlineMedium = DotoriType.titleLarge, headlineSmall = DotoriType.title,
    titleLarge = DotoriType.title, titleMedium = DotoriType.say, titleSmall = DotoriType.say,
    bodyLarge = DotoriType.body, bodyMedium = DotoriType.body, bodySmall = DotoriType.small,
    labelLarge = DotoriType.label, labelMedium = DotoriType.small, labelSmall = DotoriType.small,
)
