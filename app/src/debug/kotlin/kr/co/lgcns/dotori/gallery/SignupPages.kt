package kr.co.lgcns.dotori.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay
import kr.co.lgcns.dotori.ui.signup.Agreement
import kr.co.lgcns.dotori.ui.signup.AgreementSheet
import kr.co.lgcns.dotori.ui.signup.CodeScreen
import kr.co.lgcns.dotori.ui.signup.CodeStep
import kr.co.lgcns.dotori.ui.signup.PermissionScreen
import kr.co.lgcns.dotori.ui.signup.PhoneScreen
import kr.co.lgcns.dotori.ui.signup.PhoneStep
import kr.co.lgcns.dotori.ui.signup.SettingStep
import kr.co.lgcns.dotori.ui.signup.TermsScreen
import kr.co.lgcns.dotori.ui.signup.changed
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors

/** 값은 화면 안에서만 바뀌고 문자 · 서버와 연결하지 않는다. */
internal val signupPages = SampleGroup("가입 입력과 약관") {
    screen("약관 동의")
    state("103.1", "기본") { Agree(emptySet()) }
    state("103.2", "모두 동의") { Agree(Agreement.entries.toSet()) }
    state("103.3", "필수를 빠뜨렸을 때") { Agree(setOf(Agreement.TERMS, Agreement.AGE), asked = true) }
    state("103.4", "내용 보기") { TermsScreen(externalAiTerms, onBack = {}, onAgree = {}) }
    state("103.6", "저장 중") { AgreementSheet(Agreement.entries.toSet(), { _, _ -> }, {}, {}, {}, {}, saving = true) }
    state("103.7", "저장 실패") { AgreementSheet(Agreement.entries.toSet(), { _, _ -> }, {}, {}, {}, {}, failed = true) }
    state("103.8", "이용약관 내용 보기") { TermsScreen(serviceTerms, onBack = {}, onAgree = {}) }
    state("110.17", "개인정보 처리방침") { TermsScreen(privacyPolicy, onBack = {}) }
    screen("휴대폰 번호 입력")
    state("104.1", "기본") { Phone("") }
    state("104.2", "쓰는 중") { Phone("01012345678") }
    state("104.3", "형식이 다를 때") { Phone("010123456", PhoneStep.INVALID) }
    state("104.4", "보내는 중") { Phone("01012345678", PhoneStep.SENDING) }
    state("104.5", "문자를 보내지 못함") { Phone("01012345678", PhoneStep.SEND_FAILED) }
    state("104.8", "하루 문자 다섯 통을 다 씀") { Phone("01012345678", PhoneStep.DAILY_LIMIT) }
    screen("인증번호 입력")
    state("105", "눌러 보기") { CodeFlow() }
    state("105.1", "기본") { Code("") }
    state("105.2", "쓰는 중") { Code("482") }
    state("105.3", "확인 중") { Code("482913", CodeStep.CHECKING) }
    state("105.4", "번호가 다를 때") { Code("", CodeStep.WRONG) }
    state("105.5", "시간이 지났을 때") { Code("", CodeStep.EXPIRED) }
    state("105.6", "5번 틀렸을 때") { Code("", CodeStep.LOCKED) }
    state("105.7", "확인하지 못함") { Code("482913", CodeStep.OFFLINE) }
    state("105.8", "보낸 지 1분이 안 됨") { Code("", left = 581, resendIn = 41) }
    screen("접근성 권한 안내")
    state("106.1", "기본") { PermissionScreen(SettingStep.Restricted, onOpenSettings = {}) }
    state("106.1a", "둘째 그림") { PermissionScreen(SettingStep.Restricted.takeLast(1), onOpenSettings = {}) }
    state("106.4", "안드로이드 11 · 12, 제한을 푼 뒤") { PermissionScreen(SettingStep.Accessibility, onOpenSettings = {}) }
    state("106.4a", "둘째 그림") { PermissionScreen(SettingStep.Accessibility.drop(1), onOpenSettings = {}) }
    state("106.4b", "셋째 그림") { PermissionScreen(SettingStep.Accessibility.drop(2), onOpenSettings = {}) }
    state("106.2", "켜지 않고 돌아왔을 때") { PermissionScreen(SettingStep.Accessibility, onOpenSettings = {}, stillOff = true) }
    state("106.5", "설정을 열지 못함") { PermissionScreen(SettingStep.Accessibility, onOpenSettings = {}, openFailed = true, onBack = {}) }
}

