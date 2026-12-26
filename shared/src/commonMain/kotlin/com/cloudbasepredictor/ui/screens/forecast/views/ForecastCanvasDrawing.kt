@file:Suppress("MatchingDeclarationName")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.theme.readableOn
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

internal enum class CanvasTextAnchor {
    START,
    CENTER,
    END,
}

internal fun TextMeasurer.measureCanvasText(
    text: String,
    style: TextStyle,
): TextLayoutResult = measure(
    text = text,
    style = style,
    maxLines = 1,
    softWrap = false,
)

/** Draws one line while retaining the baseline-based positioning used by the forecast charts. */
internal fun DrawScope.drawCanvasText(
    textMeasurer: TextMeasurer,
    text: String,
    x: Float,
    baselineY: Float,
    style: TextStyle,
    anchor: CanvasTextAnchor = CanvasTextAnchor.START,
): TextLayoutResult {
    val layout = textMeasurer.measureCanvasText(text, style)
    drawCanvasLayout(layout, x, baselineY, anchor)
    return layout
}

/** Draws [layout], measured by [measureCanvasText], with its baseline at [baselineY]. */
internal fun DrawScope.drawCanvasLayout(
    layout: TextLayoutResult,
    x: Float,
    baselineY: Float,
    anchor: CanvasTextAnchor = CanvasTextAnchor.START,
) {
    val left = when (anchor) {
        CanvasTextAnchor.START -> x
        CanvasTextAnchor.CENTER -> x - layout.size.width / 2f
        CanvasTextAnchor.END -> x - layout.size.width
    }
    val topLeft = Offset(left, baselineY - layout.firstBaseline)
    drawingChart?.let { chart ->
        chartTextProbe?.onText(chart, layout.layoutInput.text.text, Rect(topLeft, layout.size.toSize()))
    }
    drawText(textLayoutResult = layout, topLeft = topLeft)
}

/** One line whose top stands at [top]: the offset to its baseline comes from the measured text. */
internal fun DrawScope.drawCanvasTextBelow(
    textMeasurer: TextMeasurer,
    text: String,
    x: Float,
    top: Float,
    style: TextStyle,
    anchor: CanvasTextAnchor = CanvasTextAnchor.START,
): TextLayoutResult {
    val layout = textMeasurer.measureCanvasText(text, style)
    drawCanvasLayout(layout, x, top + layout.firstBaseline, anchor)
    return layout
}

/** The baseline that centres the digits and capitals of [style] on [centerY]. */
internal fun Density.centredBaseline(centerY: Float, style: TextStyle): Float =
    centerY + style.fontSize.toPx() * CAP_HEIGHT_FRACTION / 2f

/**
 * Text layouts a chart's measurer keeps. A chart draws some 50 to 150 labels a frame; with the default 8 it
 * measured every label again in each frame of a cursor move.
 */
internal const val CHART_TEXT_CACHE_SIZE = 256

/** The smallest text of the charts, at a font scale of 1. */
internal val CHART_TEXT_MIN_SIZE = 11.sp

// Digits and capitals of the chart fonts are about 0.7 of the font size high.
private const val CAP_HEIGHT_FRACTION = 0.7f

/**
 * A chart's canvas. Each text it draws by [drawCanvasLayout] goes to the [chartTextProbe] of a test, with
 * its box in this canvas, so the test can tell that no two labels overlap and none is cut off.
 */
@Composable
internal fun ChartCanvas(modifier: Modifier, onDraw: DrawScope.() -> Unit) {
    val chart = remember { Any() }
    Canvas(modifier = modifier) {
        val probe = chartTextProbe
        if (probe == null) {
            onDraw()
        } else {
            probe.onChart(chart, size)
            drawingChart = chart
            try {
                onDraw()
            } finally {
                drawingChart = null
            }
        }
    }
}

/**
 * What a test learns of the text the charts draw: each chart canvas as it starts a frame, then each text it
 * draws, with its box in that canvas. Drawing runs on the main thread.
 */
interface ChartTextProbe {
    fun onChart(chart: Any, size: Size)

    fun onText(chart: Any, text: String, box: Rect)
}

/** Set by a test only, to learn where the charts draw their text. */
var chartTextProbe: ChartTextProbe? = null

// The chart whose frame is being drawn, while a probe listens.
private var drawingChart: Any? = null

/**
 * Altitude axis ticks: both bounds plus every multiple of [stepKm] between them. A multiple closer
 * than a quarter step to a bound is left out, so it does not draw a second, nearly identical label
 * or grid line next to that bound.
 */
internal fun buildAltitudeAxisTicks(
    minAltitudeKm: Float,
    maxAltitudeKm: Float,
    stepKm: Float,
): List<Float> {
    require(stepKm > 0f)
    val minimumGapKm = stepKm * MIN_TICK_GAP_STEP_FRACTION
    val firstIndex = ceil((minAltitudeKm + minimumGapKm) / stepKm).toInt()
    val lastIndex = floor((maxAltitudeKm - minimumGapKm) / stepKm).toInt()
    return buildList {
        add(minAltitudeKm)
        for (index in firstIndex..lastIndex) add(index * stepKm)
        if (maxAltitudeKm > minAltitudeKm) add(maxAltitudeKm)
    }
}

