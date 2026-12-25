package com.cloudbasepredictor.ui.screens.forecast

import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.DAY_BUTTON
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.DAY_CHIP_PREFIX
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_OPTION_PREFIX
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags.MODEL_SELECTOR_BUTTON
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The sheets of the forecast screen on a phone in landscape, which is lower than the list of models. */
class ForecastSheetInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var selectedModel: ForecastModel? = null

    @Before
    fun showForecastInLandscape() {
        composeRule.runOnUiThread {
            composeRule.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.activity.resources.configuration.run { screenWidthDp > screenHeightDp }
        }
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(composeRule.activity),
                    onDateSelected = {},
                    onModelSelected = { selectedModel = it },
                    onOpenMap = {},
                    // The map beside the forecast leaves one row for the controls, with a button for the days.
                    layout = WindowLayout(hasNavigationRail = true, isShort = true, arrangement = null),
                    onClose = {},
                )
            }
        }
    }

    @Test
    fun lastModel_isReachedBySwipingAndSelected() {
        composeRule.onNodeWithTag(MODEL_SELECTOR_BUTTON).performClick()
        dragSheet(from = FIRST_MODEL, dragUp = true)

        val lastModel = composeRule.onNodeWithTag(MODEL_OPTION_PREFIX + ForecastModel.BEST_MATCH.apiName)
        lastModel.assertIsDisplayed()
        lastModel.performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(FIRST_MODEL) }
        assertEquals(ForecastModel.BEST_MATCH, selectedModel)
    }

    @Test
    fun modelsAndDays_closeWhenDraggedDown() {
        listOf(MODEL_SELECTOR_BUTTON to FIRST_MODEL, DAY_BUTTON to FIRST_DAY).forEach { (button, content) ->
            composeRule.onNodeWithTag(button).performClick()
            composeRule.onNodeWithTag(content).assertIsDisplayed()

            dragSheet(from = content, dragUp = false)

            composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(content) }
        }
        assertEquals(null, selectedModel)
    }

    @Test
    fun help_isBesideTheViewsOrInTheModelList() {
        if (exists(ForecastTestTags.HELP_BUTTON)) {
            composeRule.onNodeWithTag(ForecastTestTags.HELP_BUTTON).assertIsDisplayed()
        } else {
            composeRule.onNodeWithTag(MODEL_SELECTOR_BUTTON).performClick()
            composeRule.onNodeWithTag(ForecastTestTags.MODEL_LIST_HELP).assertIsDisplayed()
        }
    }

    private fun dragSheet(from: String, dragUp: Boolean) {
        composeRule.onNodeWithTag(from).performTouchInput {
            val distance = DRAG_DISTANCE.toPx()
            swipe(start = center, end = center + Offset(0f, if (dragUp) -distance else distance))
        }
        composeRule.waitForIdle()
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private companion object {
        val FIRST_MODEL = MODEL_OPTION_PREFIX + ForecastModel.ICON_SEAMLESS.apiName
        const val FIRST_DAY = DAY_CHIP_PREFIX + "0"
        val DRAG_DISTANCE = 600.dp
        const val TIMEOUT_MILLIS = 10_000L
    }
}
