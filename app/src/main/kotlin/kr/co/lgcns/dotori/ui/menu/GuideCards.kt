package kr.co.lgcns.dotori.ui.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.menu.GuideCard
import kr.co.lgcns.dotori.guide.menu.GuideChoice
import kr.co.lgcns.dotori.guide.menu.GuideLine
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.SingleFire
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.start.startCardMaxHeight
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/** [GuideLine]의 글. 소리로 읽을 때도 같은 글을 쓴다(소리로 나온 말은 글자로도 보인다). */
@Composable
fun guideLineText(line: GuideLine): String = androidx.compose.ui.platform.LocalResources.current.lineText(line)

internal fun android.content.res.Resources.lineText(line: GuideLine): String = when (line) {
    GuideLine.OFF_TRACK_FIRST -> getString(R.string.menu_off_track_first)
    GuideLine.OFF_TRACK_ASK -> getString(R.string.menu_off_track_ask)
    GuideLine.PAY_YOURSELF -> getString(R.string.menu_pay_yourself)
    GuideLine.LOGIN_YOURSELF -> getString(R.string.menu_login_yourself)
    GuideLine.ENDED -> getString(R.string.menu_ended_title) + " " + getString(R.string.menu_ended_body)
}

@Composable
private fun choiceLabel(choice: GuideChoice, card: GuideCard): String = when (choice) {
    GuideChoice.REPLAY -> stringResource(R.string.menu_replay)
    GuideChoice.EDIT -> stringResource(R.string.start_edit)
    GuideChoice.DONT_KNOW -> stringResource(R.string.menu_dont_know)
    GuideChoice.DONE_WRITING -> stringResource(R.string.menu_done_writing)
    GuideChoice.DONE -> stringResource(R.string.menu_done)
    GuideChoice.END -> stringResource(if (card == GuideCard.OFF_TRACK) R.string.menu_end_guide else R.string.menu_end)
    GuideChoice.CLOSE -> stringResource(R.string.start_close)
    GuideChoice.CONTINUE -> stringResource(R.string.menu_continue)
    GuideChoice.RESUME -> stringResource(R.string.menu_resume)
}

/**
 * 306 · 310 · 315 · 503 공통 카드(3.2.1.3). 무엇을 보일지는 [kr.co.lgcns.dotori.guide.menu.GuideMenuFlow]가 정한다.
 *
 * - [GuideCard.MENU] 306: 제목 = 지금 단계 안내([title]), 본문 = 진행 상태([progress]).
 *   윗줄 「다시 듣기」 · 「수정하기」, 둘째 줄 「모르겠어요」, 맨 아래 글자 버튼 「끝내기」 · 「닫기」.
 * - [GuideCard.MENU_WRITING] 쓰는 단계: 「다 썼어요」, 「모르겠어요」, 글자 버튼 「끝내기」 · 「닫기」.
 * - [GuideCard.WAITING] 315: 「다 했어요」 · 「끝내기」만.
 * - [GuideCard.OFF_TRACK] 310 두 번째: 「안내를 끝낼까요?」 「안내 끝내기」 · 「계속하기」.
 * - [GuideCard.ENDED] 503: 「안내를 끝냈어요」 「하던 일은 남겨 둘게요」 「이어서 하기」 · 「닫기」.
 *
 * 빠르게 여러 번 눌러도 [onChoice]는 한 번만 부른다. 다른 카드로 바뀌면 [resetKey](카드 key)를 바꾼다.
 */
@Composable
fun GuideCardView(
    card: GuideCard,
    onChoice: (GuideChoice) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    progress: String? = null,
    resetKey: Any? = null,
) {
    val gate = remember(resetKey) { SingleFire() }
    val choose = { choice: GuideChoice -> if (gate.tryFire()) onChoice(choice) }
    val heading = when (card) {
        GuideCard.MENU, GuideCard.MENU_WRITING -> title ?: stringResource(R.string.menu_title_fallback)
        GuideCard.WAITING -> stringResource(R.string.menu_waiting)
        GuideCard.OFF_TRACK -> stringResource(R.string.menu_off_track_ask)
        GuideCard.ENDED -> stringResource(R.string.menu_ended_title)
    }
    val body = when (card) {
        GuideCard.MENU, GuideCard.MENU_WRITING -> progress
        GuideCard.ENDED -> stringResource(R.string.menu_ended_body)
        else -> null
    }
    DotoriCard(title = heading, body = body, modifier = modifier, maxHeight = startCardMaxHeight()) {
        // 두 버튼 줄은 공통 ChoiceButtons를 쓴다. 긴 글은 앱이 단어 사이에서 두 줄로 나누고, 안 되면 위아래로 놓는다
        // (미리보기 200%에서 「다 썼 / 어요」처럼 글자 단위로 끊기던 것, 12/24).
        val (secondary, primary) = card.pair
        ChoiceButtons(
            secondaryLabel = choiceLabel(secondary, card),
            primaryLabel = choiceLabel(primary, card),
            onChoice = { choose(if (it == Choice.Primary) primary else secondary) },
            resetKey = resetKey,
            emphasizePrimary = card != GuideCard.MENU,
        )
        if (card == GuideCard.MENU) {
            OutlinedButton(
                onClick = { choose(GuideChoice.DONT_KNOW) },
                modifier = Modifier.fillMaxWidth().heightIn(min = DotoriTokens.PRIMARY_BUTTON_HEIGHT_DP.dp),
                shape = shape,
            ) { Label(choiceLabel(GuideChoice.DONT_KNOW, card)) }
        }
        val big = if (card == GuideCard.MENU) setOf(secondary, primary, GuideChoice.DONT_KNOW) else setOf(secondary, primary)
        val small = card.choices.filter { it !in big }
        if (small.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(DotoriTokens.BUTTON_GAP_DP.dp)) {
                small.forEach { choice ->
                    TextButton(
                        onClick = { choose(choice) },
                        modifier = Modifier.weight(1f).heightIn(min = DotoriTokens.MIN_TOUCH_TARGET_DP.dp),
                    ) { Label(choiceLabel(choice, card)) }
                }
            }
        }
    }
}

