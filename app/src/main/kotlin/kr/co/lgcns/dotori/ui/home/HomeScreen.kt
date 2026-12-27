package kr.co.lgcns.dotori.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.DotoriSecondaryButton
import kr.co.lgcns.dotori.ui.component.DotoriSmallButton
import kr.co.lgcns.dotori.ui.component.OfflineBanner
import kr.co.lgcns.dotori.ui.component.TalkButtons
import kr.co.lgcns.dotori.ui.component.TalkLayout
import kr.co.lgcns.dotori.ui.component.TalkMode
import kr.co.lgcns.dotori.ui.component.TalkStage
import kr.co.lgcns.dotori.ui.component.ignoreEarlyPress
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.component.rememberTalkLook
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.input.TalkWords
import kr.co.lgcns.dotori.ui.input.VoiceState
import kr.co.lgcns.dotori.ui.input.announced
import kr.co.lgcns.dotori.ui.input.pose
import kr.co.lgcns.dotori.ui.input.talkMode
import kr.co.lgcns.dotori.ui.input.talkWords
import kr.co.lgcns.dotori.ui.input.wordsFade
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/**
 * 109 홈. 위에서부터 로고와 「설정」, 인사, 예시나 알림 하나, 토리, 말하기 버튼 그룹이다.
 * 「말하기」를 누르면 화면을 바꾸지 않고 그 자리에서 듣는다([HomeUiState.voice]). 글과 오른쪽 칸과 토리의 자세만 바뀌고 「설정」 자리에 「그만하기」가 온다.
 *
 * TalkBack이 읽는 순서 = 인사 → 예시나 알림 → 「말하기」 → 「글자로 쓰기」 → 「설정」. 토리와 잎은 읽지 않는다.
 * 듣는 동안에는 말할 거리를 맨 끝으로 보낸다. 먼저 읽으면 그 소리가 부탁으로 들어간다.
 *
 * @param onTalk 「말하기」. 접근성이 꺼져 있을 때도 불리므로 그때는 부르는 쪽이 켜는 순서(106)로 보낸다. 「글자로 쓰기」도 같다.
 * @param onRetry 주면 못 들었을 때([VoiceState.RETRY]) 「다시 말하기」를 보인다. 주지 않으면 앱이 스스로 다시 듣는 것으로 보고 「듣고 있어요」를 그대로 둔다.
 * @param onNotice 알림([HomeUiState.notice])의 버튼.
 * @param onSettings 주지 않으면 「설정」을 두지 않는다.
 * @param level 소리의 크기(0 ~ 1). 인식기가 주지 않으면 null이다.
 * @param appIcon 못 끝낸 일의 앱 아이콘을 패키지 이름으로 돌려준다. 모르면 null이고, 그때는 글만 보인다.
 * @param actions 디자인에 없고 지금 앱에만 있는 것(소리 켜고 끄기)을 두는 자리. 말하기 전과 안내하는 동안(「알아보고 있어요」)에 글 아래에 보인다.
 */