/** Vertical extent of a single-line label drawn by [drawCanvasText] at [baselineY]. */
internal fun TextLayoutResult.verticalSpanAt(baselineY: Float): ClosedFloatingPointRange<Float> {
    val top = baselineY - firstBaseline
    return top..(top + size.height)
}

/**
 * Keeps the axis ticks whose label stays clear of [reservedSpan], such as the axis unit label,
 * with at least [gap] between them.
 */
internal fun <T> ticksClearOfSpan(
    ticks: List<T>,
    reservedSpan: ClosedFloatingPointRange<Float>,
    gap: Float = 0f,
    labelSpan: (T) -> ClosedFloatingPointRange<Float>,
): List<T> = ticks.filter { tick ->
    val span = labelSpan(tick)
    span.endInclusive + gap <= reservedSpan.start || span.start >= reservedSpan.endInclusive + gap
}

internal fun formatFixedDecimal(
    value: Float,
    fractionDigits: Int,
    alwaysShowSign: Boolean = false,
    minimumIntegerDigits: Int = 1,
): String {
    require(fractionDigits >= 0)
    require(minimumIntegerDigits >= 1)
    if (!value.isFinite()) return value.toString()

    var scale = 1L
    repeat(fractionDigits) { scale *= DECIMAL_RADIX }
    val scaled = (abs(value.toDouble()) * scale).roundToLong()
    val whole = scaled / scale
    val fraction = scaled % scale
    val sign = when {
        value.toBits() < 0 -> "-"
        alwaysShowSign -> "+"
        else -> ""
    }
    val wholeText = whole.toString().padStart(minimumIntegerDigits, '0')
    return if (fractionDigits == 0) {
        "$sign$wholeText"
    } else {
        "$sign$wholeText.${fraction.toString().padStart(fractionDigits, '0')}"
    }
}

internal fun formatPaddedInt(
    value: Int,
    minimumDigits: Int,
): String {
    require(minimumDigits >= 1)
    val sign = if (value < 0) "-" else ""
    val magnitude = if (value == Int.MIN_VALUE) {
        -(value.toLong())
    } else {
        kotlin.math.abs(value).toLong()
    }
    return sign + magnitude.toString().padStart(minimumDigits, '0')
}

private const val DECIMAL_RADIX = 10L
private const val MIN_TICK_GAP_STEP_FRACTION = 0.25f

/** The background of the charts' plots: the surface with a touch of the text colour. */
internal fun ColorScheme.chartBackground(): Color = lerp(surface, onSurface, CHART_BACKGROUND_TINT)

internal const val CHART_BACKGROUND_TINT = 0.035f

/**
 * Colours of chart text that names a line or a value in the line's colour. Each is drawn [readableOn] the
 * chart, so it keeps its hue and has WCAG AA contrast in both themes.
 */
internal object ChartTextColors {
    val Sunshine = Color(0xFFFF8F00)
    val Precipitation = Color(0xFF1565C0)
    val MixingRatio = Color(0xFF5C88B4)
    val StuveCcl = Color(0xFFB36A27)
    val WindCcl = Color(0xFFFF8C00)
    val FreezingLevel = Color(0xFF00BCD4)
    val Temperature = Color(0xFFD83A3A)
    val Dewpoint = Color(0xFF2E6FB5)
    val Parcel = Color(0xFF59A36A)
}

internal val CHART_TEXT_COLORS = listOf(
    "sunshine" to ChartTextColors.Sunshine,
    "precipitation" to ChartTextColors.Precipitation,
    "mixing ratio" to ChartTextColors.MixingRatio,
    "Stüve CCL" to ChartTextColors.StuveCcl,
    "wind CCL" to ChartTextColors.WindCcl,
    "freezing level" to ChartTextColors.FreezingLevel,
    "temperature" to ChartTextColors.Temperature,
    "dewpoint" to ChartTextColors.Dewpoint,
    "parcel" to ChartTextColors.Parcel,
)

/** [color] as text on the chart background of the current theme. */
@Composable
internal fun chartTextColor(color: Color): Color {
    val background = MaterialTheme.colorScheme.chartBackground()
    return remember(color, background) { color.readableOn(background) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 40)
@Composable
private fun ChartCanvasPreview() {
    CloudbasePredictorTheme {
        val textMeasurer = rememberTextMeasurer()
        val hours = ForecastPreviewData.readyState.cloudChart.hours
        val style = TextStyle(
            color = chartTextColor(ChartTextColors.Sunshine),
            fontSize = CHART_TEXT_MIN_SIZE,
            fontFamily = FontFamily.Monospace,
        )
        ChartCanvas(modifier = Modifier.fillMaxSize()) {
            val step = size.width / hours.size
            hours.forEachIndexed { index, hour ->
                if (index % 3 == 0) {
                    drawCanvasTextBelow(textMeasurer, formatPaddedInt(hour, 2), step * (index + 0.5f), 4f, style)
                }
            }
        }
    }
}
