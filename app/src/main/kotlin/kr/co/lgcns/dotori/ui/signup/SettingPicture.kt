package kr.co.lgcns.dotori.ui.signup

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.fadeEnd
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DarkDotoriColors
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 폰의 설정에서 누를 곳 하나. 순서 그림 한 장이고, [caption]이 그 아래의 글이다. [bottom]은 폰 화면(폭 360)에서 누를 곳의 아랫변이다. */
internal enum class SettingStep(@param:StringRes val caption: Int, private val bottom: Float) {
    MORE(R.string.design_step_more, 100f),
    ALLOW_RESTRICTED(R.string.design_step_restricted, 150f),
    INSTALLED_APPS(R.string.design_step_installed, 297f),
    DOTORI(R.string.design_step_dotori, 172f),
    TURN_ON(R.string.design_step_allow, 330f);

    /** 폰 화면을 위로 얼마나 밀어 그릴지. 상태 표시줄만큼은 늘 밀고, 그림이 낮아 누를 곳이 아래에 가려지면 더 민다. [height]는 보이는 높이다. */
    fun scroll(height: Float): Float = maxOf(STATUS_BAR, bottom + UNDER_TARGET - height)

    companion object {
        private const val STATUS_BAR = 30f

        /** 누를 곳 아래로 남길 높이. 이만큼은 옅어진다. */
        private const val UNDER_TARGET = 37f

        /** 106.1. 도토리의 앱 정보에서 제한된 설정을 허용한다. 안드로이드 13부터, 설치 파일로 받은 앱에만 있다. */
        val Restricted = listOf(MORE, ALLOW_RESTRICTED)

        /** 106.4. 접근성 설정에서 도토리를 켠다. */
        val Accessibility = listOf(INSTALLED_APPS, DOTORI, TURN_ON)
    }
}

/** 그림 속 폰의 색. 도토리가 아니라 안드로이드 설정 화면의 색이다. */
private class PhoneColors(val background: Color, val card: Color, val text: Color, val small: Color, val line: Color)

private val LightPhone = PhoneColors(Color(0xFFF4F4F6), Color.White, Color(0xFF1F2023), Color(0xFF5B5F67), Color(0xFFECECEF))
private val DarkPhone = PhoneColors(Color(0xFF101012), Color(0xFF1F1F23), Color(0xFFF1F1F3), Color(0xFFB3B3BA), Color(0xFF2F2F34))

// 아래의 dp와 sp는 폭 360인 폰 화면에서의 값이다. 그림에 들어갈 때 함께 줄어든다
private const val PHONE_WIDTH = 360f
private const val PHONE_HEIGHT = 460f
private val Edge = 16.dp
private val GroupShape = RoundedCornerShape(22.dp)

/**
 * 순서 그림. 휴대폰 모양 안에 설정 화면의 윗부분을 그리고 누를 곳 하나에만 색을 둔다. 실제 버튼이 아니라 그림이라 TalkBack은 읽지 않는다.
 * 폰의 화면을 줄인 것이므로 글자 크기 설정을 따르지 않는다.
 */
@Composable
internal fun SettingPicture(step: SettingStep, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val colors = LocalDotoriColors.current
    val dark = colors == DarkDotoriColors
    val phone = if (dark) DarkPhone else LightPhone
    val frame = DotoriTokens.PICTURE_FRAME_DP.dp
    val shape = RoundedCornerShape(topStart = DotoriTokens.PICTURE_CORNER_DP.dp, topEnd = DotoriTokens.PICTURE_CORNER_DP.dp)
    val density = LocalDensity.current
    val scale = (width - frame * 2) / PHONE_WIDTH.dp
    Box(modifier.size(width, height).clipToBounds().fadeEnd(colors.background, DotoriTokens.PICTURE_FADE_DP.dp).clearAndSetSemantics {}) {
        // 아래는 열려 있다. 테두리의 아랫변은 그림 밖으로 내보낸다.
        Box(
            Modifier
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .requiredHeight(height + frame)
                .fillMaxWidth()
                .background(phone.background, shape)
                .border(frame, Color(if (dark) DotoriTokens.PICTURE_FRAME_DARK_ARGB else DotoriTokens.PICTURE_FRAME_ARGB), shape)
                .padding(frame)
                .clip(RoundedCornerShape(topStart = (DotoriTokens.PICTURE_CORNER_DP - DotoriTokens.PICTURE_FRAME_DP).dp, topEnd = (DotoriTokens.PICTURE_CORNER_DP - DotoriTokens.PICTURE_FRAME_DP).dp)),
        ) {
            CompositionLocalProvider(LocalDensity provides Density(density.density * scale, fontScale = 1f)) {
                PhoneScreenPart(step, phone, Modifier.offset(y = -step.scroll((height - frame).value / scale).dp))
            }
        }
    }
}

