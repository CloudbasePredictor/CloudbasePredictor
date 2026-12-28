package com.cloudbasepredictor.ui.screens.forecast.views

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.ChartTexts
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.isNearColor
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_VIEW
import com.cloudbasepredictor.ui.screens.forecast.WindLevelMarker
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Uses simulated forecast data only, so the test never depends on the real forecast backend.
 */
@RunWith(AndroidJUnit4::class)
class WindForecastVisualInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val chartTexts = ChartTexts()

    @Test
    fun windView_rendersThermicLevelMarkersOverWindSpeedBackground() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                WindForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        context = composeRule.activity,
                        mode = ForecastMode.WIND,
                    ),
                )
            }
        }
        composeRule.waitForIdle()

        val image = composeRule.onNodeWithTag(WIND_VIEW).captureToImage()
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)

        assertTrue(
            "Wind forecast should draw the CCL overlay on top of the wind-speed background.",
            pixels.countNearColor(target = CCL_ORANGE, tolerance = 2) > 100,
        )
        assertTrue(
            "Wind forecast should draw the freezing-level overlay on top of the wind-speed background.",
            pixels.countNearColor(target = Color.rgb(0x00, 0xBC, 0xD4), tolerance = 2) > 100,
        )
        assertTrue(
            "Wind forecast should keep the wind-speed cell colors visible behind overlays.",
            pixels.countStrongColors() > pixels.size / 20,
        )
    }

    /** A tap on the orange line reads the height that the line marks. */
    @Test
    fun windView_drawsTheCumulusBaseAtItsHeight() {
        val simulated = SimulatedTestData.forecastUiState(composeRule.activity, mode = ForecastMode.WIND)
        val chart = simulated.windChart.run { copy(cclKm = hours.map { WindLevelMarker(it, altitudeKm = 2.2f) }) }
        composeRule.setContent {
            CloudbasePredictorTheme {
                WindForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = simulated.copy(windChart = chart),
                )
            }
        }
        val view = composeRule.onNodeWithTag(WIND_VIEW)
        val image = view.captureToImage()
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        // The first pixel of the line in the right half; an arrow may cover it in some columns.
        val onTheLine = (image.width / 2 until image.width).firstNotNullOf { x ->
            (0 until image.height).firstOrNull { y -> isNearColor(pixels[y * image.width + x], CCL_ORANGE, 2) }
                ?.let { y -> Offset(x.toFloat(), y.toFloat()) }
        }

        view.performTouchInput { click(onTheLine) }

        // Such as "14h  2.2 km".
        val readout = chartTexts.of(view).single { it.endsWith(" km") }
        assertEquals(readout, 2.2f, readout.removeSuffix(" km").substringAfterLast(' ').toFloat(), 0.11f)
    }

    @Test
    fun windView_withoutALevelInView_saysSoInsteadOfDrawingWind() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                WindForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = ForecastPreviewData.windWithoutLevelsState,
                )
            }
        }

        composeRule.onNodeWithText(ForecastPreviewData.chartStrings.windNoData).assertIsDisplayed()
        val image = composeRule.onNodeWithTag(WIND_VIEW).captureToImage()
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        assertTrue(
            "The plot should show no wind-speed colors.",
            pixels.countWindSpeedBackgroundColors() < pixels.size / 100,
        )
    }
}

private val CCL_ORANGE = Color.rgb(0xFF, 0x8C, 0x00)

private fun IntArray.countNearColor(target: Int, tolerance: Int): Int = count { isNearColor(it, target, tolerance) }

/** The colors of the wind-speed scale from calm green to the reds of a jet, not the greys and whites around them. */
private fun IntArray.countStrongColors(): Int = count { color ->
    val channels = listOf(Color.red(color), Color.green(color), Color.blue(color))
    channels.max() - channels.min() > STRONG_COLOR_SPREAD
}

private const val STRONG_COLOR_SPREAD = 60

private fun IntArray.countWindSpeedBackgroundColors(): Int {
    return count { color ->
        val red = Color.red(color)
        val green = Color.green(color)
        val blue = Color.blue(color)
        green > 70 && green > blue + 20 && red > 35
    }
}
