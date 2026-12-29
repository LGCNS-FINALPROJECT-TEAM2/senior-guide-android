package kr.co.lgcns.dotori

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.gallery.SampleGroup
import kr.co.lgcns.dotori.gallery.basicPages
import kr.co.lgcns.dotori.gallery.cardPages
import kr.co.lgcns.dotori.gallery.overlayPages
import kr.co.lgcns.dotori.gallery.settingPages
import kr.co.lgcns.dotori.gallery.signupPages
import kr.co.lgcns.dotori.gallery.talkPages
import kr.co.lgcns.dotori.gallery.toriPages
import kr.co.lgcns.dotori.ui.component.DotoriListScreen
import kr.co.lgcns.dotori.ui.component.GroupLine
import kr.co.lgcns.dotori.ui.component.GroupTitle
import kr.co.lgcns.dotori.ui.component.SettingRow
import kr.co.lgcns.dotori.ui.component.SwitchRow
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/**
 * debug 전용 「디자인 견본」. 앱 서랍에 따로 보인다. 첫 화면은 묶음마다 나눈 목록이고, 누르면 그 상태가 열린다. 뒤로 가면 목록이다.
 * 여기의 글과 값은 견본용이고, 실제 앱 · 서버와 연결하지 않는다.
 *
 * 번호로 바로 열기: `adb shell am start -n kr.co.lgcns.dotori.debug/kr.co.lgcns.dotori.DesignGalleryActivity --es page 204.1 --ez dark true --ef font 2.0`
 */
class DesignGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val first = intent.getStringExtra("page")
        setContent {
            val phone = LocalConfiguration.current
            var dark by rememberSaveable { mutableStateOf(intent.getBooleanExtra("dark", phone.isNight())) }
            var font by rememberSaveable { mutableFloatStateOf(intent.getFloatExtra("font", phone.fontScale)) }
            var number by rememberSaveable { mutableStateOf(first) }
            val list = rememberSaveableStateHolder()
            // MainActivity와 같게 시계와 배터리의 색을 도토리의 바탕에 맞춘다.
            DisposableEffect(dark) {
                val bar = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
                onDispose {}
            }
            Look(dark, font) {
                val page = groups.flatMap { it.pages }.find { it.number == number }
                if (page != null) {
                    BackHandler(enabled = first == null) { number = null }
                    key(page.number) { page.content() }
                } else {
                    list.SaveableStateProvider("list") {
                        PageList(dark, { dark = it }, font, { font = it }, onOpen = { number = it }, onBack = ::finish)
                    }
                }
            }
        }
    }
}

private val groups: List<SampleGroup> = listOf(basicPages, toriPages, cardPages, overlayPages, talkPages, settingPages, signupPages)
private const val LARGE = 2f

@Composable
private fun PageList(dark: Boolean, onDark: (Boolean) -> Unit, font: Float, onFont: (Float) -> Unit, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val normal = LocalContext.current.applicationContext.resources.configuration.fontScale
    DotoriListScreen("디자인 견본", onBack) {
        item { SwitchRow("어두운 화면", dark, onDark) }
        item { SwitchRow("글자 200%", font == LARGE, { onFont(if (it) LARGE else normal.coerceAtMost(1f)) }) }
        groups.forEach { group ->
            item { GroupLine() }
            item { GroupTitle(group.name) }
            group.pages.groupBy { it.screen }.forEach { (screen, states) ->
                if (screen.isNotEmpty()) item { ScreenName(screen) }
                items(states) { SettingRow("${it.number} ${it.state}".trim(), onClick = { onOpen(it.number) }) }
            }
        }
    }
}

@Composable
private fun ScreenName(name: String) = Text(
    name, Modifier.padding(start = DotoriTokens.SETTING_ROW_PADDING_DP.dp, top = DotoriTokens.CARD_ITEM_GAP_DP.dp),
    color = LocalDotoriColors.current.sub, style = DotoriType.small,
)

/** 어두운 화면과 글자 크기를 폰의 설정과 따로 바꿔 본다. 다른 앱 위의 창은 View라서 Context의 설정도 함께 바꾼다. */
@Composable
private fun Look(dark: Boolean, font: Float, content: @Composable () -> Unit) {
    val activity = LocalContext.current
    val phone = LocalConfiguration.current
    val config = remember(phone, dark, font) {
        Configuration(phone).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            fontScale = font
        }
    }
    val context = remember(activity, config) { ContextThemeWrapper(activity, activity.theme).apply { applyOverrideConfiguration(config) } }
    CompositionLocalProvider(
        LocalContext provides context,
        LocalConfiguration provides config,
        LocalDensity provides Density(LocalDensity.current.density, font),
    ) { DotoriTheme(dark, content) }
}

private fun Configuration.isNight() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
