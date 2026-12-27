package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 카드 없이 보이는 토리의 말 한 줄(310 처음, 보호 화면에서 직접 하라는 안내, 앱을 여는 중).
 * 다른 앱 화면 위에 뜨므로 말풍선과 같은 짙은 면을 깐다(면 없이 글자만 두면 앱 화면 색에 따라 안 보인다). TalkBack도 읽는다.
 */
@Composable
fun DotoriNotice(text: String, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    Text(
        text = text.keepTogether(),
        modifier = modifier
            .fillMaxWidth()
            .background(colors.say, RoundedCornerShape(DotoriTokens.BUBBLE_CORNER_DP.dp))
            .padding(horizontal = DotoriTokens.BUBBLE_PADDING_X_DP.dp, vertical = DotoriTokens.BUBBLE_PADDING_Y_DP.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = colors.onSay,
        style = DotoriType.say,
    )
}
