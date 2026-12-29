package kr.co.lgcns.dotori.gallery

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.ui.settings.AccountScreen
import kr.co.lgcns.dotori.ui.settings.AppGuideScreen
import kr.co.lgcns.dotori.ui.settings.AppList
import kr.co.lgcns.dotori.ui.settings.DeleteAllDialog
import kr.co.lgcns.dotori.ui.settings.DotoriTextSize
import kr.co.lgcns.dotori.ui.settings.GuideApp
import kr.co.lgcns.dotori.ui.settings.HistoryItem
import kr.co.lgcns.dotori.ui.settings.HistoryScreen
import kr.co.lgcns.dotori.ui.settings.LeaveDialog
import kr.co.lgcns.dotori.ui.settings.LogoutDialog
import kr.co.lgcns.dotori.ui.settings.PrivacyScreen
import kr.co.lgcns.dotori.ui.settings.PrivacySwitch
import kr.co.lgcns.dotori.ui.settings.SettingsScreen
import kr.co.lgcns.dotori.ui.settings.SettingsSummary
import kr.co.lgcns.dotori.ui.settings.SoundScreen
import kr.co.lgcns.dotori.ui.settings.SpeechSpeed
import kr.co.lgcns.dotori.ui.settings.TextSize
import kr.co.lgcns.dotori.ui.settings.TextSizeScreen

internal val settingPages = SampleGroup("설정 목록") {
    screen("설정")
    state("110.1", "목록") { SettingsScreen(summary, onOpen = {}, onBack = {}) }
    state("110.23", "꺼진 것이 있을 때") { SettingsScreen(summary.copy(name = null, speed = null, appsOff = 0, permissionsOn = false), onOpen = {}, onBack = {}) }
    state("110.2", "소리") { Sound() }
    state("110.3", "글자 크기 · 보통") { Size(TextSize.NORMAL) }
    state("110.4", "글자 크기 · 아주 크게") { Size(TextSize.LARGEST) }
    state("110.9", "개인정보") { Privacy() }
    state("110.11", "개인정보 · 기록") { History(remembered) }
    state("110.19", "기록 한 줄을 지운 뒤") { History(remembered.take(1), justDeleted = true) }
    state("110.20", "기록을 모두 지울 때") { History(remembered); DeleteAllDialog({}, {}) }
    state("110.21", "기록이 없음") { History(emptyList(), unfinished = emptyList()) }
    state("110.13", "계정") { Account() }
    screen("앱별 안내 끄기")
    state("111.1", "기본") { Apps() }
    state("111.2", "불러오는 중") { AppGuideScreen(AppList.Loading, { _, _ -> }, {}, {}) }
    state("111.3", "불러오지 못함") { AppGuideScreen(AppList.Failed, { _, _ -> }, {}, {}) }
    state("111.4", "바꾸지 못함") { Apps(changeFailed = true) }
    screen("로그아웃 · 탈퇴 확인")
    state("114.1", "로그아웃") { Account(); LogoutDialog({}, {}) }
    state("114.2", "탈퇴") { Account(); Leave() }
    state("114.3", "처리 중") { Account(); LeaveDialog({}, {}, waiting = true) }
    state("114.4", "실패") { Account(); LeaveDialog({}, {}, failed = true) }
}

private val summary = SettingsSummary("영희", "카카오로 로그인", SpeechSpeed.NORMAL, TextSize.NORMAL, toriButton = true, waitSeconds = 3, appsOff = 3, permissionsOn = true)
private val unfinishedSample = listOf(HistoryItem("1", "대전 가는 기차표 예매", KORAIL))
private val remembered = listOf(HistoryItem("2", "내일 대전 가는 기차표 예매해 줘", KORAIL), HistoryItem("3", "짜장면 두 그릇 시켜 줘", BAEMIN))

/** 견본의 차례(가나다순) 그대로. 은행 · 증권 · 결제 앱은 처음에 꺼져 있다. 폰에 없는 앱은 아이콘 자리가 옅게 채워진다. */
private val apps = listOf(
    "네이버지도" to "com.nhn.android.nmap", "당근" to "com.towneers.www", "메시지" to "com.google.android.apps.messaging", "밴드" to "com.nhn.android.band",
    "배달의민족" to BAEMIN, "카카오 T" to "com.kakao.taxi", "카카오톡" to "com.kakao.talk", "코레일+" to KORAIL, "쿠팡" to COUPANG,
    "토스" to "viva.republica.toss", "Chrome" to "com.android.chrome", "KB스타뱅킹" to "com.kbstar.kbbank", "NH스마트뱅킹" to "nh.smart.banking", "YouTube" to "com.google.android.youtube",
).map { (name, id) -> GuideApp(id, name, guided = name !in listOf("토스", "KB스타뱅킹", "NH스마트뱅킹")) }

@Composable
private fun Sound() {
    var speaking by remember { mutableStateOf(true) }
    var speed by remember { mutableStateOf(SpeechSpeed.NORMAL) }
    SoundScreen(speaking, speed, { speaking = it }, { speed = it }, onBack = {})
}

@Composable
private fun Size(first: TextSize) {
    var size by remember { mutableStateOf(first) }
    DotoriTextSize(size) { TextSizeScreen(size, { size = it }, onBack = {}) }
}

@Composable
private fun Privacy() {
    var on by remember { mutableStateOf(setOf(PrivacySwitch.EXTERNAL_AI, PrivacySwitch.SHARED_ROUTE)) }
    PrivacyScreen(on, { item, checked -> on = if (checked) on + item else on - item }, onHistory = {}, onPolicy = {}, onBack = {})
}

@Composable
private fun History(list: List<HistoryItem>, unfinished: List<HistoryItem> = unfinishedSample, justDeleted: Boolean = false) {
    var now by remember { mutableStateOf(unfinished to list) }
    var before by remember { mutableStateOf(if (justDeleted) unfinished to list else null) }
    var asking by remember { mutableStateOf(false) }
    HistoryScreen(
        now.first, now.second,
        onDelete = { item -> before = now; now = (now.first - item) to (now.second - item) },
        onDeleteAll = { asking = true },
        onBack = {},
        justDeleted = before != null,
        onUndo = { before?.let { now = it }; before = null },
        appIcon = { appIcon(it) },
    )
    if (asking) DeleteAllDialog(onKeep = { asking = false }, onDelete = { asking = false; now = emptyList<HistoryItem>() to emptyList() })
}

@Composable
private fun Account() = AccountScreen("영희", "카카오", onName = {}, onLogout = {}, onLeave = {}, onBack = {})

/** 「탈퇴하기」를 누르면 지우고 있어요 → 처리하지 못했어요로 바뀐다. 「계속 쓰기」 · 딤 · 뒤로 가기는 닫는다. */
@Composable
private fun Leave() {
    var open by remember { mutableStateOf(true) }
    var waiting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(waiting) {
        if (!waiting) return@LaunchedEffect
        delay(1500)
        waiting = false
        failed = true
    }
    if (open) LeaveDialog(onKeep = { open = false }, onLeave = { waiting = true; failed = false }, waiting, failed)
}

@Composable
private fun Apps(changeFailed: Boolean = false) {
    var list by remember { mutableStateOf(apps) }
    AppGuideScreen(
        AppList.Ready(list), { app, on -> list = list.map { if (it.id == app.id) it.copy(guided = on) else it } }, onReload = {}, onBack = {},
        changeFailed = changeFailed, appIcon = { appIcon(it) },
    )
}
