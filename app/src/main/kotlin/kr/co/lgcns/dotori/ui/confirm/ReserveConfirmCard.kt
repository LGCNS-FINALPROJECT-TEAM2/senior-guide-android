package kr.co.lgcns.dotori.ui.confirm

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.confirm.ReserveJourney
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.start.startCardMaxHeight
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/**
 * 313 되돌릴 수 없는 버튼 전 확인 카드(3.5.3.3). 204와 같은 [DotoriCard] · [ChoiceButtons] 배치를 쓰되 승인 상태는 따로 둔다
 * ([kr.co.lgcns.dotori.guide.confirm.ReserveConfirmFlow]).
 *
 * - 기본: 「이대로 예매할까요?」 + 세 줄(구간 / 날짜 / 자리), 「수정하기」 · 「네, 맞아요」
 * - 값을 읽지 못함(APP-06-13): 제목 「내용을 직접 봐 주세요」, 본문 「고른 자리가 맞는지 봐 주세요」와 읽은 줄, 「수정하기」 · 「확인했어요」
 * - 확인하는 중: 「내용을 확인하고 있어요」, 버튼 없음
 *
 * [onChoice]: [Choice.Primary] = 승인(네, 맞아요 · 확인했어요), [Choice.Secondary] = 수정하기. 한 카드에서 한 번만 불린다.
 */
@Composable
internal fun ReserveConfirmCard(
    card: ReserveCard,
    onChoice: (Choice) -> Unit,
    modifier: Modifier = Modifier,
    resetKey: Any? = card,
    voiceAction: (@Composable () -> Unit)? = null,
) {
    val maxHeight = startCardMaxHeight()
    when (card) {
        ReserveCard.Checking -> DotoriCard(
            title = stringResource(R.string.reserve_checking),
            modifier = modifier,
            maxHeight = maxHeight,
        )
        is ReserveCard.Journey -> DotoriCard(
            title = stringResource(R.string.reserve_title),
            modifier = modifier,
            body = card.journey.lines(),
            maxHeight = maxHeight,
        ) {
            voiceAction?.invoke()
            ChoiceButtons(
                secondaryLabel = stringResource(R.string.start_edit),
                primaryLabel = stringResource(R.string.start_yes),
                onChoice = onChoice,
                resetKey = resetKey,
            )
        }
        is ReserveCard.Unreadable -> DotoriCard(
            title = stringResource(R.string.reserve_look_yourself),
            modifier = modifier,
            body = listOf(stringResource(R.string.reserve_check_seat), card.journey.lines())
                .filter { it.isNotBlank() }.joinToString("\n"),
            maxHeight = maxHeight,
        ) {
            voiceAction?.invoke()
            ChoiceButtons(
                secondaryLabel = stringResource(R.string.start_edit),
                primaryLabel = stringResource(R.string.reserve_checked),
                onChoice = onChoice,
                resetKey = resetKey,
            )
        }
    }
}

private val previewJourney = ReserveJourney("서울 → 대전", "12월 24일(목) 15:45", "18호차 6C, 어른 1명")

@Preview(name = "313 기본", widthDp = 360, heightDp = 780)
@Preview(name = "313 기본 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun JourneyPreview() {
    DotoriTheme { ReserveConfirmCard(ReserveCard.Journey(previewJourney), onChoice = {}) }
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
