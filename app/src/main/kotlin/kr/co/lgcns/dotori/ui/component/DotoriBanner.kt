package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * 배너. 지금 계속되는 상태(인터넷 끊김)를 화면 위에 알리고, 상태가 풀리면 부르는 쪽이 지운다. 토리의 말이라 말풍선과 같은 색이다.
 * 자리를 차지하므로 아래의 내용이 그만큼 내려간다.
 */
@Composable
fun DotoriBanner(text: String, icon: Painter, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.say, RoundedCornerShape(DotoriTokens.BUBBLE_CORNER_DP.dp))
            .heightIn(min = DotoriTokens.BANNER_HEIGHT_DP.dp)
            .padding(horizontal = DotoriTokens.BANNER_PADDING_X_DP.dp, vertical = DotoriTokens.BANNER_PADDING_Y_DP.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(DotoriTokens.BANNER_ICON_GAP_DP.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(DotoriTokens.BANNER_ICON_DP.dp), colors.onSay)
        Text(text.keepTogether(), color = colors.onSay, style = DotoriType.note)
    }
}

/** 인터넷이 끊긴 동안의 배너(109.10). */
@Composable
fun OfflineBanner(modifier: Modifier = Modifier) = DotoriBanner(stringResource(R.string.design_offline), painterResource(R.drawable.ic_wifi_off), modifier)
