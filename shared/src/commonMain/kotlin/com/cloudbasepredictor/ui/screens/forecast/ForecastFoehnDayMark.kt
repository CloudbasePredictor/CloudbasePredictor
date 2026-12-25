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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.CanvasTextAnchor
import com.cloudbasepredictor.ui.screens.forecast.views.drawCanvasText
import com.cloudbasepredictor.ui.screens.forecast.views.drawFoehnIcon
import com.cloudbasepredictor.ui.screens.forecast.views.foehnColors
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The foehn texts of the day chips, which stand in several places; the screen of each platform provides them. */
val LocalForecastFoehnStrings = staticCompositionLocalOf { englishForecastFoehnStrings }

/** The filled bars of a mark, one to three like a signal meter; none for missing data, which shows "?". */
fun foehnMarkBars(mark: FoehnSignal): Int = when (mark) {
    FoehnSignal.POSSIBLE -> 1
    FoehnSignal.LIKELY -> 2
    FoehnSignal.STRONG -> 3
    FoehnSignal.NO_DATA, FoehnSignal.NONE -> 0
}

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
    chip: @Composable () -> Unit,
) {
    val name = LocalForecastFoehnStrings.current.dayMark(mark)
    if (mark == null || name == null) {
        Box(modifier = modifier) { chip() }
        return
    }
    Box(modifier = modifier) {
        chip()
        ForecastFoehnDayMark(
            mark = mark,
            name = name,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 4.dp, y = -(if (compact) FOEHN_DAY_MARK_OVERHANG else FILTER_CHIP_MARK_OVERHANG))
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

/** The badge: the foehn sign with one to three bars, or with "?" when values are missing. */
@Composable
internal fun ForecastFoehnDayMark(
    mark: FoehnSignal,
    name: String,
    modifier: Modifier = Modifier,
) {
    val colors = foehnColors()
    val textMeasurer = rememberTextMeasurer()
    val questionStyle = remember(colors) {
        TextStyle(color = colors.onBackground, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
    val bars = foehnMarkBars(mark)
    Canvas(
        modifier = modifier
            .size(width = 33.dp, height = 16.dp)
            .semantics { contentDescription = name },
    ) {
        val frame = colors.of(mark)
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(color = colors.background, cornerRadius = radius)
        drawRoundRect(color = frame, cornerRadius = radius, style = Stroke(width = 1.4.dp.toPx()))
        drawFoehnIcon(Offset(4.dp.toPx(), 2.5.dp.toPx()), 11.dp.toPx(), colors.onBackground)
        if (mark == FoehnSignal.NO_DATA) {
            drawCanvasText(
                textMeasurer = textMeasurer,
                text = "?",
                x = 23.dp.toPx(),
                baselineY = 12.dp.toPx(),
                style = questionStyle,
                anchor = CanvasTextAnchor.CENTER,
            )
            return@Canvas
        }
        repeat(MARK_BAR_COUNT) { bar ->
            val height = (4 + bar * 3).dp.toPx()
            val topLeft = Offset((17 + bar * 4.4f).dp.toPx(), 13.dp.toPx() - height)
            val barSize = Size(3.2.dp.toPx(), height)
            val corner = CornerRadius(0.7.dp.toPx())
            if (bar < bars) {
                drawRoundRect(color = frame, topLeft = topLeft, size = barSize, cornerRadius = corner)
            } else {
                drawRoundRect(
                    color = colors.noData,
                    topLeft = topLeft,
                    size = barSize,
                    cornerRadius = corner,
                    style = Stroke(width = 0.8.dp.toPx()),
                )
            }
        }
    }
}

private const val MARK_BAR_COUNT = 3

@Preview(name = "Foehn day marks", showBackground = true)
@Composable
private fun ForecastFoehnDayMarkPreview() {
    CloudbasePredictorTheme {
        Row(modifier = Modifier.padding(12.dp)) {
            ForecastFoehnPreviewData.dayChips.forEachIndexed { index, chip ->
                ForecastFoehnMarkedChip(
                    mark = chip.foehnMark,
                    index = index,
                    modifier = Modifier.padding(end = 10.dp, top = 8.dp),
                ) {
                    ForecastDayChip(dayChip = chip, index = index, selected = index == 0, onDateSelected = {})
                }
            }
        }
    }
}
