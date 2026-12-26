@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.CanvasTextAnchor
import com.cloudbasepredictor.ui.screens.forecast.views.drawCanvasText
import com.cloudbasepredictor.ui.screens.forecast.views.drawFoehnIcon
import com.cloudbasepredictor.ui.screens.forecast.views.foehnColors
import com.cloudbasepredictor.ui.screens.forecast.views.measureCanvasText
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The foehn texts of the day chips, which stand in several places; the screen of each platform provides them. */
val LocalForecastFoehnStrings = staticCompositionLocalOf { englishForecastFoehnStrings }

/**
 * [chip] with the foehn mark of its day on its upper corner. The mark lies over the edge, so the chip keeps its size
 * and the row its layout; a day without a mark is the chip alone.
 */
@Composable
internal fun ForecastFoehnMarkedChip(
    mark: FoehnSignal?,
    index: Int,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    tenths: Int? = null,
    chip: @Composable () -> Unit,
) {
    val name = LocalForecastFoehnStrings.current.dayLabel(mark, tenths.takeIf { mark?.isLevel == true })
    if (mark == null || name == null) {
        Box(modifier = modifier) { chip() }
        return
    }
    val largeText = LocalDensity.current.fontScale > MAX_FONT_SCALE_WITH_NUMBER
    // Large text reaches nearer the corner: the badge moves a little further right, not up, where the row would
    // cut it.
    val shift = if (largeText) LARGE_TEXT_MARK_SHIFT else 0.dp
    Box(modifier = modifier) {
        chip()
        ForecastFoehnDayMark(
            mark = mark,
            name = name,
            tenths = tenths.takeIf { mark.isLevel && !largeText },
            // With large text the day's name grows towards the badge: then only the dot stays, without the sign.
            dotOnly = largeText && mark.isLevel,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(
                    x = 4.dp + shift,
                    y = -(if (compact) FOEHN_DAY_MARK_OVERHANG else FILTER_CHIP_MARK_OVERHANG),
                )
                .testTag("${ForecastTestTags.FOEHN_DAY_MARK_PREFIX}$index"),
        )
    }
}

/**
 * How far a day mark reaches above a compact chip, which has no touch margin of its own. Its lower edge stays clear
 * of the chip's text; a row of compact chips with marks keeps this much room above it.
 */
val FOEHN_DAY_MARK_OVERHANG = 11.dp

/** A filter chip has a touch margin above it, so its mark reaches less far beyond its bounds. */
private val FILTER_CHIP_MARK_OVERHANG = 6.dp

/**
 * The badge: a dot in the colour of the level with "6/10" where the zone has a number (on how many of 10 such days
 * foehn came to the valley), else the foehn sign with the dot; the foehn sign with "?" for missing values. The dot
 * is hollow for possible, filled for likely and a dot in a ring for the top level, so the level does not rest on the
 * colour alone. It stays as narrow as the badge of three bars before it and does not grow with the font
 * scale, so that it does not cover the day's name on a narrow chip; its name for screen readers carries the number.
 */
