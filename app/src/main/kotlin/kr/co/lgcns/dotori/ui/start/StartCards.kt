package kr.co.lgcns.dotori.ui.start

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.start.AppNameParticle
import kr.co.lgcns.dotori.guide.start.CardHeightCap
import kr.co.lgcns.dotori.guide.start.StartCard
import kr.co.lgcns.dotori.guide.start.StartDate
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/** 지금 화면과 폰 글자 크기에 맞는 카드 높이 상한(공통 규칙 14: 기본 1/3, 200%에서 1/2). */
@Composable
internal fun startCardMaxHeight(): Dp {
    val screen = LocalConfiguration.current.screenHeightDp.toFloat()
    val fontScale = LocalDensity.current.fontScale
    return CardHeightCap.maxHeight(screen, fontScale).dp
}

/**
 * 204 · 206 · 404 시작 카드(3.4.1.2). 목표 확인은 한 번만 받는다. 흐름은 [kr.co.lgcns.dotori.guide.start.StartCardFlow]가 정한다.
 *
 * - [StartCard.CONFIRM] 204: 「기차표 예매, 맞으세요?」와 들은 값, 「수정하기」 · 「네, 맞아요」.
 * - [StartCard.EDIT] 204: 「무엇을 바꿀까요?」. 말한 값만 바뀐다. 버튼 없이 다시 말하기 · 글자 입력으로 받는다.
 * - [StartCard.OPEN_APP] 206: 「코레일+를 열까요?」와 들은 값, 앱 아이콘 56dp, 「수정하기」 · 「코레일+ 열기」.
 *   열기를 쓸 수 없으면 [openBlockedReason]을 열기 버튼 바로 위에 보이고 버튼은 눌리지 않는다.
 * - [StartCard.NOT_INSTALLED] 404: 「코레일+가 폰에 없어요」 · 「설치하고 다시 불러 주세요」, 「닫기」 하나(56dp).
 *   [onClose]만 부른다. 앱 · 스토어를 열지 않는다. 설치 여부를 확인하지 못했을 때는 이 카드가 아니라 204 · 206이다.
 * - [learningNotice]면 카드 위에 「이건 아직 익히는 중이에요. 같이 찾아볼게요」를 한 번 보인다(TalkBack도 읽음).
 *
 * [goal]은 「기차표 예매」처럼 알아들은 일, [values]는 「대전 · 내일 17일(목)」처럼 사용자가 말한 값만 담는다([StartDate.values]).
 * 말하지 않은 값은 묻지 않으므로 [values]가 비면 본문을 두지 않는다.
 */
@Composable
internal fun StartCardView(
    card: StartCard,
    goal: String,
    appName: String,
    values: String?,
    learningNotice: Boolean,
    onChoice: (Choice) -> Unit,
    modifier: Modifier = Modifier,
    appIcon: Painter? = null,
    resetKey: Any? = null,
    openBlockedReason: String? = null,
    onClose: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
        if (learningNotice) LearningNotice()
        val maxHeight = startCardMaxHeight()
        when (card) {
            StartCard.CONFIRM -> DotoriCard(
                title = stringResource(R.string.start_confirm_title, goal),
                body = values?.takeIf { it.isNotBlank() },
                maxHeight = maxHeight,
            ) {
                ChoiceButtons(
                    secondaryLabel = stringResource(R.string.start_edit),
                    primaryLabel = stringResource(R.string.start_yes),
                    onChoice = onChoice,
                    resetKey = resetKey,
                )
            }
            StartCard.EDIT -> DotoriCard(
                title = stringResource(R.string.start_edit_title),
                body = values?.takeIf { it.isNotBlank() },
                maxHeight = maxHeight,
            )
            StartCard.OPEN_APP -> DotoriCard(
                title = stringResource(R.string.start_open_title, AppNameParticle.object_(appName)),
                body = values?.takeIf { it.isNotBlank() },
                maxHeight = maxHeight,
                // 앱 아이콘은 제목 왼쪽에 둔다(따로 한 줄을 쓰면 1/3 상한에서 본문이 밀려 사라진다, 12/22 미리보기 확인).
                leading = if (appIcon != null) {
                    { Image(painter = appIcon, contentDescription = null, modifier = Modifier.size(APP_ICON_DP.dp)) }
                } else {
                    null
                },
            ) {
                ChoiceButtons(
                    secondaryLabel = stringResource(R.string.start_edit),
                    primaryLabel = stringResource(R.string.start_open, appName),
                    onChoice = onChoice,
                    resetKey = resetKey,
                    primaryEnabled = openBlockedReason == null,
                    disabledReason = openBlockedReason,
                )
            }
            StartCard.NOT_INSTALLED -> DotoriCard(
                title = stringResource(R.string.start_missing_title, AppNameParticle.subject(appName)),
                body = stringResource(R.string.start_missing_body),
                maxHeight = maxHeight,
            ) {
                SingleButton(label = stringResource(R.string.start_close), onClick = onClose, resetKey = resetKey)
            }
        }
    }
}

