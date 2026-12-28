package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.ChartTexts
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.STUVE_CHART_CANVAS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_CHART_CANVAS
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The read-out of a tap on the Wind and the Stüve chart, and their scales, in the units of the settings. */
@RunWith(AndroidJUnit4::class)
class ChartUnitsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val chartTexts = ChartTexts()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var units by mutableStateOf(UnitPreset.METRIC_KMH.resolveDisplayUnits())

    @Test
    fun windChart_readsInKnotsAndFeet() {
        val state = SimulatedTestData.forecastUiState(context, ForecastMode.WIND)
        // The same wind everywhere, with a number that the legend does not have.
        val evenWind = state.windChart.cells.map { it.copy(speedKmh = 43f, directionDeg = 270f) }
        val chart = state.windChart.copy(cells = evenWind)
        composeRule.setContent {
            CloudbasePredictorTheme {
                WindForecastView(
                    uiState = state.copy(windChart = chart, displayUnits = units),
                    strings = ForecastPreviewData.chartStrings,
                )
            }
        }
        val canvas = composeRule.onNodeWithTag(WIND_CHART_CANVAS)
        canvas.performTouchInput { click(Offset(centerX, height * LOW_IN_THE_CHART)) }

        val metric = chartTexts.of(canvas)
        assertShown(metric, "43", "43 km/h  270°", "km", "km/h")
        val kilometers = metric.numberBefore(" km")

        units = UnitPreset.AVIATION.resolveDisplayUnits()

        val aviation = chartTexts.of(canvas)
        assertShown(aviation, "23", "23 kt  270°", "kft", "kt")
        assertSameHeight(kilometers, feet = aviation.numberBefore(" ft"))
        assertTrue("No metric unit is left in $aviation", aviation.none { "km" in it })
    }

    @Test
    fun stuveReadout_isInKnotsAndFeet() {
        val state = SimulatedTestData.forecastUiState(context, ForecastMode.STUVE)
        val chart = state.stuveChart.copy(windBarbs = state.stuveChart.windBarbs.map { it.copy(speedKmh = 43f) })
        composeRule.setContent {
            CloudbasePredictorTheme {
                StuveForecastView(
                    uiState = state.copy(stuveChart = chart, displayUnits = units),
                    strings = ForecastPreviewData.chartStrings,
                )
            }
        }
        val canvas = composeRule.onNodeWithTag(STUVE_CHART_CANVAS)
        canvas.performTouchInput { click(Offset(centerX, height * LOW_IN_THE_CHART)) }

        val metric = chartTexts.of(canvas)
        assertShown(metric, "43")
        val kilometers = metric.numberBefore(" km")
        assertEquals("$metric", 1, metric.count { it.startsWith("43 km/h ") })

        units = UnitPreset.AVIATION.resolveDisplayUnits()

        val aviation = chartTexts.of(canvas)
        assertShown(aviation, "23")
        assertSameHeight(kilometers, feet = aviation.numberBefore(" ft"))
        assertEquals("$aviation", 1, aviation.count { it.startsWith("23 kt ") })
        assertTrue("No metric unit is left in $aviation", aviation.none { "km" in it })
    }

    private fun assertShown(texts: List<String>, vararg expected: String) =
        expected.forEach { assertTrue("\"$it\" is not in $texts", it in texts) }

    /** The number of the one text that ends with a height in [unit]. */
    private fun List<String>.numberBefore(unit: String): Float =
        single { it.endsWith(unit) }.removeSuffix(unit).substringAfterLast(' ').toFloat()

    /** Kilometres have one decimal. */
    private fun assertSameHeight(kilometers: Float, feet: Float) =
        assertEquals(kilometers, feet / FEET_PER_KILOMETER, 0.06f)

    private companion object {
        const val FEET_PER_KILOMETER = 3280.84f

        /** Below 10,000 ft, from where on heights are read in kft. */
        const val LOW_IN_THE_CHART = 0.7f
    }
}
