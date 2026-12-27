package kr.co.lgcns.dotori.ui.signup

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.BackButton
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.ErrorLine
import kr.co.lgcns.dotori.ui.component.dockPadding
import kr.co.lgcns.dotori.ui.component.fadeEnd
import kr.co.lgcns.dotori.ui.component.ignoreEarlyPress
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.motionAllowed

/**
 * 106 접근성 권한 안내. 폰의 설정에서 누를 곳을 [steps] 순서대로 그림으로 보여 준다. 4.5초마다 다음 장으로 넘어가고 끝나면 처음부터 되풀이한다.
 * 폰에서 애니메이션을 끄면 첫 장에 멈춘다. 그림 속의 버튼을 누르려는 사람이 있어서 그림을 눌러도 「설정 열기」와 같다.
 *
 * @param steps [SettingStep.Restricted](제한된 설정을 아직 허용하지 않음)나 [SettingStep.Accessibility].
 * @param stillOff 켜지 않고 돌아왔으면 true. 제목이 「아직 꺼져 있어요」로 바뀐다.
 * @param openFailed 설정을 열지 못했으면 true. 버튼 위에 직접 찾아 달라고 알린다.
 * @param onBack 홈이나 설정에서 왔을 때만 준다. 처음 가입하는 길에서는 뒤로 대신 「1 / 2」가 보인다.
 */
@Composable
internal fun PermissionScreen(
    steps: List<SettingStep>,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    stillOff: Boolean = false,
    openFailed: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    val colors = LocalDotoriColors.current
    val title = stringResource(if (stillOff) R.string.design_permission_off_title else R.string.design_permission_title)
    val open by rememberUpdatedState(onOpenSettings)
    val moving = motionAllowed()
    var now by remember(steps) { mutableIntStateOf(0) }
    LaunchedEffect(steps, moving) {
        while (moving) {
            delay(DotoriTokens.PICTURE_STEP_MS)
            now = (now + 1) % steps.size
        }
    }
    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .ignoreEarlyPress()
            .semantics { isTraversalGroup = true; paneTitle = title },
    ) {
        if (onBack != null) BackButton(onBack) else StepCount()
        BoxWithConstraints(Modifier.weight(1f).fadeEnd(colors.background, DotoriTokens.SCREEN_FADE_DP.dp)) {
            val width = min(DotoriTokens.PICTURE_WIDTH_DP.dp, maxWidth - DotoriTokens.PERMISSION_SIDE_DP.dp * 2)
            FitPicture(
                room = maxHeight,
                modifier = Modifier.verticalScroll(rememberScrollState()),
                head = { Head(title, if (stillOff) stringResource(R.string.design_permission_off_body) else null) },
                picture = { height -> SettingPicture(steps[now], width, height, Modifier.pointerInput(Unit) { detectTapGestures { open() } }) },
                caption = { Captions(steps, now) },
                calm = {
                    Text(
                        text = stringResource(R.string.design_permission_calm).keepTogether(),
                        modifier = Modifier.padding(top = DotoriTokens.PERMISSION_CALM_TOP_DP.dp, bottom = DotoriTokens.PERMISSION_CALM_BOTTOM_DP.dp),
                        color = colors.sub,
                        style = DotoriType.small,
                        textAlign = TextAlign.Center,
                    )
                },
            )
        }
        Column(Modifier.padding(top = DotoriTokens.DOCK_GAP_DP.dp).dockPadding()) {
            if (openFailed) ErrorLine(stringResource(R.string.design_permission_open_failed), Modifier.padding(bottom = DotoriTokens.CARD_ITEM_GAP_DP.dp))
            DotoriPrimaryButton(stringResource(R.string.design_permission_open), onOpenSettings, Modifier.fillMaxWidth())
        }
    }
}

/** 「1 / 2」. 가입하는 동안의 권한 두 가지 가운데 첫 번째다. */
@Composable
private fun StepCount() {
    val spoken = stringResource(R.string.design_permission_step_spoken)
    Box(Modifier.height(DotoriTokens.MIN_TOUCH_TARGET_DP.dp).padding(start = DotoriTokens.SCREEN_SIDE_DP.dp), contentAlignment = Alignment.CenterStart) {
        Text(stringResource(R.string.design_permission_step), Modifier.semantics { contentDescription = spoken }, LocalDotoriColors.current.sub, style = DotoriType.small)
    }
}

