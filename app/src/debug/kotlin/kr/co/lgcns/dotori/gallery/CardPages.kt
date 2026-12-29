package kr.co.lgcns.dotori.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.confirm.ReserveJourney
import kr.co.lgcns.dotori.guide.input.AnswerPrompt
import kr.co.lgcns.dotori.guide.menu.GuideCard
import kr.co.lgcns.dotori.guide.start.StartCard
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptic
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptics
import kr.co.lgcns.dotori.ui.component.ButtonState
import kr.co.lgcns.dotori.ui.component.CardKind
import kr.co.lgcns.dotori.ui.component.CardValue
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.component.ChoiceButtons
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.DotoriEyes
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.EyesMode
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.component.ToriSign
import kr.co.lgcns.dotori.ui.component.ValueIcon
import kr.co.lgcns.dotori.ui.component.WaitingButtons
import kr.co.lgcns.dotori.ui.confirm.ReserveConfirmCard
import kr.co.lgcns.dotori.ui.input.AnswerCandidates
import kr.co.lgcns.dotori.ui.menu.DoneCard
import kr.co.lgcns.dotori.ui.menu.GuideCardView
import kr.co.lgcns.dotori.ui.start.StartCardView
import kr.co.lgcns.dotori.ui.tori.ToriPose

internal val cardPages = SampleGroup("버튼과 카드") {
    state("버튼", "상태마다") { Buttons() }
    screen("알아들은 내용 확인")
    state("204.1", "기본") { OnApp { Start(StartCard.CONFIRM, heard) } }
    state("204.2", "말한 값이 없을 때") { OnApp { Start(StartCard.CONFIRM, emptyList()) } }
    state("204.3", "일이 둘로 갈릴 때") { OnApp { Candidates() } }
    state("204.8", "말한 값이 넷일 때") { OnApp { Full() } }
    screen("대상 앱 열기")
    state("206.2", "카카오톡을 보다가") { OnApp { Start(StartCard.OPEN_APP, heard) } }
    screen("플로팅 버튼 메뉴")
    state("306.1", "기본") { OnApp { GuideCardView(GuideCard.MENU, onChoice = {}, title = "열차를 고를 차례예요. 하나만 누르면 다음으로 가요") } }
    state("306.2", "쓰는 단계에서") { OnApp { GuideCardView(GuideCard.MENU_WRITING, onChoice = {}, title = "주소를 쓸 차례예요") } }
    screen("설명")
    state("307.1", "누르는 곳") { OnApp { Explain() } }
    state("307.3", "알아보는 중") { OnApp { Asking() } }
    screen("다른 곳을 눌렀을 때")
    state("310.2", "이어서 두 번째") { OnApp { GuideCardView(GuideCard.OFF_TRACK, onChoice = {}) } }
    screen("되돌릴 수 없는 버튼 전 확인")
    state("313.1", "기본") { OnApp { ReserveConfirmCard(ReserveCard.Journey(journey), onChoice = {}) } }
    state("313.1v", "말로 답하기를 켬") { OnApp { Spoken() } }
    state("313.2", "내용을 확인하는 중") { OnApp { Checking() } }
    state("313.3", "값을 읽지 못함") { OnApp(dimmed = false, top = true) { ReserveConfirmCard(ReserveCard.Unreadable(ReserveJourney()), onChoice = {}) } }
    state("313.7", "화면 내용이 바뀜") { OnApp { ReserveConfirmCard(ReserveCard.Journey(changed), onChoice = {}, before = journey) } }
    screen("인증 · 결제 대기")
    state("315.5", "플로팅 버튼을 누름") { OnApp { GuideCardView(GuideCard.WAITING, onChoice = {}) } }
    screen("지금 화면을 모름")
    state("402.1", "기본") { OnApp(dimmed = false) { Lost() } }
    state("402.3", "찾는 중") { OnApp(dimmed = false) { Looking() } }
    screen("앱 없음")
    state("404.1", "기본") { OnApp { Start(StartCard.NOT_INSTALLED, null) } }
    screen("연결 끊김")
    state("406.2", "더 갈 수 없을 때") { OnApp { Offline() } }
    state("406.3", "다시 해 보는 중") { OnApp { Offline(trying = true) } }
    screen("목표 완료")
    state("501.1", "기본") { OnApp(dimmed = false) { Done() } }
    screen("안내 종료")
    state("503.1", "기본") { OnApp { GuideCardView(GuideCard.ENDED, onChoice = {}) } }
}

private val heard = listOf(CardValue(ValueIcon.ARRIVAL, "대전 도착"), CardValue(ValueIcon.DATE, "내일 17일(목)"))
private val journey = ReserveJourney("서울 → 대전", "12월 17일(목) 15:45", "18호차 6C, 어른 1명")
private val changed = journey.copy(date = "12월 17일(목) 16:10")

@Composable
private fun Start(card: StartCard, values: List<CardValue>?) = StartCardView(
    card = card, goal = "기차표 예매", appName = "코레일+", values = null, learningNotice = false, onChoice = {}, onClose = {}, valueRows = values,
)

