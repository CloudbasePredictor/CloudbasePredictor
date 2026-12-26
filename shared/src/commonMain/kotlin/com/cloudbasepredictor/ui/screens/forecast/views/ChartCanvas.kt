@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.theme.readableOn

/**
 * A chart's canvas. Each text it draws by [drawCanvasLayout] goes to the [chartTextProbe] of a test, with
 * its box in this canvas, so the test can tell that no two labels overlap and none is cut off.
 */
@OptIn(ChartTextProbeApi::class)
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
@ChartTextProbeApi
interface ChartTextProbe {
    fun onChart(chart: Any, size: Size)

    fun onText(chart: Any, text: String, box: Rect)
}

/** Set by a test only, to learn where the charts draw their text. */
@ChartTextProbeApi
var chartTextProbe: ChartTextProbe? = null

/** The probe is for tests: app code that sets it would slow every chart frame and leak what it holds. */
@RequiresOptIn(message = "Only tests listen to the text the charts draw.")
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
annotation class ChartTextProbeApi

/** The chart whose frame is being drawn, while a probe listens. */
internal var drawingChart: Any? = null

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

internal val CHART_TEXT_COLORS = with(ChartTextColors) {
    listOf(Sunshine, Precipitation, MixingRatio, StuveCcl, WindCcl, FreezingLevel, Temperature, Dewpoint, Parcel)
}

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
                drawCanvasTextBelow(
                    textMeasurer = textMeasurer,
                    text = formatPaddedInt(hour, minimumDigits = 2),
                    x = step * index,
                    top = PREVIEW_TOP.toPx(),
                    style = style,
                )
            }
        }
    }
}

private val PREVIEW_TOP = 4.dp
