package kr.co.lgcns.dotori.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DeleteRow
import kr.co.lgcns.dotori.ui.component.DotoriDialog
import kr.co.lgcns.dotori.ui.component.DotoriListScreen
import kr.co.lgcns.dotori.ui.component.DotoriSecondaryButton
import kr.co.lgcns.dotori.ui.component.EmptyList
import kr.co.lgcns.dotori.ui.component.GroupLine
import kr.co.lgcns.dotori.ui.component.GroupTitle
import kr.co.lgcns.dotori.ui.component.PressGap
import kr.co.lgcns.dotori.ui.component.RowAppIcon
import kr.co.lgcns.dotori.ui.component.RowIcon
import kr.co.lgcns.dotori.ui.component.ScreenNote
import kr.co.lgcns.dotori.ui.component.SettingRow
import kr.co.lgcns.dotori.ui.component.Snack
import kr.co.lgcns.dotori.ui.component.SwitchRow
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 「개인정보」의 스위치. 이름은 켰을 때 하는 일이고, 설명은 끄면 어떻게 되는지나 무엇을 보내지 않는지다. */
internal enum class PrivacySwitch(@param:StringRes val label: Int, @param:StringRes val note: Int, @param:DrawableRes val icon: Int) {
    EXTERNAL_AI(R.string.design_privacy_ai, R.string.design_privacy_ai_note, R.drawable.ic_setting_ai),
    SCREEN_IMAGE(R.string.design_privacy_image, R.string.design_privacy_image_note, R.drawable.ic_value_photo),
    SHARED_ROUTE(R.string.design_privacy_route, R.string.design_privacy_route_note, R.drawable.ic_setting_route),
}

/** 110.9 개인정보. [on]은 켜진 스위치다. 끌 때 먼저 물을지, 켤 때 동의를 받을지는 부르는 쪽이 [onChange]에서 정한다. */
@Composable
internal fun PrivacyScreen(
    on: Set<PrivacySwitch>,
    onChange: (PrivacySwitch, Boolean) -> Unit,
    onHistory: () -> Unit,
    onPolicy: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DotoriListScreen(stringResource(R.string.design_privacy), onBack, modifier) {
        items(PrivacySwitch.entries) {
            SwitchRow(stringResource(it.label), it in on, { checked -> onChange(it, checked) }, description = stringResource(it.note), leading = { RowIcon(painterResource(it.icon)) })
        }
        item {
            GroupLine()
            SettingRow(stringResource(R.string.design_history), leading = { RowIcon(painterResource(R.drawable.ic_setting_history)) }, onClick = onHistory)
            SettingRow(stringResource(R.string.design_privacy_policy), leading = { RowIcon(painterResource(R.drawable.ic_setting_document)) }, onClick = onPolicy)
        }
    }
}

/** 「내 기록」의 한 줄. [app]은 앱의 이름이나 패키지 이름이고, 아이콘을 찾는 데만 쓴다. */
@Immutable
internal data class HistoryItem(val id: String, val text: String, val app: String)

/**
 * 110.11 내 기록. 한 줄은 묻지 않고 지우고 「되돌리기」를 보인다. 모두 지우기만 [DeleteAllDialog]로 먼저 묻는다.
 * 남은 것이 없으면 토리와 한 문장만 보인다(110.21).
 *
 * @param justDeleted 방금 한 줄을 지웠으면 true. 「지웠어요」 · 「되돌리기」가 뜨고, 그동안 「모두 지우기」는 숨는다.
 * @param appIcon 폰에 설치된 앱의 아이콘을 돌려준다. 모르면 null이다.
 */
@Composable
internal fun HistoryScreen(
    unfinished: List<HistoryItem>,
    remembered: List<HistoryItem>,
    onDelete: (HistoryItem) -> Unit,
    onDeleteAll: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    justDeleted: Boolean = false,
    onUndo: () -> Unit = {},
    appIcon: @Composable (String) -> Painter? = { null },
) {
    val empty = unfinished.isEmpty() && remembered.isEmpty()
    // 한 줄을 지우면 다음 줄이 손가락 밑으로 올라오고, 되돌리면 그 자리에 「모두 지우기」가 온다. 빠르게 두 번 누른 것이 그것까지 누르지 않게 한다.
    val gap = remember { PressGap() }
    val once = { act: () -> Unit -> if (gap.tryPass()) act() }
    DotoriListScreen(
        title = stringResource(R.string.design_history),
        onBack = onBack,
        modifier = modifier,
        bottom = if (empty) null else { { DotoriSecondaryButton(stringResource(R.string.design_delete_all), { once(onDeleteAll) }, Modifier.fillMaxWidth()) } },
        snack = if (justDeleted) Snack(stringResource(R.string.design_history_deleted), stringResource(R.string.design_undo)) { once(onUndo) } else null,
    ) {
        if (empty) {
            item { EmptyList(stringResource(R.string.design_history_empty), ToriPose.Calm) }
            return@DotoriListScreen
        }
        item { ScreenNote(stringResource(R.string.design_history_note)) }
        history(R.string.design_history_unfinished, unfinished, { once { onDelete(it) } }, appIcon)
        if (unfinished.isNotEmpty() && remembered.isNotEmpty()) item { GroupLine() }
        history(R.string.design_history_remembered, remembered, { once { onDelete(it) } }, appIcon)
    }
}

private fun LazyListScope.history(@StringRes title: Int, list: List<HistoryItem>, onDelete: (HistoryItem) -> Unit, appIcon: @Composable (String) -> Painter?) {
    if (list.isEmpty()) return
    item { GroupTitle(stringResource(title)) }
    // 두 묶음이 번호를 따로 매길 수 있어 묶음까지 붙인다. 같은 key가 둘이면 앱이 멈춘다.
    items(list, key = { "$title-${it.id}" }) { DeleteRow(it.text, { onDelete(it) }, leading = { RowAppIcon(appIcon(it.app)) }) }
}

/** 110.20 모두 지우기 확인. 지우지 못했으면([failed]) 버튼 위에 까닭이 보이고 다시 누를 수 있다. */
@Composable
internal fun DeleteAllDialog(onKeep: () -> Unit, onDelete: () -> Unit, failed: Boolean = false) = DotoriDialog(
    title = stringResource(R.string.design_delete_all_title),
    body = stringResource(R.string.design_delete_all_body),
    keepLabel = stringResource(R.string.start_close),
    actLabel = stringResource(R.string.design_delete_all),
    onKeep = onKeep,
    onAct = onDelete,
    danger = true,
    error = if (failed) stringResource(R.string.design_act_failed) else null,
)

@Preview(name = "110.9 개인정보", widthDp = 360, heightDp = 780)
@Preview(name = "110.9 개인정보 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun PrivacyPreview() {
    DotoriTheme { PrivacyScreen(setOf(PrivacySwitch.EXTERNAL_AI, PrivacySwitch.SHARED_ROUTE), onChange = { _, _ -> }, onHistory = {}, onPolicy = {}, onBack = {}) }
}

@Preview(name = "110.19 내 기록, 지운 뒤", widthDp = 360, heightDp = 780)
@Preview(name = "110.19 내 기록, 지운 뒤 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun HistoryPreview() {
    DotoriTheme {
        HistoryScreen(
            unfinished = listOf(HistoryItem("1", "대전 가는 기차표 예매", "코레일+")),
            remembered = listOf(HistoryItem("2", "내일 대전 가는 기차표 예매해 줘", "코레일+")),
            onDelete = {}, onDeleteAll = {}, onBack = {}, justDeleted = true,
        )
    }
}