@Composable
internal fun HomeScreen(
    state: HomeUiState,
    onTalk: () -> Unit = {},
    onType: () -> Unit = {},
    onStop: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
    onMicOn: () -> Unit = {},
    onNotice: () -> Unit = {},
    onSettings: (() -> Unit)? = null,
    level: () -> Float? = { null },
    appIcon: @Composable (String) -> Painter? = { null },
    actions: @Composable () -> Unit = {},
) {
    val mode = state.voice?.talkMode(asksAgain = onRetry != null) ?: if (state.micOff) TalkMode.MicOff else TalkMode.Idle
    val look = rememberTalkLook(mode)
    val example = state.example ?: stringResource(R.string.design_example)
    val words = talkWords(look.said, state.voice, example, state.heard)
    val notice = state.notice.takeIf { words == null }
    val smile = welcomePose()
    val talk = { if (mode == TalkMode.Missed) onRetry?.invoke() else if (mode == TalkMode.Idle) onTalk() }
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    // 잎은 말하기 전의 글에 맞춰 두고 듣는 동안에는 움직이지 않는다.
    var leafEnd by remember { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize()) {
        Leaf(statusBar = bars.getTop(LocalDensity.current)) { leafEnd }
        TalkStage(
            pose = look.said.pose ?: if (notice?.blocks == true) ToriPose.Nap else if (state.offline) ToriPose.Lost else smile,
            tori = if (notice != null || state.offline) DotoriTokens.HOME_TORI_NOTICE_DP else DotoriTokens.HOME_TORI_DP,
            wordsGap = DotoriTokens.HOME_WORDS_GAP_DP,
            top = {
                HomeTop(
                    stop = look.shown != TalkMode.Idle && look.shown != TalkMode.MicOff,
                    state = state, onStop = onStop, onSettings = onSettings,
                )
            },
            words = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    HomeWords(state, words, example, announced = announced(look.said, state.voice), quiet = notice != null)
                    if (notice != null) NoticeBox(notice, onNotice, appIcon)
                    if (words == null || look.said == TalkMode.Thinking) actions()
                }
            },
            buttons = {
                TalkButtons(look.shown, onTalk = { talk() }, onType = onType, onMicOn = onMicOn, quiet = notice?.blocks == true, level = level)
            },
            modifier = Modifier.windowInsetsPadding(bars).ignoreEarlyPress(),
            wordsModifier = Modifier
                .semantics { if (look.said == TalkMode.Listening) traversalIndex = READ_LAST }
                .onPlaced { if (words == null || leafEnd == 0) leafEnd = it.positionInRoot().y.roundToInt() },
            onTori = if (look.shown == TalkMode.Idle || look.shown == TalkMode.Missed) ({ talk() }) else null,
        )
    }
}

/** 상단 바와 그 아래의 배너. 상단 바는 눈에는 맨 위지만 TalkBack은 맨 끝에 읽고, 배너는 인사보다 먼저 읽는다. */
@Composable
private fun HomeTop(stop: Boolean, state: HomeUiState, onStop: () -> Unit, onSettings: (() -> Unit)?) {
    val colors = LocalDotoriColors.current
    Column {
        Row(
            modifier = Modifier
                .semantics { isTraversalGroup = true; traversalIndex = READ_LATER }
                .fillMaxWidth()
                .heightIn(min = DotoriTokens.TOP_BAR_HEIGHT_DP.dp)
                .padding(horizontal = DotoriTokens.TOP_BAR_PADDING_DP.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Icon(painterResource(R.drawable.logo_dotori), contentDescription = stringResource(R.string.app_name), tint = colors.ink)
                Image(painterResource(R.drawable.logo_dotori_dots), contentDescription = null)
            }
            // 「그만하기」를 두 번 누른 것이 같은 자리에 돌아온 「설정」을 누르지 않게, 바뀔 때마다 잠깐 누름을 받지 않는다.
            key(stop) {
                val click = if (stop) onStop else onSettings
                if (click != null) {
                    DotoriSmallButton(
                        stringResource(if (stop) R.string.voice_stop else R.string.design_settings), click,
                        Modifier.ignoreEarlyPress(), halo = colors.background,
                    )
                }
            }
        }
        if (state.offline) {
            OfflineBanner(
                Modifier
                    .semantics { traversalIndex = READ_FIRST }
                    .padding(start = DotoriTokens.TOP_BAR_PADDING_DP.dp, top = DotoriTokens.BANNER_TOP_GAP_DP.dp, end = DotoriTokens.TOP_BAR_PADDING_DP.dp),
            )
        }
        if (state.debugVersion != null) {
            Text(
                stringResource(R.string.debug_version, state.debugVersion),
                Modifier.semantics { traversalIndex = READ_LATER }.padding(horizontal = DotoriTokens.TOP_BAR_PADDING_DP.dp),
                color = colors.sub, style = DotoriType.small,
            )
        }
    }
}

