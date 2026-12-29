package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 스낵바에 담을 말. [action]은 그 자리에서 할 수 있는 일 하나(「되돌리기」)다. */
@Immutable
data class Snack(val text: String, val action: String? = null, val onAction: () -> Unit = {})

/**
 * 스낵바. 방금 한 일을 화면 아래에 알린다(110.19 「지웠어요」 · 「되돌리기」). 토리의 말과 같은 짙은 면이라 버튼과 헷갈리지 않는다.
 * 저절로 사라지지 않는다. 버튼이 있거나 안 된 것을 알릴 때는 다음에 누를 때까지 남겨 둔다. 닫는 일은 부르는 쪽이 한다.
 */
@Composable
fun DotoriSnackbar(snack: Snack, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.say, SayShape)
            .heightIn(min = DotoriTokens.SNACKBAR_HEIGHT_DP.dp)
            .padding(start = DotoriTokens.SNACKBAR_PADDING_START_DP.dp, end = DotoriTokens.SNACKBAR_PADDING_END_DP.dp)
            .padding(vertical = DotoriTokens.SNACKBAR_PADDING_Y_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(DotoriTokens.SNACKBAR_GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = snack.text.keepTogether(),
            modifier = Modifier.weight(1f).padding(vertical = DotoriTokens.SNACKBAR_PADDING_Y_DP.dp).semantics { liveRegion = LiveRegionMode.Polite },
            color = colors.onSay,
            style = DotoriType.note,
        )
        if (snack.action != null) {
            val face = Color(DotoriTokens.SNACKBAR_BUTTON_ARGB)
            PressSurface(
                onClick = snack.onAction, color = face, pressedColor = face, contentColor = colors.onSay,
                modifier = Modifier.heightIn(min = DotoriTokens.SNACKBAR_BUTTON_HEIGHT_DP.dp),
                shape = RoundedCornerShape(DotoriTokens.SNACKBAR_BUTTON_CORNER_DP.dp),
            ) {
                Row(Modifier.padding(horizontal = DotoriTokens.SNACKBAR_BUTTON_PADDING_DP.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(snack.action, style = DotoriType.label)
                }
            }
        }
    }
}

private val SayShape = RoundedCornerShape(DotoriTokens.BUBBLE_CORNER_DP.dp)

@Preview(name = "스낵바와 배너", widthDp = 360)
@Preview(name = "스낵바와 배너 200%", widthDp = 360, fontScale = 2f)
@Composable
private fun SnackbarPreview() {
    DotoriTheme {
        Column(Modifier.padding(DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp), Arrangement.spacedBy(DotoriTokens.CARD_ITEM_GAP_DP.dp)) {
            DotoriSnackbar(Snack("지웠어요", "되돌리기"))
            DotoriSnackbar(Snack("바꾸지 못했어요. 다시 눌러 주세요"))
            OfflineBanner()
        }
    }
}