@Composable
private fun PhoneScreenPart(step: SettingStep, phone: PhoneColors, modifier: Modifier) = Box(modifier.wrapContentHeight(Alignment.Top, unbounded = true).requiredHeight(PHONE_HEIGHT.dp).fillMaxWidth()) {
    Column(Modifier.padding(horizontal = Edge).padding(top = 44.dp)) {
        when (step) {
            SettingStep.MORE, SettingStep.ALLOW_RESTRICTED -> {
                PhoneTitle(R.string.design_picture_app_info, phone) { Dots(phone, if (step == SettingStep.MORE) Modifier.hot(28.dp, finger = 8.dp) else Modifier) }
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    AppMark(60.dp, 50.dp, RoundedCornerShape(16.dp))
                    PhoneText(R.string.app_name, phone.text, 20f, weight = FontWeight.Bold)
                }
                PhoneGroup(phone) {
                    PhoneRow(R.string.design_picture_notification, phone, value = R.string.design_picture_notification_value)
                    PhoneLine(phone)
                    PhoneRow(R.string.design_permission, phone, value = R.string.design_picture_microphone)
                }
            }
            SettingStep.INSTALLED_APPS -> {
                PhoneTitle(R.string.design_picture_accessibility, phone)
                PhoneGroup(phone) {
                    PhoneRow(R.string.design_picture_hearing, phone)
                    PhoneLine(phone)
                    PhoneRow(R.string.design_picture_input, phone)
                    PhoneRow(R.string.design_picture_installed, phone, Modifier.hot(22.dp))
                }
            }
            SettingStep.DOTORI -> {
                PhoneTitle(R.string.design_picture_installed, phone)
                PhoneGroup(phone, Modifier.hot(22.dp)) {
                    PhoneRow(R.string.app_name, phone, value = R.string.design_picture_unused, leading = { AppMark(34.dp, 30.dp, RoundedCornerShape(10.dp)) })
                }
                repeat(2) { Spacer(Modifier.padding(top = 12.dp).fillMaxWidth().height(58.dp).background(phone.card.copy(alpha = .6f), GroupShape)) }
            }
            SettingStep.TURN_ON -> {
                PhoneTitle(R.string.app_name, phone)
                PhoneGroup(phone) { PhoneRow(R.string.design_picture_used, phone, on = true) }
                Spacer(Modifier.height(12.dp))
                PhoneGroup(phone) { PhoneRow(R.string.design_picture_shortcut, phone, value = R.string.design_off, on = false) }
            }
        }
    }
    if (step == SettingStep.ALLOW_RESTRICTED) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = 92.dp, end = Edge)
                .dropShadow(RoundedCornerShape(18.dp), Shadow(radius = 12.dp, color = Color(0x33000000), offset = DpOffset(0.dp, 8.dp)))
                .hot(18.dp)
                .background(phone.card, RoundedCornerShape(18.dp))
                .heightIn(min = 58.dp)
                .padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center,
        ) { PhoneText(R.string.design_picture_restricted, phone.text, 18f) }
    }
    if (step == SettingStep.TURN_ON) AskPanel(phone)
}

/** 맨 위의 줄: 뒤로, 화면 이름, 오른쪽의 [end]. */
@Composable
private fun PhoneTitle(@StringRes title: Int, phone: PhoneColors, end: @Composable () -> Unit = {}) = Row(
    Modifier.requiredWidth(PHONE_WIDTH.dp).padding(start = Edge, end = 8.dp, bottom = 10.dp).height(56.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null, Modifier.size(24.dp), phone.text)
    PhoneText(title, phone.text, 22f, Modifier.weight(1f).padding(start = 10.dp), FontWeight.Bold)
    end()
}

@Composable
private fun Dots(phone: PhoneColors, modifier: Modifier) = Column(modifier.size(56.dp), Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
    repeat(3) { Spacer(Modifier.size(4.5.dp).background(phone.text, CircleShape)) }
}