/** 필수를 모두 고르고 「동의하고 계속하기」를 누르면 저장하는 모습이 되고, 화살표를 누르면 전문이 열린다. 전문에서 동의하면 그 줄이 체크된다. */
@Composable
private fun Agree(first: Set<Agreement>, asked: Boolean = false) {
    var checked by remember { mutableStateOf(first) }
    var saving by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Agreement?>(null) }
    open?.let { item ->
        val terms = if (item == Agreement.TERMS) serviceTerms else externalAiTerms
        return TermsScreen(terms, onBack = { open = null }, onAgree = { checked = checked.changed(item, true); open = null })
    }
    Box(Modifier.fillMaxSize().background(LocalDotoriColors.current.background))
    AgreementSheet(
        checked = checked,
        onCheck = { item, on -> checked = checked.changed(item, on) },
        onCheckAll = { on -> checked = if (on) Agreement.entries.toSet() else emptySet() },
        onOpen = { open = it },
        onAgree = { saving = true },
        onClose = {},
        asked = asked,
        saving = saving,
    )
}

/** 11자리가 아니면 안 된 까닭을, 맞으면 잠시 기다린 뒤 문자를 보내지 못한 모습을 보인다. */
@Composable
private fun Phone(first: String, begin: PhoneStep = PhoneStep.WRITING) {
    var digits by remember { mutableStateOf(first) }
    var step by remember { mutableStateOf(begin) }
    LaunchedEffect(step) {
        if (step != PhoneStep.SENDING || begin == PhoneStep.SENDING) return@LaunchedEffect
        delay(1500)
        step = PhoneStep.SEND_FAILED
    }
    PhoneScreen(
        digits, { digits = it; if (step == PhoneStep.INVALID) step = PhoneStep.WRITING }, step,
        onSend = { step = if (digits.length == 11) PhoneStep.SENDING else PhoneStep.INVALID }, onOther = {}, onBack = {},
    )
}

@Composable
private fun Code(first: String, step: CodeStep = CodeStep.WRITING, left: Int = 521, resendIn: Int = 0) {
    var code by remember { mutableStateOf(first) }
    CodeScreen("01012345678", code, { code = it }, step, left, onResend = {}, onRetry = {}, onOther = {}, onBack = {}, resendIn = resendIn)
}

/** 여섯 자리를 다 쓰면 확인하고 → 달라요. 시간이 줄어들고, 20초 뒤에는 시간이 지난 모습이 된다. */
@Composable
private fun CodeFlow() {
    var code by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(CodeStep.WRITING) }
    var left by remember { mutableIntStateOf(20) }
    var resend by remember { mutableIntStateOf(5) }
    LaunchedEffect(step == CodeStep.EXPIRED) {
        while (left > 0) {
            delay(1000)
            left--
            if (resend > 0) resend--
        }
        step = CodeStep.EXPIRED
        code = ""
    }
    LaunchedEffect(step) {
        if (step != CodeStep.CHECKING) return@LaunchedEffect
        delay(1200)
        code = ""
        step = CodeStep.WRONG
    }
    CodeScreen(
        "01012345678", code, { code = it; step = if (it.length == 6) CodeStep.CHECKING else CodeStep.WRITING }, step, left,
        onResend = { left = 20; resend = 5; code = ""; step = CodeStep.WRITING }, onRetry = {}, onOther = {}, onBack = {}, resendIn = resend,
    )
}
