package com.cloudbasepredictor.ui.screens.forecast

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** With the controls beside the chart, as on a phone on its side, the chart starts below the status bar. */
@RunWith(AndroidJUnit4::class)
class ForecastStatusBarInsetTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun chartBesideControls_startsBelowStatusBar() {
        composeRule.runOnUiThread { composeRule.activity.enableEdgeToEdge() }
        var statusBarBottomPx = 0
        composeRule.setContent {
            val density = LocalDensity.current
            val top = WindowInsets.statusBars.getTop(density)
            SideEffect { statusBarBottomPx = top }
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(composeRule.activity, mode = ForecastMode.STUVE),
                    onDateSelected = {},
                    onOpenMap = {},
                    layout = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
                )
            }
        }
        composeRule.waitForIdle()
        assumeTrue("the window has no status bar", statusBarBottomPx > 0)

        listOf(
            ForecastTestTags.FORECAST_CHART_AREA,
            ForecastTestTags.HELP_BUTTON,
            ForecastTestTags.MODEL_SELECTOR_BUTTON,
        ).forEach { tag ->
            val top = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInWindow.top
            check(top >= statusBarBottomPx - 1) {
                "$tag starts at $top px, under the status bar ending at $statusBarBottomPx px"
            }
        }
    }
}