/** 학습 중인 앱 안내 한 줄. 확인받기 전에 한 번만 보인다. */
@Composable
internal fun LearningNotice(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.start_learning),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = noticeStyle,
    )
}

/** 「코레일+를 열고 있어요」 한 줄. TalkBack도 같은 문장을 읽는다. 대상 앱 첫 화면이 뜨면 부르는 쪽이 지운다. */
@Composable
internal fun OpeningNotice(appName: String, modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.start_opening, AppNameParticle.object_(appName)),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = noticeStyle,
    )
}

private val noticeStyle = TextStyle(
    fontSize = DotoriTokens.BODY_SP.sp,
    lineHeight = DotoriTokens.BODY_LINE_SP.sp,
    lineBreak = LineBreak.Paragraph,
)

/** 화면 명세 공통 규칙: 앱 열기 카드의 앱 아이콘 56dp. */
private const val APP_ICON_DP = 56f

@Preview(name = "204 기본", widthDp = 360, heightDp = 780)
@Preview(name = "204 폰 글자 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun ConfirmPreview() {
    DotoriTheme {
        StartCardView(StartCard.CONFIRM, "기차표 예매", "코레일+", "대전 · 내일 17일(목)", learningNotice = false, onChoice = {})
    }
}

@Preview(name = "204 학습 중 · 긴 문장", widthDp = 360, heightDp = 780)
@Preview(name = "204 학습 중 · 긴 문장 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun LongConfirmPreview() {
    DotoriTheme {
        StartCardView(
            card = StartCard.CONFIRM,
            goal = "서울에서 대전까지 가는 KTX 기차표 예매",
            appName = "코레일+",
            values = "출발 서울 · 도착 대전 · 내일 12월 17일 목요일 오전 9시 이후 · 어른 2명 · 창가 자리로 나란히, 가능하면 특실",
            learningNotice = true,
            onChoice = {},
        )
    }
}

@Preview(name = "206 앱 열기", widthDp = 360, heightDp = 780)
@Preview(name = "206 앱 열기 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun OpenAppPreview() {
    DotoriTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StartCardView(
                card = StartCard.OPEN_APP,
                goal = "기차표 예매",
                appName = "코레일+",
                values = "대전 · 내일 17일(목)",
                learningNotice = false,
                onChoice = {},
                appIcon = painterResource(R.drawable.acorn),
            )
            OpeningNotice("코레일+")
        }
    }
}

/** 미리보기 기준일: 2026년 12월 16일(수). 내일은 「내일 17일(목)」, 다른 달은 「1월 5일(화)」. */
private val PREVIEW_TODAY: LocalDate = LocalDate.of(2026, 12, 16)

@Preview(name = "206 열기 못 함", widthDp = 360, heightDp = 780)
@Preview(name = "206 열기 못 함 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun OpenBlockedPreview() {
    DotoriTheme {
        StartCardView(
            card = StartCard.OPEN_APP,
            goal = "기차표 예매",
            appName = "코레일+",
            values = StartDate.values(listOf("대전"), LocalDate.of(2027, 1, 5), PREVIEW_TODAY),
            learningNotice = false,
            onChoice = {},
            appIcon = painterResource(R.drawable.acorn),
            openBlockedReason = stringResource(R.string.start_open_blocked, AppNameParticle.object_("코레일+")),
        )
    }
}

@Preview(name = "404 앱 없음", widthDp = 360, heightDp = 780)
@Preview(name = "404 앱 없음 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun NotInstalledPreview() {
    DotoriTheme {
        StartCardView(StartCard.NOT_INSTALLED, "기차표 예매", "코레일+", values = null, learningNotice = false, onChoice = {})
    }
}

@Preview(name = "206 배달의민족 · 긴 가게명", widthDp = 360, heightDp = 780)
@Preview(name = "206 배달의민족 · 긴 가게명 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun BaeminOpenPreview() {
    DotoriTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StartCardView(
                card = StartCard.OPEN_APP,
                goal = "음식 주문",
                appName = "배달의민족",
                values = "컴포즈커피 신당동점 · 아메리카노 6잔 세트(HOT) · 커피콩빵 1개",
                learningNotice = true,
                onChoice = {},
                appIcon = painterResource(R.drawable.acorn),
            )
            OpeningNotice("배달의민족")
        }
    }
}

@Preview(name = "404 배달의민족 없음", widthDp = 360, heightDp = 780)
@Preview(name = "404 배달의민족 없음 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun BaeminNotInstalledPreview() {
    DotoriTheme {
        StartCardView(StartCard.NOT_INSTALLED, "음식 주문", "배달의민족", values = null, learningNotice = false, onChoice = {})
    }
}
