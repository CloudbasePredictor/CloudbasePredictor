package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.then
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbe
import com.cloudbasepredictor.ui.screens.forecast.views.ChartTextProbeApi
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.StuveForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.WindForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.chartTextProbe
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The labels of the four charts on a 360 dp phone: each inside its canvas and none over another, at the
 * default font size and at 1.3 times it. Thermic and Wind also with the foehn strip of a day with every level, and
 * the charts with heights also in the low window of a split screen.
 */
@OptIn(ChartTextProbeApi::class)
@RunWith(AndroidJUnit4::class)
class ChartLabelLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    @After
    fun stopListening() {
        chartTextProbe = null
    }

    @Test
    fun stuveLabels_fitAtTheDefaultFont() = assertLabelsFit(ForecastMode.STUVE, fontScale = 1f)

    @Test
    fun stuveLabels_fitAtALargerFont() = assertLabelsFit(ForecastMode.STUVE, fontScale = LARGER_FONT)

    @Test
    fun windLabels_fitAtTheDefaultFont() = assertLabelsFit(ForecastMode.WIND, fontScale = 1f)

    @Test
    fun windLabels_fitAtALargerFont() = assertLabelsFit(ForecastMode.WIND, fontScale = LARGER_FONT)

    @Test
    fun thermicLabels_fitAtTheDefaultFont() = assertLabelsFit(ForecastMode.THERMIC, fontScale = 1f)

    @Test
    fun thermicLabels_fitAtALargerFont() = assertLabelsFit(ForecastMode.THERMIC, fontScale = LARGER_FONT)

    @Test
    fun cloudLabels_fitAtTheDefaultFont() = assertLabelsFit(ForecastMode.CLOUD, fontScale = 1f)

    @Test
    fun cloudLabels_fitAtALargerFont() = assertLabelsFit(ForecastMode.CLOUD, fontScale = LARGER_FONT)

    // German has the longest chart words.
    @Test
    fun stuveLabels_fitInGermanAtALargerFont() = assertLabelsFit(ForecastMode.STUVE, LARGER_FONT, GERMAN)

    @Test
    fun windLabels_fitInGermanAtALargerFont() = assertLabelsFit(ForecastMode.WIND, LARGER_FONT, GERMAN)

    @Test
    fun thermicLabels_fitInGermanAtALargerFont() = assertLabelsFit(ForecastMode.THERMIC, LARGER_FONT, GERMAN)

    @Test
    fun cloudLabels_fitInGermanAtALargerFont() = assertLabelsFit(ForecastMode.CLOUD, LARGER_FONT, GERMAN)

    @Test
    fun thermicFoehnLabels_fitAtTheDefaultFont() = assertLabelsFit(ForecastMode.THERMIC, 1f, withFoehn = true)

    @Test
    fun thermicFoehnLabels_fitAtALargerFont() = assertLabelsFit(ForecastMode.THERMIC, LARGER_FONT, withFoehn = true)

    @Test
    fun thermicFoehnLabels_fitInGermanAtALargerFont() =
        assertLabelsFit(ForecastMode.THERMIC, LARGER_FONT, GERMAN, withFoehn = true)

    @Test
    fun windFoehnLabels_fitAtTheDefaultFont() = assertLabelsFit(ForecastMode.WIND, 1f, withFoehn = true)

    @Test
    fun windFoehnLabels_fitAtALargerFont() = assertLabelsFit(ForecastMode.WIND, LARGER_FONT, withFoehn = true)

    @Test
    fun windFoehnLabels_fitInGermanAtALargerFont() =
        assertLabelsFit(ForecastMode.WIND, LARGER_FONT, GERMAN, withFoehn = true)

    @Test
    fun thermicLabels_fitInALowWindow() = assertLabelsFitInALowWindow(ForecastMode.THERMIC, withFoehn = false)

    @Test
    fun thermicFoehnLabels_fitInALowWindow() = assertLabelsFitInALowWindow(ForecastMode.THERMIC, withFoehn = true)

    @Test
    fun windLabels_fitInALowWindow() = assertLabelsFitInALowWindow(ForecastMode.WIND, withFoehn = false)

    @Test
    fun windFoehnLabels_fitInALowWindow() = assertLabelsFitInALowWindow(ForecastMode.WIND, withFoehn = true)

    @Test
    fun stuveLabels_fitInALowWindow() = assertLabelsFitInALowWindow(ForecastMode.STUVE, withFoehn = false)

    @Test
    fun stuveLabels_fitInALowWindowAtALargerFont() =
        assertLabelsFitInALowWindow(ForecastMode.STUVE, withFoehn = false, fontScale = LARGER_FONT)

    private fun assertLabelsFitInALowWindow(mode: ForecastMode, withFoehn: Boolean, fontScale: Float = 1f) =
        assertLabelsFit(mode, fontScale, withFoehn = withFoehn, size = LOW_CHART_SIZE, units = UnitPreset.AVIATION)

    private fun assertLabelsFit(
        mode: ForecastMode,
        fontScale: Float,
        language: String = "en",
        withFoehn: Boolean = false,
        size: DpSize = CHART_SIZE,
        units: UnitPreset = UnitPreset.METRIC_KMH,
    ) {
        val recorder = Recorder()
        chartTextProbe = recorder
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val simulated = SimulatedTestData.forecastUiState(context, mode)
            .copy(displayUnits = units.resolveDisplayUnits())
        // The first day of the preview foehn: none, possible, likely and strong, with the label of the day.
        val uiState = if (withFoehn) {
            val foehn = ForecastFoehnPreviewData.presentation(0)
            simulated.copy(selectedDayIndex = 0, dayChips = foehn.dayChips, foehn = foehn.foehn)
        } else {
            simulated
        }
        composeRule.setContent {
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(size) then
                    DeviceConfigurationOverride.FontScale(fontScale) then
                    DeviceConfigurationOverride.Locales(LocaleList(language)),
            ) {
                CloudbasePredictorTheme {
                    Chart(mode, uiState)
                }
            }
        }
        // The host draws nothing, and so records no text, until it takes a picture.
        composeRule.onRoot().captureToImage()

        val problems = composeRule.runOnIdle { recorder.problems() }
        assertTrue("Charts should draw text", recorder.textCount() > 0)
        if (withFoehn) assertTrue("The foehn strip should draw its words", recorder.chartCount() > 1)
        assertTrue("$mode at font scale $fontScale in $language:\n${problems.joinToString("\n")}", problems.isEmpty())
    }

    @Composable
    private fun Chart(mode: ForecastMode, uiState: ForecastReadyUiState) {
        // The app's texts in the language of the test.
        val screenStrings = forecastScreenStrings()
        val strings = screenStrings.chart
        when (mode) {
            ForecastMode.STUVE -> StuveForecastView(uiState = uiState, strings = strings)
            ForecastMode.WIND -> WindForecastView(
                uiState = uiState,
                strings = strings,
                foehnStrings = screenStrings.foehn,
            )
            ForecastMode.THERMIC -> ThermicForecastView(
                uiState = uiState,
                strings = strings,
                noThermalsMessage = screenStrings.noThermals,
                foehnStrings = screenStrings.foehn,
            )
            ForecastMode.CLOUD -> CloudForecastView(uiState = uiState, strings = strings)
        }
    }

    /** The text of each chart's last frame. */
    private class Recorder : ChartTextProbe {
        private class Frame(val size: Size) {
            val texts = mutableListOf<Pair<String, Rect>>()
        }

        private val frames = LinkedHashMap<Any, Frame>()

        override fun onChart(chart: Any, size: Size) {
            frames[chart] = Frame(size)
        }

        override fun onText(chart: Any, text: String, box: Rect) {
            frames[chart]?.texts?.add(text to box)
        }

        fun textCount() = frames.values.sumOf { it.texts.size }

        fun chartCount() = frames.values.count { it.texts.isNotEmpty() }

        fun problems(): List<String> = frames.values.flatMap { frame ->
            val canvas = Rect(Offset.Zero, frame.size).inflate(TOLERANCE_PX)
            val texts = frame.texts.filter { (text, _) -> text.isNotBlank() }
            val cut = texts.filterNot { (_, box) -> canvas.contains(box.topLeft) && canvas.contains(box.bottomRight) }
                .map { (text, box) -> "\"$text\" at $box is cut off by the canvas ${frame.size}" }
            val overlaps = texts.indices.flatMap { first ->
                (first + 1 until texts.size).mapNotNull { second ->
                    val (a, boxA) = texts[first]
                    val (b, boxB) = texts[second]
                    val common = boxA.intersect(boxB)
                    "\"$a\" at $boxA overlaps \"$b\" at $boxB"
                        .takeIf { common.width > TOLERANCE_PX && common.height > TOLERANCE_PX }
                }
            }
            cut + overlaps
        }
    }

    private companion object {
        const val LARGER_FONT = 1.3f
        const val GERMAN = "de"

        // The chart pane of a 360 x 740 dp phone, under the header and above the navigation bar.
        val CHART_SIZE = DpSize(360.dp, 560.dp)

        // The least that a split screen leaves the chart, on a phone of 320 x 568 dp: its half less the status bar,
        // the row of controls and the handle of the map.
        val LOW_CHART_SIZE = DpSize(248.dp, 180.dp)

        // Text boxes include the line's padding above and below the glyphs; a pixel of it may touch.
        const val TOLERANCE_PX = 1f
    }
}