/** 인사와 예시 한 줄. 듣는 동안에는 같은 자리에 토리가 하는 말([words])이 온다. [quiet]면 예시를 두지 않는다(그 자리에 알림이 온다). */
@Composable
private fun HomeWords(state: HomeUiState, words: TalkWords?, example: String, announced: Boolean, quiet: Boolean) {
    val colors = LocalDotoriColors.current
    val greeting = if (state.name.isNullOrBlank()) stringResource(R.string.text_hint) else stringResource(R.string.design_greeting, state.name)
    val spoken = stringResource(R.string.design_example_spoken, example)
    val more = when {
        words != null -> words.more
        quiet -> null
        state.activeGuideText != null -> state.activeGuideText
        example.isBlank() -> null
        else -> stringResource(R.string.design_example_line, example)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .wordsFade(words, gone = state.voice == VoiceState.SPEAKING)
            .padding(horizontal = DotoriTokens.HOME_WORDS_PADDING_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.HOME_EXAMPLE_GAP_DP.dp),
    ) {
        Text(
            text = (words?.title ?: greeting).keepTogether(),
            modifier = Modifier.semantics {
                heading()
                if (announced) liveRegion = LiveRegionMode.Polite
            },
            color = colors.ink,
            style = if (words == null || words.large) DotoriType.titleLarge else DotoriType.title,
            textAlign = TextAlign.Center,
        )
        if (more != null) {
            Text(
                text = more.keepTogether(),
                modifier = if (words == null && state.activeGuideText == null) {
                    Modifier.clearAndSetSemantics { contentDescription = spoken }
                } else {
                    Modifier.semantics { if (announced) liveRegion = LiveRegionMode.Polite }
                },
                color = colors.sub,
                style = DotoriType.body,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                maxLines = if (words == null) Int.MAX_VALUE else DotoriTokens.HEARD_MAX_LINES,
            )
        }
    }
}

/** 알릴 것 하나. 읽는 상자라 면 없이 선만 두르고, 면은 버튼에만 있다. */
@Composable
private fun NoticeBox(notice: HomeNotice, onClick: () -> Unit, appIcon: @Composable (String) -> Painter?) {
    val colors = LocalDotoriColors.current
    val (title, body, button) = when (notice) {
        is HomeNotice.Unfinished -> Triple(notice.task, notice.step, stringResource(R.string.menu_resume))
        HomeNotice.ServiceOff -> Triple(stringResource(R.string.design_service_off), stringResource(R.string.design_off_body), stringResource(R.string.design_turn_on_again))
        HomeNotice.ToriButtonOff -> Triple(stringResource(R.string.design_tori_off), stringResource(R.string.design_tori_off_body), stringResource(R.string.design_tori_on))
        HomeNotice.AiOff -> Triple(stringResource(R.string.design_ai_off), stringResource(R.string.design_off_body), stringResource(R.string.design_open_settings))
    }
    val icon = (notice as? HomeNotice.Unfinished)?.app?.let { appIcon(it) }
    val align = if (icon == null) TextAlign.Center else TextAlign.Start
    Column(
        modifier = Modifier
            .padding(horizontal = DotoriTokens.HOME_GROUP_MARGIN_DP.dp)
            .padding(top = DotoriTokens.NOTICE_TOP_GAP_DP.dp)
            .fillMaxWidth()
            .border(DotoriTokens.READ_BOX_EDGE_DP.dp, colors.edge, RoundedCornerShape(DotoriTokens.READ_BOX_CORNER_DP.dp))
            .padding(horizontal = DotoriTokens.NOTICE_PADDING_DP.dp)
            .padding(top = DotoriTokens.NOTICE_PADDING_TOP_DP.dp, bottom = DotoriTokens.NOTICE_PADDING_DP.dp),
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.NOTICE_GAP_DP.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(DotoriTokens.NOTICE_GAP_DP.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Image(icon, contentDescription = null, Modifier.size(DotoriTokens.ROW_APP_ICON_DP.dp))
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(DotoriTokens.NOTICE_LINE_GAP_DP.dp)) {
                Text(title.keepTogether(), Modifier.fillMaxWidth(), colors.ink, textAlign = align, style = NoticeTitle)
                Text(body.keepTogether(), Modifier.fillMaxWidth(), colors.sub, textAlign = align, style = DotoriType.small)
            }
        }
        if (notice.blocks) DotoriPrimaryButton(button, onClick, Modifier.fillMaxWidth()) else DotoriSecondaryButton(button, onClick, Modifier.fillMaxWidth())
    }
}

