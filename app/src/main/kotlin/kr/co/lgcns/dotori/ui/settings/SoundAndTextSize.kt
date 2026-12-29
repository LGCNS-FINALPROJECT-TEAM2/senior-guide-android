package kr.co.lgcns.dotori.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.component.DotoriListScreen
import kr.co.lgcns.dotori.ui.component.GroupLine
import kr.co.lgcns.dotori.ui.component.RowIcon
import kr.co.lgcns.dotori.ui.component.SegmentPicker
import kr.co.lgcns.dotori.ui.component.SnugText
import kr.co.lgcns.dotori.ui.component.SwitchRow
import kr.co.lgcns.dotori.ui.component.keepTogether
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.theme.DotoriType
import kr.co.lgcns.dotori.ui.theme.LocalDotoriColors
import kr.co.lgcns.dotori.ui.tori.Tori
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 말 빠르기. */
internal enum class SpeechSpeed(@param:StringRes val label: Int) {
    SLOW(R.string.design_speed_slow),
    NORMAL(R.string.design_normal),
    FAST(R.string.design_speed_fast),
}

/** 도토리의 글자 크기. [scale]은 폰의 글자 크기 설정에 곱한다. */
internal enum class TextSize(@param:StringRes val label: Int, val scale: Float) {
    NORMAL(R.string.design_normal, 1f),
    LARGE(R.string.design_text_large, DotoriTokens.TEXT_SIZE_LARGE),
    LARGEST(R.string.design_text_largest, DotoriTokens.TEXT_SIZE_LARGEST);

    /**
     * [phone]의 글자를 이 크기로 키운 것. 폰에서 이미 많이 키웠으면 조금만 더 키우지만, 보통 < 크게 < 아주 크게는 늘 지킨다.
     * [DotoriTokens.TEXT_SIZE_MOST]를 넘는 만큼은 글자 배율이 아니라 화면 전체를 키운다. 배율을 더 올리면 큰 글자를 덜 키우는 표를 벗어난다.
     */
    fun on(phone: Density): Density {
        if (this == NORMAL) return phone
        val wanted = phone.fontScale * scale
        val most = maxOf(phone.fontScale, DotoriTokens.TEXT_SIZE_MOST)
        if (wanted <= most) return Density(phone.density, wanted)
        return Density(phone.density * (1 + (wanted / most - 1) * DotoriTokens.TEXT_SIZE_BEYOND), most)
    }
}

/**
 * 고른 [size]로 안쪽의 글자를 모두 키운다. 도토리의 화면과 다른 앱 위의 창을 [DotoriTheme] 바로 안에서 이것으로 감싼다.
 * 여백과 아이콘은 그대로다. 폰의 글자까지 더해 200%를 넘을 때만 함께 조금 커진다.
 */
@Composable
internal fun DotoriTextSize(size: TextSize, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalDensity provides size.on(LocalDensity.current), content)

/** 110.2 소리. 빠르기를 고르면 부르는 쪽이 그 빠르기로 「대전을 골라 주세요」를 읽어 준다. */
@Composable
internal fun SoundScreen(
    speaking: Boolean,
    speed: SpeechSpeed,
    onSpeakingChange: (Boolean) -> Unit,
    onSpeedChange: (SpeechSpeed) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DotoriListScreen(stringResource(R.string.design_sound), onBack, modifier) {
        item {
            SwitchRow(stringResource(R.string.design_sound_speak), speaking, onSpeakingChange, leading = { RowIcon(painterResource(R.drawable.ic_sound)) })
            GroupLine()
            Text(
                text = stringResource(R.string.design_speed),
                modifier = SideMargin.padding(top = DotoriTokens.SEGMENT_NAME_TOP_DP.dp, bottom = DotoriTokens.SEGMENT_NAME_GAP_DP.dp),
                color = LocalDotoriColors.current.ink,
                style = DotoriType.smallStrong,
            )
            SegmentPicker(SpeechSpeed.entries.map { stringResource(it.label) }, speed.ordinal, { onSpeedChange(SpeechSpeed.entries[it]) }, SideMargin)
            SpeechPreview(Modifier.padding(top = DotoriTokens.PREVIEW_TOP_IN_GROUP_DP.dp))
        }
    }
}