@Composable
private fun PhoneGroup(phone: PhoneColors, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth().background(phone.card, GroupShape)) { content() }

@Composable
private fun PhoneRow(
    @StringRes name: Int,
    phone: PhoneColors,
    modifier: Modifier = Modifier,
    @StringRes value: Int? = null,
    on: Boolean? = null,
    leading: @Composable (() -> Unit)? = null,
) = Row(
    modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 18.dp),
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    leading?.invoke()
    Column(Modifier.weight(1f)) {
        PhoneText(name, phone.text, 18f)
        if (value != null) PhoneText(value, phone.small, 15f, line = 1.4f)
    }
    if (on != null) PhoneSwitch(on)
}

@Composable
private fun PhoneLine(phone: PhoneColors) = Spacer(Modifier.fillMaxWidth().height(1.dp).background(phone.line))

@Composable
private fun PhoneSwitch(on: Boolean) = Box(
    Modifier.size(48.dp, 28.dp).background(Color(if (on) 0xFF3B7BF0 else 0xFFC4C8CF), CircleShape).padding(3.dp),
    contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
) { Spacer(Modifier.size(22.dp).background(Color.White, CircleShape)) }

/** 앱 아이콘 자리의 토리. */
@Composable
private fun AppMark(size: Dp, tori: Dp, shape: RoundedCornerShape) = Box(
    Modifier.size(size).background(Color.White, shape).border(1.dp, Color(0x12000000), shape),
    contentAlignment = Alignment.Center,
) { Tori(ToriPose.Calm, tori) }

/** 켜면 폰이 한 번 더 묻는 창. */
@Composable
private fun BoxScope.AskPanel(phone: PhoneColors) {
    Spacer(Modifier.fillMaxSize().background(Color(0x77000000)))
    Column(
        Modifier.align(Alignment.TopCenter).padding(top = 176.dp).padding(horizontal = 12.dp).fillMaxWidth().background(phone.card, RoundedCornerShape(26.dp)).padding(horizontal = 20.dp).padding(top = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PhoneText(R.string.design_picture_ask, phone.text, 20f, Modifier.padding(bottom = 16.dp), FontWeight.SemiBold, line = 1.4f, align = TextAlign.Center)
        Box(Modifier.hot(18.dp).fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) { PhoneText(R.string.design_picture_allow, phone.text, 18f) }
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) { PhoneText(R.string.design_picture_deny, phone.text, 18f) }
    }
}

/** 폰의 기본 글꼴로 쓴 글. */
@Composable
private fun PhoneText(
    @StringRes text: Int,
    color: Color,
    size: Float,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Medium,
    line: Float = 1.2f,
    align: TextAlign = TextAlign.Start,
) = Text(stringResource(text), modifier, color, style = TextStyle(fontSize = size.sp, fontWeight = weight, lineHeight = line.em, textAlign = align, lineBreak = LineBreak.Heading))

/** 누를 곳: 흰 띠와 알맹이 색 선을 바깥에 두르고, 오른쪽에 손가락 자리를 둔다. 그림에서 색이 있는 곳은 여기뿐이다. */
private fun Modifier.hot(corner: Dp, finger: Dp = 18.dp): Modifier = drawWithContent {
    val line = 3.dp.toPx()
    fun ring(out: Float, color: Color) {
        val r = CornerRadius(corner.toPx() + out)
        drawRoundRect(color, Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), r, Stroke(line))
    }
    ring(line / 2, Color.White)
    ring(line * 1.5f, Color(DotoriTokens.WORKING_ARGB))
    drawContent()
    val radius = 20.dp.toPx()
    val at = Offset(size.width - finger.toPx() - radius, center.y)
    drawCircle(Color(DotoriTokens.INK_ARGB).copy(alpha = .22f), radius, at)
    drawCircle(Color.White, radius + 1.dp.toPx(), at, style = Stroke(2.dp.toPx()))
}

@Preview(widthDp = 320)
@Composable
private fun PicturesPreview() {
    DotoriTheme {
        Column(Modifier.background(LocalDotoriColors.current.background).padding(9.dp), Arrangement.spacedBy(9.dp)) {
            SettingStep.entries.forEach { SettingPicture(it, DotoriTokens.PICTURE_WIDTH_DP.dp, DotoriTokens.PICTURE_HEIGHT_DP.dp) }
        }
    }
}