@Composable
private fun Candidates() = AnswerCandidates(
    prompt = AnswerPrompt("gallery", "어떤 일을 도와드릴까요?", listOf("배달의민족", "쿠팡")),
    onAnswer = {}, onSpeak = {}, onType = {}, onClose = {},
    appIcon = { appIcon(if (it == "배달의민족") BAEMIN else COUPANG) },
)

@Composable
private fun Full() = DotoriCard(
    "기차표 예매, 맞으세요?", body = "시간은 화면에서 함께 골라요", onClose = {},
    values = listOf(
        CardValue(ValueIcon.DEPARTURE, "서울 출발"), CardValue(ValueIcon.ARRIVAL, "대전 도착"),
        CardValue(ValueIcon.DATE, "내일 17일(목) 오후"), CardValue(ValueIcon.PASSENGERS, "어른 2명"),
    ),
) { ChoiceButtons("수정하기", "네, 맞아요", onChoice = {}) }

@Composable
private fun Explain() = GuideCardView(GuideCard.MENU, onChoice = {}, title = "도착역을 고르는 칸이에요. 이 칸을 눌러야 대전으로 바꿀 수 있어요")

@Composable
private fun Asking() = DotoriCard("알아보고 있어요", tori = ToriPose.Calm, sign = ToriSign.Wait) { SingleButton("닫기", {}, primary = false) }

@Composable
private fun Checking() = ReserveConfirmCard(ReserveCard.Checking, onChoice = {}, checkingAction = { SingleButton("끝내기", {}, primary = false) })

/** 디자인에는 없고 지금 앱의 313에는 있는 것. */
@Composable
private fun Spoken() = ReserveConfirmCard(ReserveCard.Journey(journey), onChoice = {}, voiceAction = { TextButton({}) { Text("직접 말하기") } })

@Composable
private fun Lost() = DotoriCard(
    "이 화면은 잘 모르겠어요", body = "뒤로 가기로 코레일+ 첫 화면에 가 주시면 이어서 할게요", tori = ToriPose.Lost, dimmed = false,
) { ChoiceButtons("끝내기", "다시 찾아보기", onChoice = {}, emphasizePrimary = false) }

@Composable
private fun Looking() = DotoriCard("화면을 살펴보고 있어요", tori = ToriPose.Calm, sign = ToriSign.Wait, dimmed = false) { SingleButton("끝내기", {}, primary = false) }

@Composable
private fun Done() = DoneCard(onClose = {})

/** 「다시 해 보기」는 처음에 안 되고 두 번째에 된다. 안 되면 토리가 고개를 젓고 버튼이 돌아온다(406.2 → 406.3 → 406.2). */
@Composable
private fun Offline(trying: Boolean = false) {
    val view = LocalView.current
    var tries by remember { mutableIntStateOf(0) }
    var failures by remember { mutableIntStateOf(0) }
    var waiting by remember { mutableStateOf(trying) }
    var back by remember { mutableStateOf(false) }
    LaunchedEffect(tries) {
        if (tries == 0) return@LaunchedEffect
        delay(1900)
        waiting = false
        if (tries == 1) {
            failures++
            DotoriHaptics(view).play(DotoriHaptic.RETRY_FAILED)
        } else {
            back = true
        }
    }
    DotoriCard(
        title = if (back) "다시 연결됐어요" else if (waiting) "다시 연결하고 있어요" else "지금 연결이 안 돼요",
        body = if (back) null else "인터넷이 연결되면 이어서 도와드릴게요",
        tori = if (back) ToriPose.Joy else ToriPose.Lost,
        offline = !back,
        retryFailures = failures,
    ) {
        if (back) {
            SingleButton("닫기", onClick = {})
        } else {
            ChoiceButtons(
                "끝내기", "다시 해 보기", onChoice = { if (it == Choice.Primary) { waiting = true; tries++ } },
                waitingLabel = if (waiting) "연결하고 있어요" else null,
            )
        }
    }
}

/** 버튼의 상태와 두 눈. */
@Composable
private fun Buttons() = Stack {
    val wide = Modifier.fillMaxWidth()
    ChoiceButtons("수정하기", "네, 맞아요", onChoice = {})
    ChoiceButtons("수정하기", "코레일+ 열기", onChoice = {}, primaryEnabled = false, disabledReason = "지금은 코레일+를 열 수 없어요. 잠시 뒤 다시 눌러 주세요")
    ChoiceButtons("끝내기", "다시 해 보기", onChoice = {}, waitingLabel = "연결하고 있어요")
    ChoiceButtons("다시 말하기", "안내 계속하기", onChoice = {})
    ChoiceButtons("계속하기", "안내 끝내기", onChoice = {}, emphasizePrimary = false)
    ChoiceButtons("계속 쓰기", "탈퇴하기", onChoice = {}, emphasizePrimary = false, danger = true)
    DotoriPrimaryButton("듣고 있어요", {}, wide, state = ButtonState.Listening, level = { .5f })
    DotoriPrimaryButton("말하기", {}, wide, icon = painterResource(R.drawable.ic_mic))
    SingleButton("끝내기", onClick = {}, primary = false)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        DotoriEyes(EyesMode.Waiting)
        DotoriEyes(EyesMode.Listening, level = { 0f })
        DotoriEyes(EyesMode.Listening)
        DotoriEyes(EyesMode.Listening, level = { 1f })
    }
}
