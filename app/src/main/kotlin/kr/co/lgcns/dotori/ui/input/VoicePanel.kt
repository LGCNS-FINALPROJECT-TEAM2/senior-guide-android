package kr.co.lgcns.dotori.ui.input

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DotoriScrim
import kr.co.lgcns.dotori.ui.component.DotoriSmallButton
import kr.co.lgcns.dotori.ui.component.SnugText
import kr.co.lgcns.dotori.ui.component.TalkButtons
import kr.co.lgcns.dotori.ui.component.TalkMode
import kr.co.lgcns.dotori.ui.component.TalkStage
import kr.co.lgcns.dotori.ui.component.ignoreEarlyPress
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.component.rememberTalkLook
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/** 202 말하기 화면의 상태(화면 명세 202: 기본 · 말하는 중 · 생각 중 · 못 알아들음). [OPENING]은 마이크가 열리기 전이다. */
internal enum class VoiceState { OPENING, READY, SPEAKING, THINKING, RETRY }

/**
 * 버튼 그룹의 모습으로 옮긴다.
 *
 * @param asksAgain 못 들었을 때 「다시 말하기」를 기다리면 true. false면 앱이 스스로 다시 듣는 것이라 듣는 모습 그대로다.
 */
internal fun VoiceState.talkMode(asksAgain: Boolean): TalkMode = when (this) {
    VoiceState.OPENING -> TalkMode.Opening
    VoiceState.READY, VoiceState.SPEAKING -> TalkMode.Listening
    VoiceState.THINKING -> TalkMode.Thinking
    VoiceState.RETRY -> if (asksAgain) TalkMode.Missed else TalkMode.Listening
}

/** 듣는 동안의 토리. 말하기 전에는 부르는 쪽이 정하므로 null이다. */
internal val TalkMode.pose: ToriPose?
    get() = when (this) {
        TalkMode.Listening -> ToriPose.Listen
        TalkMode.Thinking -> ToriPose.Think
        TalkMode.Missed -> ToriPose.Lost
        else -> null
    }

/** 듣는 동안 토리가 하는 말. [more]는 그 아래에 보통 굵기로 붙는 들은 말이고, [large]면 홈에서 인사와 같은 크기로 보인다. */
internal data class TalkWords(val title: String, val more: String? = null, val large: Boolean = false)

/** [said]일 때의 말. 말하기 전과 마이크를 여는 동안에는 null이다. */
@Composable
internal fun talkWords(said: TalkMode, voice: VoiceState?, example: String, heard: String?): TalkWords? = when (said) {
    TalkMode.Listening -> when {
        // 두 문장이라 한 줄에 안 들어간다. 낱말 가운데가 아니라 문장에서 줄을 바꾼다.
        voice == VoiceState.RETRY -> TalkWords(stringResource(R.string.voice_retry).replace(". ", ".\n"))
        example.isBlank() -> null
        else -> TalkWords(stringResource(R.string.design_say_like, example))
    }
    TalkMode.Thinking -> TalkWords(
        title = stringResource(R.string.design_looking),
        more = heard?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.design_heard, it) },
        large = true,
    )
    TalkMode.Missed -> TalkWords(stringResource(R.string.design_missed), large = true)
    else -> null
}

/** TalkBack이 스스로 알릴 말인지: 알아보는 중의 들은 말과 못 들었다는 말. 말할 거리까지 소리 내어 읽으면 그 소리가 부탁으로 들어간다. */
internal fun announced(said: TalkMode, voice: VoiceState?): Boolean =
    said == TalkMode.Thinking || said == TalkMode.Missed || voice == VoiceState.RETRY

/** 글이 [key]로 바뀌면 새 글이 옅게 나타나고, [gone]이면 자리는 그대로 두고 사라진다. 처음 보일 때는 움직이지 않는다. */
@Composable
internal fun Modifier.wordsFade(key: Any?, gone: Boolean): Modifier {
    val moving = motionAllowed()
    var shown by remember { mutableStateOf(false) }
    val enter = remember(key) { Animatable(if (shown && moving) 0f else 1f) }
    LaunchedEffect(key) {
        shown = true
        enter.animateTo(1f, tween(DotoriTokens.WORDS_FADE_MS))
    }
    val stay by animateFloatAsState(if (gone) 0f else 1f, tween(DotoriTokens.WORDS_FADE_MS), label = "words")
    return graphicsLayer { alpha = enter.value * stay }.then(if (gone) Modifier.clearAndSetSemantics {} else Modifier)
}

