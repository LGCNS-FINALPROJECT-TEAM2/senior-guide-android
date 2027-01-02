package kr.co.lgcns.dotori

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kr.co.lgcns.dotori.guide.input.InputStep
import kr.co.lgcns.dotori.interaction.voice.SpeechEvent
import kr.co.lgcns.dotori.interaction.voice.SpeechInput
import kr.co.lgcns.dotori.ui.home.HomeScreen
import kr.co.lgcns.dotori.ui.home.HomeUiState
import kr.co.lgcns.dotori.ui.input.TextInputBar
import kr.co.lgcns.dotori.ui.input.VoicePanel
import kr.co.lgcns.dotori.ui.input.VoiceState
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/**
 * 도토리 앱 홈. 안내가 시작되면 202 말하기 또는 203 글자 입력을 띄우고, 받은 목표를 공통 실행 기반에 한 번 넘긴다.
 * [toriEntry]가 바뀌면(다른 앱 위 토리 버튼으로 열림) 추가 터치 없이 바로 듣는다. 마이크가 꺼져 있으면 203으로 간다.
 */
@Composable
internal fun DotoriApp(app: DotoriApplication, toriEntry: Int = 0) {
    val context = LocalContext.current
    val inputHelp = stringResource(R.string.menu_input_help)
    val speech = remember { SpeechInput(context.applicationContext) }
    // 입력 단계는 앱에 둔다. 회전 · 글자 크기 변경으로 화면이 다시 만들어져도 이어진다(#30 리뷰 ②).
    val input = app.input
    val flow = input.flow
    val step = input.step
    var voice by remember {
        mutableStateOf(if ((step as? InputStep.Listen)?.retry == true) VoiceState.RETRY else VoiceState.READY)
    }

    fun go(next: InputStep) {
        when (next) {
            is InputStep.Send -> {
                speech.cancel()
                if (app.submitGoal(next.text, next.mode)) input.moveTo(next)
            }
            InputStep.Ignored -> Unit
            is InputStep.Listen -> {
                voice = if (next.retry) VoiceState.RETRY else VoiceState.READY
                input.moveTo(next)
            }
            is InputStep.Type -> {
                speech.cancel()
                app.menu?.stepChanged("203", inputHelp)
                input.moveTo(next)
            }
        }
    }

    fun begin(micGranted: Boolean) = go(flow.begin(micGranted, speech.isAvailable()))

    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (app.canReadScreen && !app.protecting && input.step == null) begin(granted)
    }

    // 안내가 끝나면 입력도 처음으로 돌린다.
    LaunchedEffect(app.activeSource) {
        if (app.activeSource == null) {
            speech.cancel()
            input.clear()
        }
    }
    // 토리 버튼으로 열렸으면 바로 듣기 시작(권한이 없으면 묻지 않고 203).
    LaunchedEffect(toriEntry) {
        if (toriEntry > 0 && app.activeSource == GuideSource.TORI && step == null && app.goal == null) begin(context.hasMic())
    }
    // 202에 들어갈 때마다 한 번 듣는다. 화면이 다시 만들어지면 같은 202를 다시 듣는다(실패로 세지 않음).
    LaunchedEffect(input.attempt) {
        val listening = input.step as? InputStep.Listen ?: return@LaunchedEffect
        if (!app.canReadScreen || app.protecting) return@LaunchedEffect
        voice = if (listening.retry) VoiceState.RETRY else VoiceState.READY
        app.menu?.silence()
        speech.listen { event ->
            if (input.step !is InputStep.Listen || app.activeSource == null) return@listen
            when (event) {
                SpeechEvent.Ready -> if (voice != VoiceState.RETRY) voice = VoiceState.READY
                SpeechEvent.Speaking -> voice = VoiceState.SPEAKING
                SpeechEvent.Thinking -> voice = VoiceState.THINKING
                is SpeechEvent.Heard -> go(flow.heard(event.text))
                SpeechEvent.Missed -> go(flow.voiceFailed())
                SpeechEvent.NoPermission -> go(flow.micLost())
                SpeechEvent.Unavailable -> go(flow.unavailable())
            }
        }
    }
    DisposableEffect(app) {
        val cancel = { speech.cancel() }
        app.cancelListening = cancel
        onDispose {
            if (app.cancelListening === cancel) app.cancelListening = null
            speech.cancel()
        }
    }

    DotoriTheme {
        if (app.activeSource != null) app.GuideControls()
        HomeScreen(
            state = HomeUiState.initial(
                isDebug = BuildConfig.DEBUG,
                versionName = BuildConfig.VERSION_NAME,
            ).copy(activeGuideText = when {
                !app.connected -> stringResource(R.string.guide_connect_hint)
                app.goal != null -> stringResource(R.string.goal_sent, app.goal?.text.orEmpty())
                app.activeSource != null && step == null -> stringResource(R.string.guide_ready)
                else -> null
            }),
        ) {
            val current = step
            if (app.connected) {
                TextButton(onClick = { app.changeSound(!app.soundOn) }) {
                    Text(stringResource(if (app.soundOn) R.string.menu_sound_on else R.string.menu_sound_off))
                }
            }
            when {
                !app.connected -> Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text(stringResource(R.string.guide_connect)) }
                app.activeSource == null -> Button(onClick = {
                    if (!app.startGuide(GuideSource.HOME)) return@Button
                    if (context.hasMic()) begin(true) else microphone.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text(stringResource(R.string.guide_start)) }
                current is InputStep.Listen -> VoicePanel(
                    state = voice,
                    onToText = { go(flow.chooseTyping()) },
                    onStop = { app.closeGuide() },
                )
                current is InputStep.Type -> TextInputBar(
                    reason = current.reason,
                    enabled = !app.interrupted && !app.protecting,
                    canUseMic = context.hasMic() && speech.isAvailable(),
                    onSend = { go(flow.typed(it)) },
                    onMic = { go(flow.begin(context.hasMic(), speech.isAvailable())) },
                    resetKey = current,
                )
                else -> Button(onClick = { app.closeGuide() }) { Text(stringResource(R.string.guide_close)) }
            }
        }
    }
}

private fun Context.hasMic(): Boolean =
    checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
