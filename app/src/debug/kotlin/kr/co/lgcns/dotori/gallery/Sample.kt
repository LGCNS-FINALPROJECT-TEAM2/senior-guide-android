package kr.co.lgcns.dotori.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kr.co.lgcns.dotori.interaction.overlay.cardWindow
import kr.co.lgcns.dotori.ui.component.DotoriScrim
import kr.co.lgcns.dotori.ui.design.DotoriTokens

/** 견본 한 장. [number]는 화면 명세의 번호이고, 명세에 없는 상태는 번호 뒤에 글자가 붙는다. [state]는 그 화면([screen])의 상태다. */
internal class SamplePage(val number: String, val screen: String, val state: String, val content: @Composable () -> Unit)

/** 묶음 하나. 이름은 커밋의 이름과 같다. */
internal class SampleGroup(val name: String, build: SampleGroup.() -> Unit) {
    val pages = mutableListOf<SamplePage>()
    private var screen = ""

    init {
        build()
    }

    /** 이 뒤의 [state]가 속한 화면. */
    fun screen(name: String) {
        screen = name
    }

    fun state(number: String, name: String, content: @Composable () -> Unit) {
        pages += SamplePage(number, screen, name, content)
    }
}

/** 뒤에 있는 대상 앱 대신 쓰는 그림. */
internal val TargetApp = Brush.verticalGradient(0f to Color(0xFF1B6BEA), .3f to Color(0xFF6FA6F5), .3f to Color(0xFFF7F9FC), 1f to Color(0xFFF7F9FC))

/** 다른 앱 위에 카드가 떴을 때의 모습: 뒤의 앱은 어둡고 카드는 아래에 떠 있다. [top]이면 실제 창([cardWindow])처럼 화면 위쪽에 둔다(313.3). */
@Composable
internal fun OnApp(dimmed: Boolean = true, top: Boolean = false, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(TargetApp)) {
    if (dimmed) DotoriScrim(navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
    val above = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * DotoriTokens.CARD_UP_TOP_RATIO).toDp() }
    val place = if (top) Modifier.align(Alignment.TopCenter).padding(top = above) else Modifier.align(Alignment.BottomCenter).systemBarsPadding()
    Box(place.padding(DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp)) { content() }
}

internal const val KORAIL = "com.korail.talk"
internal const val BAEMIN = "com.sampleapp"
internal const val COUPANG = "com.coupang.mobile"

/** 폰에 설치된 앱의 아이콘. 없으면 null이다. */
@Composable
internal fun appIcon(packageName: String): Painter? {
    val packages = LocalContext.current.packageManager
    return remember(packageName) {
        runCatching { packages.getApplicationIcon(packageName) }.getOrNull()?.let { BitmapPainter(it.toBitmap(ICON_PX, ICON_PX).asImageBitmap()) }
    }
}

private const val ICON_PX = 192
