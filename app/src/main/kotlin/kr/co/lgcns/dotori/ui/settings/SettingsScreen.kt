package kr.co.lgcns.dotori.ui.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DotoriDialog
import kr.co.lgcns.dotori.ui.component.DotoriListScreen
import kr.co.lgcns.dotori.ui.component.GroupLine
import kr.co.lgcns.dotori.ui.component.RowIcon
import kr.co.lgcns.dotori.ui.component.SettingRow
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 설정 목록의 줄마다 오른쪽에 보일 지금 값(110.1). */
@Immutable
internal data class SettingsSummary(
    /** 부르는 이름. 없으면 첫 줄의 이름이 「계정」이 된다. */
    val name: String?,
    /** 「카카오로 로그인」. 로그인 방법을 아는 쪽이 준다. */
    val login: String,
    /** 소리로 안내하기를 껐으면 null. */
    val speed: SpeechSpeed?,
    val textSize: TextSize,
    val toriButton: Boolean,
    /** 말이 끝난 뒤 기다리는 시간(초). */
    val waitSeconds: Int,
    val appsOff: Int,
    val permissionsOn: Boolean,
)

/** 설정 목록에서 여는 화면. 순서는 화면의 순서다. */
internal enum class SettingsPage(@param:StringRes val label: Int, @param:DrawableRes val icon: Int?) {
    ACCOUNT(R.string.design_account, null),
    SOUND(R.string.design_sound, R.drawable.ic_sound),
    TEXT_SIZE(R.string.design_text_size, R.drawable.ic_setting_text_size),
    TORI_BUTTON(R.string.design_tori_button, R.drawable.ic_setting_tori),
    VOICE(R.string.design_voice, R.drawable.ic_setting_voice),
    APPS(R.string.design_apps, R.drawable.ic_setting_apps),
    PERMISSION(R.string.design_permission, R.drawable.ic_setting_permission),
    PRIVACY(R.string.design_privacy, R.drawable.ic_setting_privacy),
    HELP(R.string.design_help, R.drawable.ic_help),
}

/** 110.1 설정. 들어가 보지 않아도 지금 값이 보인다. 누른 줄을 [onOpen]으로 알린다. */
@Composable
internal fun SettingsScreen(summary: SettingsSummary, onOpen: (SettingsPage) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    DotoriListScreen(stringResource(R.string.design_settings), onBack, modifier) {
        item {
            SettingRow(
                name = summary.name?.let { stringResource(R.string.design_person, it) } ?: stringResource(R.string.design_account),
                value = summary.login,
                strong = true,
                leading = { Box(Modifier.size(DotoriTokens.ACCOUNT_TORI_WIDTH_DP.dp, DotoriTokens.ACCOUNT_TORI_DP.dp)) { Tori(ToriPose.Calm, DotoriTokens.ACCOUNT_TORI_DP.dp) } },
                onClick = { onOpen(SettingsPage.ACCOUNT) },
            )
        }
        SettingsPage.entries.drop(1).chunked(GROUP).forEach { group ->
            item { GroupLine() }
            items(group.size) { i ->
                val page = group[i]
                SettingRow(stringResource(page.label), value = summary.value(page), leading = { page.icon?.let { RowIcon(painterResource(it)) } }) { onOpen(page) }
            }
        }
    }
}

private const val GROUP = 4

@Composable
private fun SettingsSummary.value(page: SettingsPage): String? = when (page) {
    SettingsPage.SOUND -> stringResource(speed?.label ?: R.string.design_off)
    SettingsPage.TEXT_SIZE -> stringResource(textSize.label)
    SettingsPage.TORI_BUTTON -> stringResource(if (toriButton) R.string.design_on else R.string.design_off)
    SettingsPage.VOICE -> stringResource(R.string.design_wait_seconds, waitSeconds)
    SettingsPage.APPS -> if (appsOff == 0) stringResource(R.string.design_apps_all_on) else stringResource(R.string.design_apps_off, appsOff)
    SettingsPage.PERMISSION -> stringResource(if (permissionsOn) R.string.design_permission_all_on else R.string.design_permission_some_off)
    SettingsPage.ACCOUNT, SettingsPage.PRIVACY, SettingsPage.HELP -> null
}

/** 110.13 계정. 로그아웃과 탈퇴는 누르면 먼저 [LogoutDialog] · [LeaveDialog]로 묻는다. */
@Composable
internal fun AccountScreen(
    name: String,
    login: String,
    onName: () -> Unit,
    onLogout: () -> Unit,
    onLeave: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DotoriListScreen(stringResource(R.string.design_account), onBack, modifier) {
        item {
            SettingRow(stringResource(R.string.design_account_name), value = name, leading = { RowIcon(painterResource(R.drawable.ic_value_recipient)) }, onClick = onName)
            SettingRow(stringResource(R.string.design_account_login), value = login, leading = { RowIcon(painterResource(R.drawable.ic_setting_login)) })
            GroupLine()
            SettingRow(stringResource(R.string.design_logout), leading = { RowIcon(painterResource(R.drawable.ic_setting_logout)) }, onClick = onLogout)
            SettingRow(stringResource(R.string.design_leave), leading = { RowIcon(painterResource(R.drawable.ic_setting_leave)) }, onClick = onLeave)
        }
    }
}

/** 114.1 로그아웃 확인. 다시 로그인하면 되므로 빨간 글을 쓰지 않는다. [waiting]과 [failed]는 [LeaveDialog]와 같다. */
@Composable
internal fun LogoutDialog(onKeep: () -> Unit, onLogout: () -> Unit, waiting: Boolean = false, failed: Boolean = false) = DotoriDialog(
    title = stringResource(R.string.design_logout_title),
    body = stringResource(R.string.design_logout_body),
    keepLabel = stringResource(R.string.design_keep_using),
    actLabel = stringResource(R.string.design_logout_do),
    onKeep = onKeep,
    onAct = onLogout,
    waitingLabel = if (waiting) stringResource(R.string.design_wait_please) else null,
    error = if (failed) stringResource(R.string.design_act_failed) else null,
)

/** 114.2 탈퇴 확인. 지우는 동안([waiting])에는 닫히지 않고, 안 됐으면([failed]) 버튼 위에 까닭이 보인다. */
@Composable
internal fun LeaveDialog(onKeep: () -> Unit, onLeave: () -> Unit, waiting: Boolean = false, failed: Boolean = false) = DotoriDialog(
    title = stringResource(R.string.design_leave_title),
    body = stringResource(R.string.design_leave_body),
    keepLabel = stringResource(R.string.design_keep_using),
    actLabel = stringResource(R.string.design_leave_do),
    onKeep = onKeep,
    onAct = onLeave,
    danger = true,
    waitingLabel = if (waiting) stringResource(R.string.design_leave_doing) else null,
    error = if (failed) stringResource(R.string.design_act_failed) else null,
)

@Preview(name = "110.1 설정", widthDp = 360, heightDp = 780)
@Preview(name = "110.1 설정 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun SettingsPreview() {
    DotoriTheme {
        SettingsScreen(SettingsSummary("영희", "카카오로 로그인", SpeechSpeed.NORMAL, TextSize.NORMAL, true, 3, 3, true), onOpen = {}, onBack = {})
    }
}

@Preview(name = "110.13 계정", widthDp = 360, heightDp = 780)
@Composable
private fun AccountPreview() {
    DotoriTheme { AccountScreen("영희", "카카오", onName = {}, onLogout = {}, onLeave = {}, onBack = {}) }
}
