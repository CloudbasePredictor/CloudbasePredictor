package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.StuveForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.WindForecastView
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A chart with hardly any room, as in a small split-screen window, leaves things out but never fails. */
@RunWith(AndroidJUnit4::class)
class TinyChartTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun stuve_drawsAtTinySizes() = drawsAtTinySizes(ForecastMode.STUVE)

    @Test
    fun wind_drawsAtTinySizes() = drawsAtTinySizes(ForecastMode.WIND)

    @Test
    fun thermic_drawsAtTinySizes() = drawsAtTinySizes(ForecastMode.THERMIC)

    @Test
    fun clouds_drawAtTinySizes() = drawsAtTinySizes(ForecastMode.CLOUD)

    private data class Case(val size: DpSize, val fontScale: Float, val withFoehn: Boolean)

    private fun drawsAtTinySizes(mode: ForecastMode) {
        val plain = SimulatedTestData.forecastUiState(
            InstrumentationRegistry.getInstrumentation().targetContext,
            mode,
        )
        val presentation = ForecastFoehnPreviewData.presentation(0)
        val withFoehn = plain.copy(
            selectedDayIndex = 0,
            dayChips = presentation.dayChips,
            foehn = presentation.foehn,
        )
        var case by mutableStateOf(CASES.first())
        composeRule.setContent {
            // A new chart for each case, without the cursor of the last one.
            key(case) {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.ForcedSize(case.size) then
                        DeviceConfigurationOverride.FontScale(case.fontScale),
                ) {
                    CloudbasePredictorTheme {
                        Box(Modifier.testTag(CHART)) { Chart(mode, if (case.withFoehn) withFoehn else plain) }
                    }
                }
            }
        }
        CASES.forEach {
            case = it
            try {
                // The host draws only for a picture.
                composeRule.onRoot().captureToImage()
                // A tap high in the plot, right of the heights, opens the cursor.
                composeRule.onNodeWithTag(CHART).performTouchInput {
                    click(Offset(width * TAP_X, TAP_Y.toPx()))
                }
                composeRule.onRoot().captureToImage()
            } catch (failure: RuntimeException) {
                throw AssertionError("$mode in $it", failure)
            }
        }
        // The taps did open cursors: the last case, the largest, shows one.
        when (mode) {
            ForecastMode.STUVE -> composeRule.onNodeWithTag(ForecastTestTags.STUVE_CHART_CANVAS)
                .assert(!hasStateDescription("idle"))
            ForecastMode.WIND -> composeRule.onNodeWithTag(ForecastTestTags.WIND_CHART_CANVAS)
                .assert(hasStateDescription("cursor"))
            ForecastMode.THERMIC -> composeRule.onNodeWithTag(ForecastTestTags.THERMIC_CURSOR_PANEL).assertExists()
            ForecastMode.CLOUD -> Unit
        }
    }

    @Composable
    private fun Chart(mode: ForecastMode, uiState: ForecastReadyUiState) {
        val strings = forecastScreenStrings()
        when (mode) {
            ForecastMode.STUVE -> StuveForecastView(uiState = uiState, strings = strings.chart)
            ForecastMode.WIND -> WindForecastView(
                uiState = uiState,
                strings = strings.chart,
                foehnStrings = strings.foehn,
            )
            ForecastMode.THERMIC -> ThermicForecastView(
                uiState = uiState,
                strings = strings.chart,
                noThermalsMessage = strings.noThermals,
                foehnStrings = strings.foehn,
            )
            ForecastMode.CLOUD -> CloudForecastView(uiState = uiState, strings = strings.chart)
        }
    }

    private companion object {
        // In steps, as what has no room any more depends on the chart, the font and the strip.
        val CASES = (listOf(200 to 40, 200 to 110) + (40..160 step 10).map { 320 to it }).flatMap { (width, height) ->
            listOf(1f, 1.3f, 2f).flatMap { font ->
                listOf(false, true).map { Case(DpSize(width.dp, height.dp), font, it) }
            }
        } + Case(DpSize(320.dp, 240.dp), fontScale = 1f, withFoehn = false)
        const val CHART = "chart"
        const val TAP_X = 0.45f
        val TAP_Y = 22.dp
    }
}
