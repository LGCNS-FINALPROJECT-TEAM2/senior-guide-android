package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPose

/**
 * 도토리 앱의 목록 화면(설정 110 · 111, 약관 전문). 위의 뒤로는 그대로 있고, 화면 이름(28)부터 내용이 함께 밀리며 아래 끝에서 옅어진다.
 * TalkBack은 화면 이름 → 내용 → 아래 버튼 → 뒤로 순서로 읽는다.
 *
 * @param fade 글이 옅어지는 높이.
 * @param bottom 맨 아래에 고정할 버튼 하나(「모두 지우기」).
 * @param snack 아래에 뜨는 말. 그 안에 버튼(「되돌리기」)이 있으면 [bottom]을 숨겨 잘못 누르지 않게 한다. 언제 닫을지는 부르는 쪽이 정한다.
 */
@Composable
fun DotoriListScreen(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    fade: Float = DotoriTokens.SCREEN_FADE_DP,
    bottom: (@Composable () -> Unit)? = null,
    snack: Snack? = null,
    content: LazyListScope.() -> Unit,
) {
    val colors = LocalDotoriColors.current
    val pinned = bottom.takeIf { snack?.action == null }
    // 고정한 버튼이 없으면 목록이 내비게이션 바 뒤까지 이어진다.
    val under = if (pinned == null) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
    Column(
        modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .ignoreEarlyPress()
            .semantics { isTraversalGroup = true; paneTitle = title },
    ) {
        BackButton(onBack)
        Box(Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().fadeEnd(colors.background, fade.dp, solid = under),
                contentPadding = PaddingValues(bottom = under + DotoriTokens.SCREEN_END_DP.dp),
            ) {
                item { ScreenTitle(title, Modifier.padding(bottom = DotoriTokens.SCREEN_TITLE_BOTTOM_DP.dp)) }
                content()
            }
            if (snack != null) {
                DotoriSnackbar(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = under).padding(DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp))
            }
        }
        if (pinned != null) Box(Modifier.navigationBarsPadding().dockPadding()) { pinned() }
    }
}

/** 화면 아래에 고정한 버튼의 자리. 좌우와 아래를 비운다. */
internal fun Modifier.dockPadding(bottom: Float = DotoriTokens.DOCK_BOTTOM_DP): Modifier =
    fillMaxWidth().padding(start = DotoriTokens.SCREEN_SIDE_DP.dp, end = DotoriTokens.SCREEN_SIDE_DP.dp, bottom = bottom.dp)

/** 화면 이름. TalkBack이 제목으로 읽고, 화면이 바뀌면 여기부터 시작한다. */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) = Text(
    text = text.keepTogether(),
    modifier = Modifier
        .fillMaxWidth()
        .padding(start = DotoriTokens.SCREEN_SIDE_DP.dp, end = DotoriTokens.SCREEN_SIDE_DP.dp, top = DotoriTokens.SCREEN_TITLE_TOP_DP.dp)
        .then(modifier)
        .semantics { heading() },
    color = LocalDotoriColors.current.ink,
    style = DotoriType.titleLarge,
)

/** 화면 이름 아래의 한두 줄 설명. */
@Composable
internal fun ScreenNote(text: String) = Text(
    text = text.keepTogether(),
    modifier = Modifier.padding(start = DotoriTokens.SCREEN_SIDE_DP.dp, end = DotoriTokens.SCREEN_SIDE_DP.dp, bottom = DotoriTokens.SCREEN_TITLE_BOTTOM_DP.dp),
    color = LocalDotoriColors.current.sub,
    style = DotoriType.small,
)

/** 보일 것이 없는 목록(110.21 · 111.3). 토리와 한 문장만 둔다. */
@Composable
internal fun EmptyList(text: String, pose: ToriPose) = Column(
    modifier = Modifier.fillMaxWidth().padding(start = DotoriTokens.SCREEN_SIDE_DP.dp, end = DotoriTokens.SCREEN_SIDE_DP.dp, top = DotoriTokens.EMPTY_TOP_DP.dp),
    verticalArrangement = Arrangement.spacedBy(DotoriTokens.EMPTY_GAP_DP.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Tori(pose, DotoriTokens.EMPTY_TORI_DP.dp)
    Text(text.keepTogether(), color = LocalDotoriColors.current.ink, style = DotoriType.title, textAlign = TextAlign.Center)
}

/**
 * 밀리는 내용의 아래 끝이 [color]로 옅어진다. 더 밀어 볼 것이 있음을 알리고, 글이 가운데에서 잘려 보이지 않게 한다.
 * 맨 아래 [solid]만큼(내비게이션 바)은 다 가린다.
 */
internal fun Modifier.fadeEnd(color: Color, fade: Dp, solid: Dp = 0.dp): Modifier = drawWithContent {
    drawContent()
    val end = size.height - solid.toPx()
    val start = end - fade.toPx()
    drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0f), color), start, end), Offset(0f, start), Size(size.width, size.height - start))
}