/** 110.3 글자 크기. 고르는 즉시 도토리의 글자가 모두 바뀐다([DotoriTextSize]). */
@Composable
internal fun TextSizeScreen(selected: TextSize, onSelect: (TextSize) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    DotoriListScreen(stringResource(R.string.design_text_size), onBack, modifier) {
        item {
            SegmentPicker(TextSize.entries.map { stringResource(it.label) }, selected.ordinal, { onSelect(TextSize.entries[it]) }, SideMargin)
            SpeechPreview(Modifier.padding(top = DotoriTokens.PREVIEW_TOP_DP.dp), stringResource(R.string.design_text_size_note))
        }
    }
}

private val SideMargin = Modifier.padding(horizontal = DotoriTokens.SCREEN_SIDE_DP.dp)

/** 미리보기. 안내할 때 실제로 보게 될 말풍선과 토리를 선으로만 싼 상자에 둔다. */
@Composable
private fun SpeechPreview(modifier: Modifier = Modifier, note: String? = null) {
    val colors = LocalDotoriColors.current
    Column(
        modifier = modifier
            .then(SideMargin)
            .fillMaxWidth()
            .border(DotoriTokens.READ_BOX_EDGE_DP.dp, colors.edge, RoundedCornerShape(DotoriTokens.READ_BOX_CORNER_DP.dp))
            .padding(horizontal = DotoriTokens.PREVIEW_PADDING_X_DP.dp)
            .padding(top = DotoriTokens.PREVIEW_PADDING_TOP_DP.dp, bottom = DotoriTokens.PREVIEW_PADDING_BOTTOM_DP.dp),
        verticalArrangement = Arrangement.spacedBy(DotoriTokens.PREVIEW_GAP_DP.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 좁은 폰에서 글자를 키우면 토리가 아래로 내려간다. 말풍선을 좁히면 낱말 가운데에서 줄이 바뀐다.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DotoriTokens.PREVIEW_GAP_DP.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(DotoriTokens.PREVIEW_GAP_DP.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            SnugText(
                text = stringResource(R.string.design_preview).keepTogether(),
                style = DotoriType.say,
                modifier = Modifier
                    .widthIn(max = DotoriTokens.PREVIEW_BUBBLE_MAX_WIDTH_DP.dp)
                    .bubble(colors.say)
                    .padding(horizontal = DotoriTokens.BUBBLE_PADDING_X_DP.dp, vertical = DotoriTokens.BUBBLE_PADDING_Y_DP.dp),
                color = colors.onSay,
                align = TextAlign.Start,
            )
            Box(Modifier.size(DotoriTokens.PREVIEW_TORI_WIDTH_DP.dp, DotoriTokens.PREVIEW_TORI_DP.dp)) { Tori(ToriPose.Calm, DotoriTokens.PREVIEW_TORI_DP.dp) }
        }
        if (note != null) Text(note.keepTogether(), color = colors.sub, style = DotoriType.note, textAlign = TextAlign.Center)
    }
}

/** 말풍선의 면과, 오른쪽 옆면 가운데에서 토리 쪽으로 나온 꼬리. */
private fun Modifier.bubble(color: Color): Modifier = drawBehind {
    val high = DotoriTokens.BUBBLE_TAIL_HEIGHT_DP.dp.toPx()
    val tail = Path().apply {
        moveTo(size.width - 1f, (size.height - high) / 2)
        lineTo(size.width + DotoriTokens.BUBBLE_TAIL_WIDTH_DP.dp.toPx(), size.height / 2)
        lineTo(size.width - 1f, (size.height + high) / 2)
        close()
    }
    drawPath(tail, color)
}.background(color, RoundedCornerShape(DotoriTokens.BUBBLE_CORNER_DP.dp))

@Preview(name = "110.2 소리", widthDp = 360, heightDp = 780)
@Preview(name = "110.2 소리 200%", widthDp = 360, heightDp = 780, fontScale = 2f)
@Composable
private fun SoundPreview() {
    DotoriTheme { SoundScreen(true, SpeechSpeed.NORMAL, onSpeakingChange = {}, onSpeedChange = {}, onBack = {}) }
}

@Preview(name = "110.4 글자 크기, 아주 크게", widthDp = 360, heightDp = 780)
@Composable
private fun TextSizePreview() {
    DotoriTheme { DotoriTextSize(TextSize.LARGEST) { TextSizeScreen(TextSize.LARGEST, onSelect = {}, onBack = {}) } }
}
