package com.cloudbasepredictor.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.SystemBars
import com.cloudbasepredictor.testutil.checkCaption
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.checkNothingOnThePlot
import com.cloudbasepredictor.ui.panes.windowLayout
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.forecastScreenStrings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The forecast of a phone in a split screen: the chart gets the height, and every control is still there. */
@RunWith(AndroidJUnit4::class)
class SplitScreenLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun splitScreen_givesTheHeightToTheChart() {
        val state = SimulatedTestData.forecastUiState(context)
        var openMap = ""
        composeRule.checkLayouts(
            cases = SPLIT_CASES,
            variants = SPLIT_CASES.map { it.size }.distinct().flatMap { size ->
                ForecastMode.entries.map { size to it }
            },
            content = { (size, mode) ->
                openMap = forecastScreenStrings().openMap
                // The host has no native map for the panel under the chart.
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    ForecastScreen(
                        uiState = state.copy(selectedForecastMode = mode),
                        onDateSelected = {},
                        onOpenMap = {},
                        layout = windowLayout(size.width.value, size.height.value),
                    )
                }
            },
        ) { (size, _) ->
            // Each window goes with its own layout.
            if (size != case.size) return@checkLayouts
            val chart = node(hasTestTag(ForecastTestTags.FORECAST_CHART_AREA)).boundsDp()
            val bars = case.systemBars.status + case.systemBars.navigationBottom
            val room = size.height.value - bars - ONE_ROW_BAR_DP * case.fontScale
            require(chart.height >= room) { "the chart gets ${chart.height} of ${size.height}" }
            checkControls(
                listOf(
                    node(hasTestTag(ForecastTestTags.DAY_BUTTON)),
                    node(hasTestTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)),
                    node(hasContentDescription(openMap)),
                ),
            )
            checkNothingOnThePlot()
            checkCaption()
        }
    }

    private companion object {
        // Halves of phones: 411 x 731, 360 x 640 and 320 x 568 dp, the app above.
        val SPLIT_CASES = listOf(DpSize(411.dp, 360.dp), DpSize(360.dp, 315.dp), DpSize(320.dp, 280.dp))
            .flatMap { size ->
                listOf(1f to "en", 1.3f to "de").map { (font, language) ->
                    LayoutCase(size, font, language, SystemBars("split screen", status = 24f))
                }
            }
        const val ONE_ROW_BAR_DP = 56f
    }
}
