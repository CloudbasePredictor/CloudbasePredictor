package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.then
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_LAYERS_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_RADIATION_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_RAIN_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_SUNSHINE_ROW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.CLOUD_TIME_AXIS_ROW
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The cloud rows in a pane as wide as a tablet's; the phone cases are in [ForecastScreenTest]. */
@RunWith(AndroidJUnit4::class)
class CloudForecastViewTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cloudForecastView_growsEveryRowToFillATabletPane() {
        show(DpSize(720.dp, 660.dp))

        val rows = rowBounds()
        rows.zipWithNext().forEach { (upper, lower) ->
            assertTrue("Rows should touch, not leave gaps: $upper, $lower", abs(lower.top - upper.bottom) <= 1f)
        }
        val axis = bounds(CLOUD_TIME_AXIS_ROW)
        assertTrue("The rows should reach the time axis", abs(axis.top - rows.last().bottom) <= 1f)
        val layersHeight = with(nodeDensity(CLOUD_LAYERS_ROW)) { rows[2].height.toDp() }
        assertTrue("Cloud layers should grow, are $layersHeight", layersHeight > MIN_GROWN_LAYERS_HEIGHT)
    }

    /** The hour labels grow with the rest of the text, and their strip with them, also at the largest font. */
    @Test
    fun cloudForecastView_keepsTheGrownHourLabelsInsideTheTimeAxisAtFontScale2() {
        show(DpSize(720.dp, 660.dp), fontScale = 2f)
        assertTrue("Grown text", nodeDensity(CLOUD_TIME_AXIS_ROW).fontScale > 2f)

        // The labels as drawn: ink in the strip, none in its first and last rows, where a cut label would touch.
        val pixels = composeRule.onNodeWithTag(CLOUD_TIME_AXIS_ROW).captureToImage().toPixelMap()
        val background = pixels[0, 0]
        fun isInk(x: Int, y: Int) = with(pixels[x, y]) {
            maxOf(abs(red - background.red), abs(green - background.green), abs(blue - background.blue)) > INK
        }
        val inkRows = (0 until pixels.height).filter { y -> (0 until pixels.width).any { x -> isInk(x, y) } }
        assertTrue("The hour labels should be drawn", inkRows.isNotEmpty())
        assertTrue(
            "Hour labels from row ${inkRows.first()} to ${inkRows.last()} of ${pixels.height} should not touch an edge",
            inkRows.first() > 0 && inkRows.last() < pixels.height - 1,
        )
    }

    /** A wide phone on its side with the map closed is as wide as a tablet pane: its rows fill the chart too. */
    @Test
    fun cloudForecastView_fillsTheChartOfAWidePhoneOnItsSide() {
        show(DpSize(664.dp, 380.dp))

        val rows = rowBounds()
        rows.zipWithNext().forEach { (upper, lower) ->
            assertTrue("Rows should touch, not leave gaps: $upper, $lower", abs(lower.top - upper.bottom) <= 1f)
        }
        val axis = bounds(CLOUD_TIME_AXIS_ROW)
        assertTrue("The rows should reach the time axis", abs(axis.top - rows.last().bottom) <= 1f)
        val layersHeight = with(nodeDensity(CLOUD_LAYERS_ROW)) { rows[2].height.toDp() }
        assertTrue("Cloud layers should grow, are $layersHeight", layersHeight > PHONE_LAYERS_HEIGHT)
    }

    private fun show(size: DpSize, fontScale: Float = 1f) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            // Larger than the phone that runs the test.
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(size) then DeviceConfigurationOverride.FontScale(fontScale),
            ) {
                CloudbasePredictorTheme {
                    CloudForecastView(
                        strings = ForecastPreviewData.chartStrings,
                        uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    )
                }
            }
        }
    }

    private fun bounds(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun rowBounds() =
        listOf(CLOUD_SUNSHINE_ROW, CLOUD_RADIATION_ROW, CLOUD_LAYERS_ROW, CLOUD_RAIN_ROW).map(::bounds)

    // In the density of the forced size and the chart, not of the phone.
    private fun nodeDensity(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().layoutInfo.density

    private companion object {
        // The phone's 144 dp, grown by more than half.
        val MIN_GROWN_LAYERS_HEIGHT = 220.dp
        val PHONE_LAYERS_HEIGHT = 144.dp
        // A channel this far from the background is a label, not a grid line.
        const val INK = 0.25f
    }
}
