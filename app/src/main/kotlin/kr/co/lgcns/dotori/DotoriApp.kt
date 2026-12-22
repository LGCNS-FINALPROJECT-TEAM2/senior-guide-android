package kr.co.lgcns.dotori

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kr.co.lgcns.dotori.ui.home.HomeScreen
import kr.co.lgcns.dotori.ui.home.HomeUiState
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

@Composable
internal fun DotoriApp(app: DotoriApplication) {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val microphone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) app.startGuide(GuideSource.VOICE)
    }
    DotoriTheme {
        if (app.activeSource != null) app.GuideControls()
        HomeScreen(
            state = HomeUiState.initial(
                isDebug = BuildConfig.DEBUG,
                versionName = BuildConfig.VERSION_NAME,
            ).copy(activeGuideText = when {
                !app.connected -> stringResource(R.string.guide_connect_hint)
                app.activeSource != null -> stringResource(R.string.guide_ready)
                denied -> stringResource(R.string.guide_mic_denied)
                else -> null
            }),
        ) {
            when {
                !app.connected -> Button(onClick = {
                    context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }) { Text(stringResource(R.string.guide_connect)) }
                app.activeSource != null -> Button(onClick = {
                    denied = false
                    app.closeGuide()
                }) { Text(stringResource(R.string.guide_close)) }
                else -> {
                    Button(onClick = { app.startGuide(GuideSource.HOME) }) {
                        Text(stringResource(R.string.guide_start))
                    }
                    TextButton(onClick = { microphone.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Text(stringResource(R.string.guide_mic))
                    }
                }
            }
        }
    }
}
