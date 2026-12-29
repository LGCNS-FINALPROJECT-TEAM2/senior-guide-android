package kr.co.lgcns.dotori.ui.confirm

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.confirm.ReserveJourney
import kr.co.lgcns.dotori.ui.component.CardValue
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.ToriSign
import kr.co.lgcns.dotori.ui.component.ValueIcon
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.ToriPose
import java.time.LocalDate

/**
 * 313 되돌릴 수 없는 버튼 전 확인 카드(3.5.3.3). 204와 같은 [DotoriCard] · [ChoiceButtons] 배치를 쓰되 승인 상태는 따로 둔다
 * ([kr.co.lgcns.dotori.guide.confirm.ReserveConfirmFlow]).
 *
 * - 기본: 「이렇게 고르셨어요」 + 세 줄(구간 / 날짜 / 자리), 「수정하기」 · 「확인했어요」. 고른 것을 보여 주는 카드라 승인을 받는 말로 묻지 않는다.
 *   여기서 누른 것이 결제로 읽히지 않게 하려는 것이다(12/28 해원님)
 * - 값을 읽지 못함(APP-06-13): 제목 「내용을 직접 봐 주세요」, 까닭 「고른 자리가 맞는지 봐 주세요」와 읽은 줄, 「수정하기」 · 「확인했어요」
 * - 확인하는 중: 「내용을 확인하고 있어요」만 둔다. 높이는 값 세 줄의 카드와 같아 값이 와도 버튼이 움직이지 않는다
 *
 * [onChoice]: [Choice.Primary] = 승인(확인했어요), [Choice.Secondary] = 수정하기. 한 카드에서 한 번만 불린다.
 *
 * @param before 지난번에 확인한 여정. 주면 그때와 달라진 줄만 도드라진다(313.7). 승인은 달라진 것과 상관없이 새로 받는다.
 * @param checkingAction 확인하는 중에 둘 버튼(WaitingButtons로 「그만하기」 · 「잠시만요」). 지금은 멈추는 동작이 없어 주는 곳이 없다.
 */
@Composable
internal fun ReserveConfirmCard(
    card: ReserveCard,
    onChoice: (Choice) -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = card,
    voiceAction: (@Composable () -> Unit)? = null,
    before: ReserveJourney? = null,
    checkingAction: (@Composable () -> Unit)? = null,
) {
    when (card) {
        ReserveCard.Checking -> DotoriCard(
            title = stringResource(R.string.reserve_checking),
            modifier = modifier,
            waitingRows = JOURNEY_ROWS,
            tori = ToriPose.Calm,
            sign = ToriSign.Wait,
            actions = checkingAction?.let { { it() } },
        )
        is ReserveCard.Journey -> DotoriCard(
            title = stringResource(R.string.reserve_title),
            modifier = modifier,
            values = card.journey.values(before),
        ) {
            voiceAction?.invoke()
            ChoiceButtons(
                secondaryLabel = stringResource(R.string.start_edit),
                primaryLabel = stringResource(R.string.reserve_checked),
                onChoice = onChoice,
                resetKey = resetKey,
                check = true,
            )
        }
        is ReserveCard.Unreadable -> DotoriCard(
            title = stringResource(R.string.reserve_look_yourself),
            modifier = modifier,
            body = stringResource(R.string.reserve_check_seat),
            values = card.journey.values(before),
            dimmed = false, // 뒤의 화면을 봐 달라는 카드라 딤 없이 뜬다
        ) {
            voiceAction?.invoke()
            ChoiceButtons(
                secondaryLabel = stringResource(R.string.start_edit),
                primaryLabel = stringResource(R.string.reserve_checked),
                onChoice = onChoice,
                resetKey = resetKey,
                check = true,
            )
        }
    }
}

/** 구간 · 날짜 · 자리. 읽은 줄만 한 줄에 하나씩 둔다. [before]를 주면 그때와 다른 줄에 표시한다. */
internal fun ReserveJourney.values(before: ReserveJourney? = null, thisYear: Int = LocalDate.now().year): List<CardValue> = listOf(
    Triple(ValueIcon.DEPARTURE, route, before?.route),
    Triple(ValueIcon.DATE, date, before?.date),
    Triple(ValueIcon.SEAT, seat, before?.seat),
).mapNotNull { (icon, now, then) ->
    now?.takeIf { it.isNotBlank() }?.let { CardValue(icon, it.withoutYear(thisYear), changed = before != null && it != then) }
}

/**
 * 화면에서 읽은 날짜에는 연도가 붙는다(「2026년 12월 24일(목) 15:45」). 올해면 빼고 보인다(화면 명세 313). 붙어 있으면 좁은 폰에서 두 줄이 된다.
 * 다른 해면 그대로 둔다. 보이는 글만 바꾸고 확인받는 값([ReserveJourney])은 바꾸지 않는다.
 */
internal fun String.withoutYear(year: Int): String = replaceFirst(Regex("^\\s*${year}년\\s*"), "")

private const val JOURNEY_ROWS = 3

private val previewJourney = ReserveJourney("서울 → 대전", "12월 24일(목) 15:45", "18호차 6C, 어른 1명")

@Preview(name = "313 기본", widthDp = 360, heightDp = 780)
@Preview(name = "313 기본 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun JourneyPreview() {
    DotoriTheme { ReserveConfirmCard(ReserveCard.Journey(previewJourney), onChoice = {}) }
}

@Preview(name = "313 달라진 줄", widthDp = 360, heightDp = 780)
@Composable
private fun ChangedPreview() {
    DotoriTheme { ReserveConfirmCard(ReserveCard.Journey(previewJourney), onChoice = {}, before = previewJourney.copy(seat = "17호차 3A, 어른 1명")) }
}

@Preview(name = "313 자리 못 읽음", widthDp = 360, heightDp = 780)
@Composable
private fun SeatPreview() {
    DotoriTheme { ReserveConfirmCard(ReserveCard.Unreadable(previewJourney.copy(seat = null)), onChoice = {}) }
}

@Preview(name = "313 못 읽음", widthDp = 360, heightDp = 780)
@Preview(name = "313 못 읽음 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun UnreadablePreview() {
    DotoriTheme { ReserveConfirmCard(ReserveCard.Unreadable(ReserveJourney()), onChoice = {}) }
}

@Preview(name = "313 확인 중", widthDp = 360, heightDp = 780)
@Composable
private fun CheckingPreview() {
    DotoriTheme { ReserveConfirmCard(ReserveCard.Checking, onChoice = {}) }
}