private val NoticeTitle = DotoriType.row.copy(fontWeight = FontWeight.Bold)

// TalkBack이 읽는 차례. 정하지 않은 것은 0이고, 같으면 놓인 순서대로 읽는다.
private const val READ_FIRST = -1f
private const val READ_LATER = 1f
private const val READ_LAST = 2f

/**
 * 바탕의 참나무 잎. 오른쪽 위에서 내려와 글([wordsTop], 화면 맨 위에서 잰 px) 위에서 끝나고, 좁으면 작아지다가 없어진다.
 * 로고를 지나지 않게 오른쪽으로 옮겨 두어 화면 밖으로 나간 부분은 잘린다. 상태 표시줄이 높은 폰에서는 로고가 내려온 만큼 잎도 내린다.
 */
@Composable
private fun Leaf(statusBar: Int, wordsTop: () -> Int) {
    val leaf = painterResource(R.drawable.leaf)
    val tint = ColorFilter.tint(LocalDotoriColors.current.leaf)
    Canvas(Modifier.fillMaxSize()) {
        val down = statusBar - DotoriTokens.LEAF_STATUS_BAR_DP.dp.roundToPx()
        val scale = TalkLayout.leaf(
            wordsTop() - down, gap = DotoriTokens.LEAF_WORDS_GAP_DP.dp.roundToPx(),
            reach = (size.width * DotoriTokens.LEAF_REACH_RATIO).roundToInt(), least = DotoriTokens.LEAF_LEAST, most = DotoriTokens.LEAF_MOST,
        )
        if (scale == 0f) return@Canvas
        val width = size.width * DotoriTokens.LEAF_WIDTH_RATIO * scale
        translate(
            left = size.width * (1 + DotoriTokens.LEAF_SHIFT_RATIO) - width,
            top = down - size.width * DotoriTokens.LEAF_UP_RATIO * scale,
        ) { with(leaf) { draw(Size(width, width * intrinsicSize.height / intrinsicSize.width), colorFilter = tint) } }
    }
}

/** 홈에 들어왔을 때 사용자를 보고 한 번 웃은 뒤 멈춘다. 그 뒤로는 만지거나 상태가 바뀔 때만 움직인다. */
@Composable
private fun welcomePose(): ToriPose {
    val moving = motionAllowed()
    var smiling by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!moving) return@LaunchedEffect
        delay(DotoriTokens.HOME_SMILE_AFTER_MS)
        smiling = true
        delay(DotoriTokens.HOME_SMILE_MS)
        smiling = false
    }
    return if (smiling) ToriPose.Joy else ToriPose.Calm
}

private val previewState = HomeUiState(activeGuideText = null, debugVersion = null, name = "영희")

@Preview(name = "109 기본", widthDp = 360, heightDp = 780)
@Preview(name = "109 기본 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Preview(name = "109 기본, 어두운 화면", widthDp = 360, heightDp = 780, uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun HomePreview() {
    DotoriTheme { HomeScreen(previewState, onSettings = {}) }
}

@Preview(name = "109 듣는 중", widthDp = 360, heightDp = 780)
@Composable
private fun ListeningPreview() {
    DotoriTheme { HomeScreen(previewState.copy(voice = VoiceState.READY)) }
}

@Preview(name = "109 접근성이 꺼짐", widthDp = 360, heightDp = 780)
@Preview(name = "109 접근성이 꺼짐 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun ServiceOffPreview() {
    DotoriTheme { HomeScreen(previewState.copy(notice = HomeNotice.ServiceOff), onSettings = {}) }
}

@Preview(name = "109 못 끝낸 일", widthDp = 360, heightDp = 780)
@Composable
private fun UnfinishedPreview() {
    DotoriTheme { HomeScreen(previewState.copy(notice = HomeNotice.Unfinished("대전 가는 기차표 예매", "열차 고르기부터")), onSettings = {}) }
}