/**
 * 202 다른 앱 위의 듣기. 화면 전체를 덮는 창 하나에 이것만 그린다: 딤, 오른쪽 위 「그만하기」, 토리의 말풍선, 토리, 버튼 그룹.
 * 창을 띄우고 닫는 일은 부르는 쪽([kr.co.lgcns.dotori.interaction.overlay])이 한다. 카드는 듣는 동안 띄우지 않는다.
 *
 * - 듣는 중: 말풍선에 「「내일 대전 가는 기차표」처럼 말씀하시면 돼요」. 말을 시작하면([VoiceState.SPEAKING]) 사라진다.
 * - 알아보는 중: 「알아보고 있어요」와 들은 말([heard]). 버튼 그룹은 「잠시만요」 하나이고 눌리지 않는다.
 * - 못 들음: 「잘 듣지 못했어요」와 「다시 말하기」. [onRetry]를 주지 않으면 앱이 스스로 다시 듣는 것으로 보고 「듣고 있어요」를 그대로 둔다.
 *
 * @param example 말할 거리. 빈 글이면 말풍선을 두지 않는다.
 * @param level 소리의 크기(0 ~ 1). 인식기가 주지 않으면 null이고, 그때는 눈동자가 그대로다.
 * @param insets 상태 표시줄과 내비게이션 바. 접근성 창에는 저절로 오지 않을 수 있어서 그때는 currentWindowMetrics에서 읽어 준다.
 */
@Composable
internal fun VoicePanel(
    state: VoiceState,
    onToText: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    example: String = stringResource(R.string.design_example),
    heard: String? = null,
    level: () -> Float? = { null },
    insets: WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
) {
    val colors = LocalDotoriColors.current
    val look = rememberTalkLook(state.talkMode(asksAgain = onRetry != null))
    val words = talkWords(look.said, state, example, heard)
    val bars = insets.asPaddingValues()
    val name = stringResource(R.string.app_name)
    Box(modifier.fillMaxSize().semantics { paneTitle = name }) {
        DotoriScrim(navigationBar = bars.calculateBottomPadding(), statusBar = bars.calculateTopPadding())
        TalkStage(
            pose = look.said.pose ?: ToriPose.Calm,
            tori = DotoriTokens.LISTEN_TORI_DP,
            wordsGap = DotoriTokens.LISTEN_WORDS_GAP_DP,
            top = {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = DotoriTokens.TOP_BAR_HEIGHT_DP.dp).padding(horizontal = DotoriTokens.TOP_BAR_PADDING_DP.dp),
                    Arrangement.End, Alignment.CenterVertically,
                ) {
                    DotoriSmallButton(stringResource(R.string.voice_stop), onStop, color = colors.card)
                }
            },
            words = {
                if (words != null) {
                    SpeechBubble(
                        words,
                        Modifier.wordsFade(words, gone = state == VoiceState.SPEAKING)
                            .semantics(mergeDescendants = true) { if (announced(look.said, state)) liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
            buttons = { TalkButtons(look.shown, onTalk = { onRetry?.invoke() }, onType = onToText, level = level) },
            modifier = Modifier.windowInsetsPadding(insets).ignoreEarlyPress(),
            onTori = onRetry.takeIf { look.shown == TalkMode.Missed },
        )
    }
}

/** 토리의 말풍선. 가운데에 두고 꼬리가 아래의 토리를 향한다. 두 줄이 되면 상자를 가장 긴 줄에 맞춰 줄인다. */
@Composable
private fun SpeechBubble(words: TalkWords, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    Column(
        modifier = modifier
            .padding(horizontal = DotoriTokens.HOME_GROUP_MARGIN_DP.dp)
            .padding(bottom = DotoriTokens.LISTEN_TAIL_HEIGHT_DP.dp)
            .wrapContentWidth()
            .widthIn(max = DotoriTokens.LISTEN_BUBBLE_MAX_WIDTH_DP.dp)
            .drawBehind {
                val half = DotoriTokens.LISTEN_TAIL_WIDTH_DP.dp.toPx() / 2
                val tail = Path().apply {
                    moveTo(size.width / 2 - half, size.height - 1)
                    lineTo(size.width / 2 + half, size.height - 1)
                    lineTo(size.width / 2, size.height + DotoriTokens.LISTEN_TAIL_HEIGHT_DP.dp.toPx())
                    close()
                }
                drawPath(tail, colors.say)
            }
            .background(colors.say, RoundedCornerShape(DotoriTokens.BUBBLE_CORNER_DP.dp))
            .padding(horizontal = DotoriTokens.LISTEN_BUBBLE_PADDING_X_DP.dp, vertical = DotoriTokens.LISTEN_BUBBLE_PADDING_Y_DP.dp),
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.NOTICE_LINE_GAP_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SnugText(words.title.keepTogether(), DotoriType.say, color = colors.onSay)
        if (words.more != null) SnugText(words.more.keepTogether(), DotoriType.body, color = colors.onSay, maxLines = DotoriTokens.HEARD_MAX_LINES)
    }
}

@Preview(name = "202 듣는 중", widthDp = 360, heightDp = 780)
@Preview(name = "202 듣는 중 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun ListeningPreview() {
    DotoriTheme { VoicePanel(VoiceState.READY, onToText = {}, onStop = {}) }
}

@Preview(name = "202 못 들음", widthDp = 360, heightDp = 780)
@Composable
private fun MissedPreview() {
    DotoriTheme { VoicePanel(VoiceState.RETRY, onToText = {}, onStop = {}, onRetry = {}) }
}
