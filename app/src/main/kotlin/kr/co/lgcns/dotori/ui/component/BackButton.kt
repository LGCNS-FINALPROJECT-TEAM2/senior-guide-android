package kr.co.lgcns.dotori.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 도토리 앱 화면 왼쪽 위의 뒤로. 눈에는 맨 위지만 TalkBack은 화면의 맨 끝에 읽는다. */
@Composable
internal fun BackButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.design_back)
    PressSurface(
        onClick = onClick,
        color = Color.Transparent,
        pressedColor = Color.Transparent,
        contentColor = LocalDotoriColors.current.ink,
        modifier = modifier
            .padding(start = DotoriTokens.BACK_INSET_DP.dp)
            .size(DotoriTokens.MIN_TOUCH_TARGET_DP.dp)
            .semantics { contentDescription = name; traversalIndex = 1f },
        shape = CircleShape,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null, Modifier.size(DotoriTokens.BACK_ICON_DP.dp))
        }
    }
}