@Composable
internal fun ForecastFoehnDayMark(
    mark: FoehnSignal,
    name: String,
    modifier: Modifier = Modifier,
    tenths: Int? = null,
    dotOnly: Boolean = false,
) {
    val colors = foehnColors()
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // In dp, not sp: the badge keeps its size at any font scale.
    val textStyle = remember(colors, density) {
        TextStyle(
            color = colors.onBackground,
            fontSize = with(density) { MARK_TEXT_SIZE.toSp() },
            fontWeight = FontWeight.Bold,
        )
    }
    val text = if (mark == FoehnSignal.NO_DATA) "?" else tenths?.let(::foehnTenthsShort)
    val textWidth = remember(text, textStyle, density) {
        text?.let { with(density) { textMeasurer.measureCanvasText(it, textStyle).size.width.toDp() } } ?: 0.dp
    }
    val dotted = mark != FoehnSignal.NO_DATA
    // The sign gives way to the number: the coloured frame and dot already say foehn.
    val withSign = (text == null || !dotted) && !dotOnly
    val start = if (withSign) MARK_START else MARK_END
    val width = markWidth(start, dotted, textWidth.takeIf { text != null })
    Canvas(
        modifier = modifier
            .size(width = width, height = 16.dp)
            .semantics { contentDescription = name },
    ) {
        val frame = colors.of(mark)
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(color = colors.background, cornerRadius = radius)
        drawRoundRect(color = frame, cornerRadius = radius, style = Stroke(width = 1.4.dp.toPx()))
        if (withSign) drawFoehnIcon(Offset(4.dp.toPx(), 2.5.dp.toPx()), 11.dp.toPx(), colors.onBackground)
        var x = start.toPx()
        if (dotted) {
            drawLevelDot(mark, frame, Offset(x + MARK_DOT.toPx() / 2f, size.height / 2f))
            x += (MARK_DOT + MARK_GAP).toPx()
        }
        if (text != null) {
            drawCanvasText(
                textMeasurer = textMeasurer,
                text = text,
                x = x,
                baselineY = 11.5.dp.toPx(),
                style = textStyle,
                anchor = CanvasTextAnchor.START,
            )
        }
    }
}

/** The dot of a level: its shape carries the level, not only the colour: hollow, filled, a dot in a ring. */
private fun DrawScope.drawLevelDot(mark: FoehnSignal, color: Color, center: Offset) {
    val ring = Stroke(width = 1.4.dp.toPx())
    val ringRadius = MARK_DOT.toPx() / 2f - 0.7.dp.toPx()
    when (mark) {
        FoehnSignal.POSSIBLE -> drawCircle(color = color, radius = ringRadius, center = center, style = ring)
        FoehnSignal.STRONG -> {
            // A thinner ring and a small centre leave a clear gap of 1.3 dp, visible at 1x too.
            val thin = MARK_STRONG_RING.toPx()
            drawCircle(color = color, radius = MARK_DOT.toPx() / 2f - thin / 2f, center = center, style = Stroke(thin))
            drawCircle(color = color, radius = MARK_INNER_DOT.toPx() / 2f, center = center)
        }
        else -> drawCircle(color = color, radius = MARK_DOT.toPx() / 2f, center = center)
    }
}

/** The width of a badge whose content starts at [start], with a dot when [dotted] and a text of [textWidth]. */
private fun markWidth(start: Dp, dotted: Boolean, textWidth: Dp?): Dp =
    start + (if (dotted) MARK_DOT + MARK_GAP else 0.dp) + (textWidth?.let { it + MARK_GAP } ?: 0.dp) + MARK_END

private val MARK_START = 17.dp
private val MARK_DOT = 7.dp
private val MARK_INNER_DOT = 2.2.dp
private val MARK_STRONG_RING = 1.1.dp
private val MARK_GAP = 2.dp
private val MARK_END = 4.dp
private val MARK_TEXT_SIZE = 10.dp

/** Above this font scale the badge shows the dot without the number; its name still says it. */
private const val MAX_FONT_SCALE_WITH_NUMBER = 1.15f

private val LARGE_TEXT_MARK_SHIFT = 4.dp

@Preview(name = "Foehn day marks", showBackground = true)
@Composable
private fun ForecastFoehnDayMarkPreview() {
    CloudbasePredictorTheme {
        Row(modifier = Modifier.padding(12.dp)) {
            ForecastFoehnPreviewData.dayChips.forEachIndexed { index, chip ->
                ForecastFoehnMarkedChip(
                    mark = chip.foehnMark,
                    index = index,
                    tenths = chip.foehnTenths,
                    modifier = Modifier.padding(end = 10.dp, top = 8.dp),
                ) {
                    ForecastDayChip(dayChip = chip, index = index, selected = index == 0, onDateSelected = {})
                }
            }
        }
    }
}
