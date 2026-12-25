package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.then
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The cloud rows in a pane as wide as a tablet's; the phone cases are in [ForecastScreenTest]. */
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

        val density = nodeDensity(CLOUD_TIME_AXIS_ROW)
        val axisHeight = with(density) { bounds(CLOUD_TIME_AXIS_ROW).height.toDp() }
        // The labels stand on a baseline at their size and 4 dp below the top of the axis.
        val baseline = with(density) { HOUR_LABEL_SIZE.toDp() } + HOUR_LABEL_TOP
        assertTrue("Grown text, font ${density.fontScale}", density.fontScale > 2f)
        assertTrue("Hour labels on $baseline should fit the axis of $axisHeight", baseline <= axisHeight)
    }

    /** A wide phone on its side with the map closed is as wide as a tablet pane; its rows stay as they are. */
    @Test
    fun cloudForecastView_keepsThePhoneRowsOnAWidePhoneOnItsSide() {
        show(DpSize(664.dp, 380.dp), window = DpSize(960.dp, 411.dp))

        val rows = rowBounds()
        rows.zipWithNext().forEach { (upper, lower) ->
            assertTrue("A phone keeps its gaps: $upper, $lower", lower.top - upper.bottom > 1f)
        }
        val layersHeight = with(nodeDensity(CLOUD_LAYERS_ROW)) { rows[2].height.toDp() }
        assertEquals(PHONE_LAYERS_HEIGHT.value, layersHeight.value, 1f)
        assertEquals(1f, nodeDensity(CLOUD_LAYERS_ROW).fontScale, 0.001f)
    }

    private fun show(size: DpSize, fontScale: Float = 1f, window: DpSize? = null) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        composeRule.setContent {
            // Larger than the phone that runs the test.
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.ForcedSize(size) then DeviceConfigurationOverride.FontScale(fontScale),
            ) {
                val density = LocalDensity.current
                val windowInfo = LocalWindowInfo.current
                val shownWindow = window?.let {
                    val pixels = with(density) { IntSize(it.width.roundToPx(), it.height.roundToPx()) }
                    object : WindowInfo {
                        override val isWindowFocused = windowInfo.isWindowFocused
                        override val containerSize = pixels
                    }
                } ?: windowInfo
                CompositionLocalProvider(LocalWindowInfo provides shownWindow) {
                    CloudbasePredictorTheme {
                        CloudForecastView(
                            strings = ForecastPreviewData.chartStrings,
                            uiState = SimulatedTestData.forecastUiState(context, mode = ForecastMode.CLOUD),
                        )
                    }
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
        val HOUR_LABEL_SIZE = 12.sp
        val HOUR_LABEL_TOP = 4.dp
    }
}
