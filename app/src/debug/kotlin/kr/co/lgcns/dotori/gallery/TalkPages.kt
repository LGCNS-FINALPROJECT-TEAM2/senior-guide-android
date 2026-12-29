package kr.co.lgcns.dotori.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kr.co.lgcns.dotori.guide.input.TextReason
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.DotoriSmallButton
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.home.HomeNotice
import kr.co.lgcns.dotori.ui.home.HomeScreen
import kr.co.lgcns.dotori.ui.home.HomeUiState
import kr.co.lgcns.dotori.ui.input.VoicePanel
import kr.co.lgcns.dotori.ui.input.VoiceState
import kr.co.lgcns.dotori.ui.input.WriteScreen

internal val talkPages = SampleGroup("홈과 듣기") {
    screen("홈")
    state("109", "눌러 보기") { TalkDemo() }
    state("109.1", "기본") { Home() }
    state("109.2", "듣는 중") { Home { it.copy(voice = VoiceState.READY) } }
    state("109.3", "알아보는 중") { Home { it.copy(voice = VoiceState.THINKING, heard = HEARD) } }
    state("109.4", "못 끝낸 일이 있을 때") { Home { it.copy(notice = HomeNotice.Unfinished("대전 가는 기차표 예매", "열차 고르기부터", app = KORAIL)) } }
    state("109.5", "접근성이 꺼짐") { Home { it.copy(notice = HomeNotice.ServiceOff) } }
    state("109.6", "마이크를 거절함") { Home { it.copy(micOff = true) } }
    state("109.7", "플로팅 버튼을 꺼 둠") { Home { it.copy(notice = HomeNotice.ToriButtonOff) } }
    state("109.9", "이름이 없는 사용자") { Home { it.copy(name = null) } }
    state("109.10", "인터넷 끊김") { Home { it.copy(offline = true) } }
    state("109.12", "외부 인공지능 이용을 껐을 때") { Home { it.copy(notice = HomeNotice.AiOff) } }
    state("109.15", "못 알아들음") { Home { it.copy(voice = VoiceState.RETRY) } }
    state("109.2a", "마이크를 여는 중") { Home { it.copy(voice = VoiceState.OPENING) } }
    state("109.15a", "앱이 스스로 다시 듣는 중") { HomeScreen(home.copy(voice = VoiceState.RETRY), onSettings = {}) }
    state("109.1a", "지금 앱의 홈") { NowInApp(home) }
    state("109.3a", "지금 앱의 안내 중") { NowInApp(home.copy(voice = VoiceState.THINKING, heard = HEARD)) }
    screen("음성 요청")
    state("202", "눌러 보기") { TalkDemo(over = true) }
    state("202.1", "기본") { Over(VoiceState.READY) }
    state("202.2", "말하는 중") { Over(VoiceState.SPEAKING) }
    state("202.3", "생각 중") { Over(VoiceState.THINKING) }
    state("202.5", "못 알아들음") { Over(VoiceState.RETRY) }
    state("202.1a", "마이크를 여는 중") { Over(VoiceState.OPENING) }
    screen("텍스트 요청")
    state("203.1", "기본") { Write() }
    state("203.2", "쓴 뒤") { Write("내일 대전 가는 기차표") }
    state("203.3", "길게 쓸 때") { Write("내일 오후에 서울에서 대전 가는 기차표 두 장 예매하고 싶은데 창가 자리로 해 줘") }
    state("203.1a", "마이크를 거절해서 옴") { Write(reason = TextReason.MIC_DENIED) }
}

private const val HEARD = "내일 대전 가는 기차표 예매해 줘"
private val home = HomeUiState(activeGuideText = null, debugVersion = null, name = "영희")

/** 듣는 화면도 앱에서처럼 말하기 전의 홈에서 시작한다. 잎의 크기는 그때 정해진다. */
@Composable
private fun Home(change: (HomeUiState) -> HomeUiState = { it }) {
    var state by remember { mutableStateOf(change(home).copy(voice = null)) }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        state = change(home)
    }
    HomeScreen(state, onRetry = {}, onSettings = {}, level = { 0f }, appIcon = { appIcon(it) })
}

/** 앱이 이름을 모르고, 설정(110) 대신 소리를 켜고 끄는 버튼이 있는 지금의 모습. */
@Composable
private fun NowInApp(state: HomeUiState) = HomeScreen(state.copy(name = null, debugVersion = "0.1.0")) {
    Box(Modifier.heightIn(min = DotoriTokens.MIN_TOUCH_TARGET_DP.dp), Alignment.Center) { DotoriSmallButton("소리 안내 켜짐", {}) }
}

@Composable
private fun Over(state: VoiceState) = Box(Modifier.fillMaxSize().background(TargetApp)) {
    VoicePanel(state, onToText = {}, onStop = {}, onRetry = {}, heard = HEARD, level = { 0f })
}

/** [text]를 주면 사람이 쓴 것처럼 입력란에 넣는다. */
@Composable
private fun Write(text: String? = null, reason: TextReason? = null) {
    val root = LocalView.current as RootForTest
    WriteScreen(reason, canUseMic = reason == null, onSend = {}, onMic = {}, onBack = {})
    LaunchedEffect(Unit) {
        if (text == null) return@LaunchedEffect
        delay(500)
        fun SemanticsNode.find(): SemanticsNode? = if (SemanticsActions.SetText in config) this else children.firstNotNullOfOrNull { it.find() }
        root.semanticsOwner.rootSemanticsNode.find()?.config?.get(SemanticsActions.SetText)?.action?.invoke(AnnotatedString(text))
    }
}

/** 누르면 정해 둔 시간대로 바뀐다: 0.3초 뒤 열리고, 2초 뒤 말하고, 1.5초 뒤 알아본다. 두 번째에는 못 듣고, 세 번째에는 마이크가 늦게 열린다. */
@Composable
private fun TalkDemo(over: Boolean = false) {
    val scope = rememberCoroutineScope()
    var voice by remember { mutableStateOf<VoiceState?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    val listen = {
        tries++
        job?.cancel()
        voice = VoiceState.OPENING
        job = scope.launch {
            delay(if (tries % 3 == 0) 1500 else 300)
            voice = VoiceState.READY
            delay(2000)
            voice = VoiceState.SPEAKING
            delay(1500)
            voice = if (tries % 3 == 2) VoiceState.RETRY else VoiceState.THINKING
        }
    }
    val stop = { job?.cancel(); voice = null }
    if (over) {
        LaunchedEffect(Unit) { listen() }
        Box(Modifier.fillMaxSize().background(TargetApp)) {
            voice?.let { VoicePanel(it, onToText = stop, onStop = stop, onRetry = listen, heard = HEARD) }
                ?: DotoriPrimaryButton("다시 열기", listen, Modifier.align(Alignment.Center))
        }
    } else {
        HomeScreen(home.copy(voice = voice, heard = HEARD), onTalk = listen, onStop = stop, onRetry = listen, onSettings = {})
    }
}
