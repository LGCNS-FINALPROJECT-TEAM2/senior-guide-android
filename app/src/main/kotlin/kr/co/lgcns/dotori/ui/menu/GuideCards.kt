package kr.co.lgcns.dotori.ui.menu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.menu.GuideCard
import kr.co.lgcns.dotori.guide.menu.GuideChoice
import kr.co.lgcns.dotori.guide.menu.GuideLine
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.ChoiceRow
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.DotoriNotice
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.component.SingleFire
import kr.co.lgcns.dotori.ui.component.ToriSign
import kr.co.lgcns.dotori.interaction.overlay.splitSay
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.ToriPose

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
    GuideChoice.END -> stringResource(if (card == GuideCard.OFF_TRACK || card == GuideCard.MENU) R.string.menu_end_guide else R.string.menu_end)
    // 메뉴의 닫기는 하던 안내로 돌아가는 일이라 그렇게 부른다.
    GuideChoice.CLOSE -> stringResource(if (card == GuideCard.MENU) R.string.menu_continue_guide else R.string.start_close)
    GuideChoice.CONTINUE -> stringResource(R.string.menu_continue)
    GuideChoice.RESUME -> stringResource(R.string.menu_resume)
}

/** 카드에서 [GuideCard.choices]를 놓는 자리. [GuideCard.MENU]를 빼고는 하나도 빠지지 않고, 겹치는 것은 없다(GuideCardPlacesTest). */
internal data class GuideCardPlaces(
    /** 가운데의 누르는 줄. 위에서부터. */
    val rows: List<GuideChoice>,
    /** 아래 버튼. 왼쪽 보조와 오른쪽 주요. 주요가 없으면 보조 하나가 가로로 꽉 찬다. */
    val secondary: GuideChoice,
    val primary: GuideChoice?,
    /** 오른쪽 위 닫기를 두는지. */
    val close: Boolean,
    /** 어느 쪽도 권하지 않는 물음이면 true. 두 버튼의 무게가 같다. */
    val equal: Boolean = false,
)

internal val GuideCard.places: GuideCardPlaces
    get() = when (this) {
        // 버튼은 둘뿐이다(12/28 해원님). 「다시 듣기」 「수정하기」 「모르겠어요」의 처리는 GuideMenuFlow에 그대로 있다.
        GuideCard.MENU -> GuideCardPlaces(emptyList(), GuideChoice.END, GuideChoice.CLOSE, close = false)
        GuideCard.MENU_WRITING -> GuideCardPlaces(listOf(GuideChoice.DONT_KNOW), GuideChoice.END, GuideChoice.DONE_WRITING, close = true)
        GuideCard.WAITING -> GuideCardPlaces(emptyList(), GuideChoice.END, GuideChoice.DONE, close = false)
        GuideCard.OFF_TRACK -> GuideCardPlaces(emptyList(), GuideChoice.CONTINUE, GuideChoice.END, close = false, equal = true)
        GuideCard.ENDED -> GuideCardPlaces(emptyList(), GuideChoice.RESUME, GuideChoice.CLOSE, close = false)
    }

private fun GuideChoice.icon(): Int? = when (this) {
    GuideChoice.REPLAY -> R.drawable.ic_sound
    GuideChoice.EDIT -> R.drawable.ic_edit
    GuideChoice.DONT_KNOW -> R.drawable.ic_help
    else -> null
}

/**
 * 306 · 310 · 315 · 503 공통 카드(3.2.1.3). 무엇을 보일지는 [kr.co.lgcns.dotori.guide.menu.GuideMenuFlow]가 정한다.
 *
 * - [GuideCard.MENU] 306: 제목 = 지금 단계 안내([title])의 첫 문장, 까닭 = 나머지 문장. 「안내 끝내기」 · 「안내 계속하기」.
 * - [GuideCard.MENU_WRITING] 쓰는 단계: 할 일 줄 「모르겠어요」, 아래 「끝내기」 · 「다 썼어요」, 오른쪽 위 닫기.
 * - [GuideCard.WAITING] 315: 「다 했어요」 · 「끝내기」만.
 * - [GuideCard.OFF_TRACK] 310 두 번째: 「안내를 끝낼까요?」 「계속하기」 · 「안내 끝내기」. 두 버튼의 무게가 같다.
 * - [GuideCard.ENDED] 503: 「안내를 끝냈어요」 「하던 일은 남겨 둘게요」 「이어서 하기」 · 「닫기」. 끝내기로 온 카드라 닫기가 주요 버튼이다.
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
    val say = title?.let(::splitSay)
    val heading = when (card) {
        GuideCard.MENU, GuideCard.MENU_WRITING -> say?.first ?: stringResource(R.string.menu_title_fallback)
        GuideCard.WAITING -> stringResource(R.string.menu_waiting)
        GuideCard.OFF_TRACK -> stringResource(R.string.menu_off_track_ask)
        GuideCard.ENDED -> stringResource(R.string.menu_ended_title)
    }
    val body = when (card) {
        GuideCard.MENU, GuideCard.MENU_WRITING -> progress ?: say?.second
        GuideCard.ENDED -> stringResource(R.string.menu_ended_body)
        else -> null
    }
    val places = card.places
    DotoriCard(
        title = heading,
        body = body,
        modifier = modifier,
        tori = if (card == GuideCard.ENDED) ToriPose.Calm else ToriPose.Down,
        onClose = if (places.close) { { choose(GuideChoice.CLOSE) } } else null,
        rows = if (places.rows.isEmpty()) {
            null
        } else {
            { places.rows.forEach { ChoiceRow(choiceLabel(it, card), { choose(it) }, icon = it.icon()?.let { icon -> painterResource(icon) }) } }
        },
    ) {
        if (places.primary == null) {
            SingleButton(choiceLabel(places.secondary, card), { choose(places.secondary) }, resetKey = resetKey, primary = false)
        } else {
            ChoiceButtons(
                secondaryLabel = choiceLabel(places.secondary, card),
                primaryLabel = choiceLabel(places.primary, card),
                onChoice = { choose(if (it == Choice.Primary) places.primary else places.secondary) },
                resetKey = resetKey,
                emphasizePrimary = !places.equal,
            )
        }
    }
}

/** 501 목표 완료. 토리가 뛰며 웃고 체크 표시가 나온다. 무엇이 끝났는지는 뒤의 화면이 보여 주므로 까닭을 붙이지 않는다. */
@Composable
internal fun DoneCard(onClose: () -> Unit, modifier: Modifier = Modifier) = DotoriCard(
    title = stringResource(R.string.done_title), modifier = modifier, tori = ToriPose.Joy, sign = ToriSign.Done, dimmed = false,
) { SingleButton(stringResource(R.string.start_close), onClose, primary = false) }

/** 카드 없이 보이는 한 줄(310 처음, 보호 화면 직접 처리 안내). TalkBack도 읽는다. */
@Composable
fun GuideNotice(line: GuideLine, modifier: Modifier = Modifier) = DotoriNotice(guideLineText(line), modifier)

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
