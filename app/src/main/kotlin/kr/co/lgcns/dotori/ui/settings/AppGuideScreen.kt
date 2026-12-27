package kr.co.lgcns.dotori.ui.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DotoriListScreen
import kr.co.lgcns.dotori.ui.component.DotoriPrimaryButton
import kr.co.lgcns.dotori.ui.component.EmptyList
import kr.co.lgcns.dotori.ui.component.LoadingAppRows
import kr.co.lgcns.dotori.ui.component.RowAppIcon
import kr.co.lgcns.dotori.ui.component.ScreenNote
import kr.co.lgcns.dotori.ui.component.Snack
import kr.co.lgcns.dotori.ui.component.SwitchRow
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 폰에 설치된 앱 하나. [guided]면 토리가 이 앱에서 안내한다. */
@Immutable
internal data class GuideApp(val id: String, val name: String, val guided: Boolean)

/** 앱 목록을 읽은 결과. */
internal sealed interface AppList {
    data object Loading : AppList

    data object Failed : AppList

    /** 이름순으로 준다. 켜고 끌 때 줄이 옮겨 다니지 않게 켠 앱을 따로 모으지 않는다. */
    @Immutable
    data class Ready(val apps: List<GuideApp>) : AppList
}

/**
 * 111 앱별 안내. 켜짐이 「토리가 이 앱에서 안내함」이다. 폰의 「앱 알림」 화면과 같은 모양이라 새로 배울 것이 없다.
 *
 * @param changeFailed 켜고 끄기를 저장하지 못했으면 true. 스위치는 부르는 쪽이 이전 값으로 되돌린다.
 * @param appIcon 폰에 설치된 앱의 아이콘을 돌려준다([GuideApp.id]로 찾는다). 모르면 null이다.
 */
@Composable
internal fun AppGuideScreen(
    list: AppList,
    onChange: (GuideApp, Boolean) -> Unit,
    onReload: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    changeFailed: Boolean = false,
    appIcon: @Composable (String) -> Painter? = { null },
) {
    // 시작 화면이 둘인 앱은 같은 패키지가 두 번 온다. 끄고 켜는 것은 앱마다 하나라 한 줄만 둔다.
    val apps = remember(list) { (list as? AppList.Ready)?.apps.orEmpty().distinctBy { it.id } }
    DotoriListScreen(
        title = stringResource(R.string.design_apps),
        onBack = onBack,
        modifier = modifier,
        bottom = if (list == AppList.Failed) { { DotoriPrimaryButton(stringResource(R.string.design_apps_reload), onReload, Modifier.fillMaxWidth()) } } else null,
        snack = if (changeFailed) Snack(stringResource(R.string.design_change_failed)) else null,
    ) {
        if (list != AppList.Failed) item { ScreenNote(stringResource(R.string.design_apps_note)) }
        when (list) {
            AppList.Loading -> item { LoadingAppRows(stringResource(R.string.design_apps_loading)) }
            AppList.Failed -> item { EmptyList(stringResource(R.string.design_apps_failed), ToriPose.Lost) }
            is AppList.Ready -> items(apps, key = { it.id }) { app ->
                SwitchRow(app.name, app.guided, { onChange(app, it) }, leading = { RowAppIcon(appIcon(app.id)) })
            }
        }
    }
}

private val previewApps = AppList.Ready(listOf(GuideApp("1", "네이버지도", true), GuideApp("2", "토스", false), GuideApp("3", "NH스마트뱅킹", false)))

@Preview(name = "111.1 앱별 안내", widthDp = 360, heightDp = 780)
@Preview(name = "111.1 앱별 안내 200%", widthDp = 320, heightDp = 640, fontScale = 2f)
@Composable
private fun AppsPreview() {
    DotoriTheme { AppGuideScreen(previewApps, onChange = { _, _ -> }, onReload = {}, onBack = {}) }
}

@Preview(name = "111.2 불러오는 중", widthDp = 360, heightDp = 780)
@Composable
private fun LoadingPreview() {
    DotoriTheme { AppGuideScreen(AppList.Loading, onChange = { _, _ -> }, onReload = {}, onBack = {}) }
}
