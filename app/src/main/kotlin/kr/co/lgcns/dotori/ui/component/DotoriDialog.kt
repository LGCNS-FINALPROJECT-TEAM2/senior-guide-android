package kr.co.lgcns.dotori.ui.component

import android.view.WindowInsetsController
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 되돌리기 어려운 일을 하기 직전에 묻는 다이얼로그(110.20 · 114). 알리기만 할 때는 쓰지 않는다.
 * 어느 쪽도 권하지 않아 두 버튼의 무게가 같다. 왼쪽이 그대로 두기, 오른쪽이 묻는 일이고, TalkBack도 그대로 두기를 먼저 읽는다.
 * 딤을 누르거나 폰의 뒤로 가기를 누르면 그대로 두기([onKeep])와 같다.
 *
 * @param danger 되돌릴 수 없는 일(탈퇴하기 · 모두 지우기)이면 true. 오른쪽 글이 빨간색이 된다. 로그아웃처럼 다시 할 수 있는 일에는 쓰지 않는다.
 * @param waitingLabel 누른 일을 하는 동안 보일 이름(「지우고 있어요」). 두 버튼 자리에 이것 하나만 남고, 딤이나 뒤로 가기로 닫히지 않는다.
 * @param error 안 됐을 때의 까닭 한 줄. 버튼 바로 위에 보이고, 두 버튼은 다시 눌린다.
 */
@Composable
fun DotoriDialog(
    title: String,
    body: String,
    keepLabel: String,
    actLabel: String,
    onKeep: () -> Unit,
    onAct: () -> Unit,
    danger: Boolean = false,
    waitingLabel: String? = null,
    error: String? = null,
) = DotoriModal(onDismiss = onKeep.takeIf { waitingLabel == null }) {
    DotoriCard(
        title = title,
        body = body,
        kind = CardKind.Dialog,
        tori = null,
        rows = error?.let { { ErrorLine(it, Modifier.fillMaxWidth(), Arrangement.Center) } },
    ) {
        // 안 되면 같은 버튼을 다시 눌러야 하므로 한 번 누르면 잠기는 ChoiceButtons를 쓰지 않고, 빠르게 두 번 누른 것만 거른다.
        val gap = remember { PressGap() }
        if (waitingLabel != null) {
            DotoriPrimaryButton(waitingLabel, onClick = {}, Modifier.fillMaxWidth(), state = ButtonState.Waiting)
        } else {
            DotoriButtonGroup(
                equalWidth = true,
                danger = danger,
                secondary = { DotoriSecondaryButton(keepLabel, { if (gap.tryPass()) onKeep() }) },
                primary = { DotoriSecondaryButton(actLabel, { if (gap.tryPass()) onAct() }, danger = danger) },
            )
        }
    }
}

/**
 * 도토리 앱의 화면을 덮고 카드 하나가 뜨는 자리. 다이얼로그와 약관 시트가 같이 쓴다. 카드는 좌우와 아래에서 8씩 떨어져 떠 있다.
 * 창을 따로 열어서 TalkBack이 뒤 화면을 읽지 않고, 폰의 뒤로 가기도 이 창이 먼저 받는다. 다른 앱 위에서는 쓰지 않는다.
 *
 * @param onDismiss 딤을 누르거나 폰의 뒤로 가기를 눌렀을 때. null이면 닫히지 않는다.
 */
@Composable
internal fun DotoriModal(onDismiss: (() -> Unit)?, content: @Composable () -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    // 창을 따로 열면 글자 크기가 폰의 것으로 돌아간다. 앱에서 고른 「글자 크기」를 이어 준다.
    val density = LocalDensity.current
    Dialog(
        onDismissRequest = { dismiss?.invoke() },
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        PlainWindow()
        CompositionLocalProvider(LocalDensity provides density) {
            val dim = rememberEnter(DotoriTokens.DIM_MS)
            Box(Modifier.fillMaxSize().ignoreEarlyPress()) {
                DotoriScrim(Modifier.graphicsLayer { alpha = dim() }.pointerInput(Unit) { detectTapGestures { dismiss?.invoke() } })
                Box(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp)) { content() }
            }
        }
    }
}

/** 폰이 다이얼로그 창에 붙이는 딤과 움직임을 끈다. 딤과 카드가 우리 것으로 나타난다. 시계와 배터리의 색은 뒤 화면과 같게 둔다. */
@Composable
private fun PlainWindow() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    val light = LocalDotoriColors.current.background.luminance() > .5f
    SideEffect {
        window.setDimAmount(0f)
        window.setWindowAnimations(android.R.style.Animation)
        val dark = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (light) dark else 0, dark)
    }
}

/** 안 된 까닭과 할 일을 알리는 한 줄. 색만으로 알리지 않게 주의 표시를 함께 둔다. 나타나면 TalkBack이 읽는다. */
@Composable
internal fun ErrorLine(text: String, modifier: Modifier = Modifier, arrangement: Arrangement.Horizontal = Arrangement.Start) {
    val colors = LocalDotoriColors.current
    val firstLine = with(LocalDensity.current) { DotoriTokens.SMALL_SP.sp.toDp() } * DotoriTokens.SMALL_LINE_EM
    Row(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }, arrangement) {
        Box(Modifier.padding(end = DotoriTokens.ERROR_GAP_DP.dp).height(firstLine), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_warn), contentDescription = null, Modifier.size(DotoriTokens.ERROR_ICON_DP.dp), colors.error)
        }
        Text(text.keepTogether(), Modifier.weight(1f, fill = false), colors.error, style = DotoriType.smallStrong)
    }
}

@Preview(name = "다이얼로그", widthDp = 360, heightDp = 780)
@Preview(name = "다이얼로그 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun DialogPreview() {
    DotoriTheme {
        DotoriDialog(
            title = "도토리를 그만 쓰시겠어요?", body = "계정과 기록이 지워지고 되돌릴 수 없어요", keepLabel = "계속 쓰기", actLabel = "탈퇴하기",
            onKeep = {}, onAct = {}, danger = true, error = "처리하지 못했어요. 다시 눌러 주세요",
        )
    }
}
