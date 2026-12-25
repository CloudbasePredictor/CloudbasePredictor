package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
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

/** The cloud rows in a pane as wide as a tablet's; the phone cases are in [ForecastScreenTest]. */
class CloudForecastViewTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cloudForecastView_growsEveryRowToFillATabletPane() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            // Larger than the phone that runs the test.
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(720.dp, 660.dp))) {
                CloudbasePredictorTheme {
                    CloudForecastView(
                        strings = ForecastPreviewData.chartStrings,
                        uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                    )
                }
            }
        }

        fun bounds(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val rows = listOf(CLOUD_SUNSHINE_ROW, CLOUD_RADIATION_ROW, CLOUD_LAYERS_ROW, CLOUD_RAIN_ROW).map(::bounds)
        rows.zipWithNext().forEach { (upper, lower) ->
            assertTrue("Rows should touch, not leave gaps: $upper, $lower", abs(lower.top - upper.bottom) <= 1f)
        }
        val axis = bounds(CLOUD_TIME_AXIS_ROW)
        assertTrue("The rows should reach the time axis", abs(axis.top - rows.last().bottom) <= 1f)
        // In the density of the forced size, not of the phone.
        val density = composeRule.onNodeWithTag(CLOUD_LAYERS_ROW).fetchSemanticsNode().layoutInfo.density
        val layersHeight = with(density) { rows[2].height.toDp() }
        assertTrue("Cloud layers should grow, are $layersHeight", layersHeight > MIN_GROWN_LAYERS_HEIGHT)
    }

    private companion object {
        // The phone's 144 dp, grown by more than half.
        val MIN_GROWN_LAYERS_HEIGHT = 220.dp
    }
}