/**
 * 큰 버튼 두 개(왼쪽 보조, 오른쪽 주요). 나머지는 맨 아래 글자 버튼이다.
 * 306은 윗줄 「다시 듣기」 · 「수정하기」(같은 무게), 둘째 줄 「모르겠어요」, 맨 아래 「끝내기」 · 「닫기」(확정본 306).
 */
private val GuideCard.pair: Pair<GuideChoice, GuideChoice>
    get() = when (this) {
        GuideCard.MENU -> GuideChoice.REPLAY to GuideChoice.EDIT
        GuideCard.MENU_WRITING -> GuideChoice.DONT_KNOW to GuideChoice.DONE_WRITING
        GuideCard.WAITING -> GuideChoice.END to GuideChoice.DONE
        GuideCard.OFF_TRACK -> GuideChoice.END to GuideChoice.CONTINUE
        GuideCard.ENDED -> GuideChoice.CLOSE to GuideChoice.RESUME
    }

private val shape = RoundedCornerShape(DotoriTokens.BUTTON_CORNER_DP.dp)

@Composable
private fun Label(text: String) {
    Text(
        text,
        style = TextStyle(fontSize = DotoriTokens.LABEL_LARGE_SP.sp, fontWeight = FontWeight.Bold, lineBreak = LineBreak.Heading),
        textAlign = TextAlign.Center,
    )
}

/** 카드 없이 보이는 한 줄(310 처음, 보호 화면 직접 처리 안내). TalkBack도 읽는다. */
@Composable
fun GuideNotice(line: GuideLine, modifier: Modifier = Modifier) {
    // 다른 앱 화면 위에 뜨므로 카드와 같은 바탕을 깐다(바탕 없이 글자만 두면 앱 화면 색에 따라 안 보인다).
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DotoriTokens.CARD_CORNER_DP.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 4.dp,
    ) {
        Text(
            text = guideLineText(line),
            modifier = Modifier.padding(DotoriTokens.CARD_PADDING_DP.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.onSurface,
            // 어절 단위 줄바꿈(Android 13 이상). 「기 / 다리고」처럼 단어 가운데에서 끊지 않게.
            style = TextStyle(
                fontSize = DotoriTokens.BODY_SP.sp,
                lineHeight = DotoriTokens.BODY_LINE_SP.sp,
                lineBreak = LineBreak.Heading,
            ),
        )
    }
}

@Preview(name = "306 기본", widthDp = 360, heightDp = 780)
@Preview(name = "306 기본 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun MenuPreview() {
    DotoriTheme {
        GuideCardView(GuideCard.MENU, onChoice = {}, title = "열차를 고를 차례예요", progress = "6단계 중 2단계를 마쳤어요")
    }
}

@Preview(name = "306 쓰는 단계", widthDp = 360, heightDp = 780)
@Preview(name = "306 쓰는 단계 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun WritingPreview() {
    DotoriTheme {
        GuideCardView(GuideCard.MENU_WRITING, onChoice = {}, title = "동과 호수를 써 주세요")
    }
}

@Preview(name = "315 · 310 · 503", widthDp = 360, heightDp = 1200)
@Preview(name = "315 · 310 · 503 200%", widthDp = 360, heightDp = 1600, fontScale = 2f)
@Composable
private fun OtherCardsPreview() {
    DotoriTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            GuideNotice(GuideLine.PAY_YOURSELF)
            GuideCardView(GuideCard.WAITING, onChoice = {})
            GuideNotice(GuideLine.OFF_TRACK_FIRST)
            GuideCardView(GuideCard.OFF_TRACK, onChoice = {})
            GuideCardView(GuideCard.ENDED, onChoice = {})
        }
    }
}
