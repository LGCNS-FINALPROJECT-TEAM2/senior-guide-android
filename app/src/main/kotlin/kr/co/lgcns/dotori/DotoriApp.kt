package kr.co.lgcns.dotori

import androidx.compose.runtime.Composable
import kr.co.lgcns.dotori.ui.home.HomeScreen
import kr.co.lgcns.dotori.ui.home.HomeUiState
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

@Composable
fun DotoriApp() {
    DotoriTheme {
        HomeScreen(
            state = HomeUiState.initial(
                isDebug = BuildConfig.DEBUG,
                versionName = BuildConfig.VERSION_NAME,
            ),
        )
    }
}