@Composable
private fun Head(title: String, body: String?) = Column(Modifier.padding(top = DotoriTokens.PERMISSION_TITLE_TOP_DP.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    val colors = LocalDotoriColors.current
    Text(title.keepTogether(), Modifier.semantics { heading() }, colors.ink, style = DotoriType.title, textAlign = TextAlign.Center)
    if (body != null) Text(body.keepTogether(), Modifier.padding(top = DotoriTokens.CARD_BODY_GAP_DP.dp), colors.sub, style = DotoriType.body, textAlign = TextAlign.Center)
}

/**
 * 순서 글. 장마다 줄 수가 달라도 그림과 아래 글이 움직이지 않게, 모든 장의 글을 겹쳐 두고 [now]만 보인다.
 * TalkBack은 넘어가는 때와 상관없이 순서를 처음부터 끝까지 한 번에 읽는다.
 */
@Composable
private fun Captions(steps: List<SettingStep>, now: Int) {
    val texts = steps.mapIndexed { i, step ->
        val caption = stringResource(step.caption)
        if (i == 0) stringResource(R.string.design_step_first, caption) else stringResource(R.string.design_step_next, i + 1, caption)
    }
    Box(
        Modifier.padding(top = DotoriTokens.PICTURE_CAPTION_TOP_DP.dp).clearAndSetSemantics { contentDescription = texts.joinToString(" ") },
        contentAlignment = Alignment.TopCenter,
    ) {
        texts.forEachIndexed { i, text ->
            Text(text.keepTogether(), Modifier.alpha(if (i == now) 1f else 0f), LocalDotoriColors.current.ink, style = DotoriType.say, textAlign = TextAlign.Center)
        }
    }
}

/** 위에서부터 제목, 그림, 순서 글이고 [calm]은 맨 아래 버튼 바로 위에 온다. 자리([room])가 모자라면 그림을 먼저 줄이고, 그래도 모자라면 밀어서 본다. */
@Composable
private fun FitPicture(
    room: Dp,
    modifier: Modifier,
    head: @Composable () -> Unit,
    picture: @Composable (Dp) -> Unit,
    caption: @Composable () -> Unit,
    calm: @Composable () -> Unit,
) = SubcomposeLayout(modifier) { constraints ->
    val side = DotoriTokens.PERMISSION_SIDE_DP.dp.roundToPx()
    val text = Constraints(maxWidth = constraints.maxWidth - side * 2)
    val a = subcompose("head", head).map { it.measure(text) }.single()
    val c = subcompose("caption", caption).map { it.measure(text) }.single()
    val d = subcompose("calm", calm).map { it.measure(text) }.single()
    val gap = DotoriTokens.PICTURE_TOP_DP.dp.roundToPx()
    val left = room.roundToPx() - a.height - gap - c.height - d.height
    val high = left.toDp().coerceIn(DotoriTokens.PICTURE_MIN_HEIGHT_DP.dp, DotoriTokens.PICTURE_HEIGHT_DP.dp)
    val b = subcompose("picture") { picture(high) }.map { it.measure(Constraints()) }.single()
    val height = maxOf(room.roundToPx(), a.height + gap + b.height + c.height + d.height)
    layout(constraints.maxWidth, height) {
        fun center(width: Int) = (constraints.maxWidth - width) / 2
        a.place(center(a.width), 0)
        b.place(center(b.width), a.height + gap)
        c.place(center(c.width), a.height + gap + b.height)
        d.place(center(d.width), height - d.height)
    }
}

@Preview(name = "106.1 접근성 안내", widthDp = 360, heightDp = 780)
@Preview(name = "106.1 접근성 안내 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun PermissionPreview() {
    DotoriTheme { PermissionScreen(SettingStep.Restricted, onOpenSettings = {}) }
}
