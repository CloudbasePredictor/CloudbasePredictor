package com.cloudbasepredictor.ui.screens.forecast.views

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.testutil.backGesture
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_CURSOR_PANEL
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.THERMIC_VIEW
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.WIND_CHART_CANVAS
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies that the system back button dismisses an open tap overlay before it would navigate away,
 * for every forecast view that has one (Thermic, Wind; Stüve is covered separately).
 */
@RunWith(AndroidJUnit4::class)
class ForecastOverlayBackDismissInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun thermicView_backDismissesCursorPanelBeforeNavigating() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                ThermicForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    noThermalsMessage = ForecastPreviewData.noThermalsMessage,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.THERMIC,
                    ),
                    overlayBackHandler = { enabled, onBack ->
                        BackHandler(enabled = enabled, onBack = onBack)
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // Tap to show the crosshair info panel.
        composeRule.onNodeWithTag(THERMIC_VIEW).performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertExists()

        // Back must remove the overlay (and not navigate away).
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertDoesNotExist()
    }

    @Test
    fun windView_backDismissesCrosshairBeforeNavigating() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                WindForecastView(
                    strings = ForecastPreviewData.chartStrings,
                    uiState = SimulatedTestData.forecastUiState(
                        composeRule.activity,
                        mode = ForecastMode.WIND,
                    ),
                    overlayBackHandler = { enabled, onBack ->
                        BackHandler(enabled = enabled, onBack = onBack)
                    },
                )
            }
        }
        composeRule.waitForIdle()

        // Tap to place the crosshair overlay.
        composeRule.onNodeWithTag(WIND_CHART_CANVAS).performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(WIND_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "cursor"))

        // Back must clear the crosshair (and not navigate away).
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(WIND_CHART_CANVAS)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "idle"))
    }

    @Test
    fun forecastScreen_overlayTakesTheBackGestureBeforeTheScreenBelow() {
        var navigatedBack = 0
        composeRule.setContent {
            CloudbasePredictorTheme {
                // Stands for the navigation, which gets back after the forecast lets it pass.
                BackHandler { navigatedBack++ }
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(composeRule.activity, mode = ForecastMode.THERMIC),
                    onDateSelected = {},
                    onOpenMap = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(THERMIC_VIEW).performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertExists()

        gesture(commit = false)
        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertExists()
        assertEquals(0, navigatedBack)

        gesture(commit = true)
        composeRule.onNodeWithTag(THERMIC_CURSOR_PANEL).assertDoesNotExist()
        assertEquals(0, navigatedBack)

        gesture(commit = true)
        assertEquals(1, navigatedBack)
    }

    private fun gesture(commit: Boolean) {
        composeRule.runOnUiThread { composeRule.activity.backGesture(commit) }
        composeRule.waitForIdle()
    }
}
