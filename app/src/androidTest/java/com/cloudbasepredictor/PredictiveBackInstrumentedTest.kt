package com.cloudbasepredictor

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.di.AppGraph
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.backGesture
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/**
 * The predictive back gesture through the pages of the real app: a gesture that is taken back leaves
 * the page as it was, one that is let go goes back one step.
 */
@RunWith(AndroidJUnit4::class)
class PredictiveBackInstrumentedTest {
    private val application = ApplicationProvider.getApplicationContext<CloudbasePredictorApplication>()

    /** Around the activity: the graph remembers the data source and the map panel, and other tests need their own. */
    @get:Rule(order = 0)
    val ownGraph = object : ExternalResource() {
        private val sharedGraph = application.appGraph

        override fun before() {
            application.appGraph = createGraphFactory<AppGraph.Factory>().create(application)
        }

        override fun after() {
            application.appGraph = sharedGraph
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        composeRule.runOnUiThread {
            application.appGraph.dataSourceRepository.setPreference(DataSourcePreference.FAKE)
        }
        runBlocking { check(application.appGraph.placeRepository.saveFavoritePlace(PLACE)) }
    }

    @After
    fun tearDown() {
        runBlocking { application.appGraph.placeRepository.deleteFavorite(PLACE.id) }
    }

    @Test
    fun settingsAndAbout_followTheBackGesture() {
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).performClick()
        waitForText(R.string.title_settings)
        composeRule.onNodeWithText(string(R.string.action_about)).performScrollTo().performClick()
        waitForText(R.string.title_about)

        gesture(commit = false)
        composeRule.onNodeWithText(string(R.string.title_about)).assertIsDisplayed()
        assertGone(R.string.title_settings)

        gesture(commit = true)
        waitForText(R.string.title_settings)
        assertGone(R.string.title_about)

        gesture(commit = false)
        composeRule.onNodeWithText(string(R.string.title_settings)).assertIsDisplayed()

        gesture(commit = true)
        assertGone(R.string.title_settings)
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).assertIsDisplayed()
    }

    /** An open map panel closes first, as the chart overlay does; the next gesture leaves the forecast. */
    @Test
    fun forecastMapPanel_closesBeforeTheForecast() {
        openForecastOfFavorite()
        openMapPanel()

        gesture(commit = false)
        waitForPanel(isOpen = true)
        composeRule.onNodeWithText(PLACE.name).assertIsDisplayed()

        gesture(commit = true)
        waitForPanel(isOpen = false)
        composeRule.onNodeWithText(PLACE.name).assertIsDisplayed()

        gesture(commit = false)
        composeRule.onNodeWithText(PLACE.name).assertIsDisplayed()

        gesture(commit = true)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(ForecastTestTags.MAP_PANEL_SURFACE)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).assertIsDisplayed()
    }

    /** The chart overlay lies on top of the open map panel, so it closes first, then the panel, then the forecast. */
    @Test
    fun chartOverlayOverMapPanel_closesFirst() {
        openForecastOfFavorite()
        openMapPanel()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(ForecastTestTags.THERMIC_VIEW)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).performTouchInput { click(center) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_CURSOR_PANEL).assertExists()

        gesture(commit = true)
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_CURSOR_PANEL).assertDoesNotExist()
        waitForPanel(isOpen = true)

        gesture(commit = true)
        waitForPanel(isOpen = false)
        composeRule.onNodeWithText(PLACE.name).assertIsDisplayed()

        gesture(commit = true)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(ForecastTestTags.MAP_PANEL_SURFACE)).fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag(MapTestTags.SETTINGS_BUTTON).assertIsDisplayed()
    }

    private fun openMapPanel() {
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).performTouchInput {
            down(Offset(centerX, 12.dp.toPx()))
            repeat(DRAG_STEPS) { moveBy(Offset(0f, -20.dp.toPx())) }
            up()
        }
        waitForPanel(isOpen = true)
    }

    private fun openForecastOfFavorite() {
        val favorite = hasText(PLACE.name) and hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_BUTTON).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(favorite).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(favorite).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(ForecastTestTags.MAP_PANEL_SURFACE)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForPanel(isOpen: Boolean) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            val bounds = composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).getBoundsInRoot()
            (bounds.bottom - bounds.top >= OPEN_PANEL_HEIGHT) == isOpen
        }
        if (isOpen) {
            composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).assertHeightIsAtLeast(OPEN_PANEL_HEIGHT)
        }
    }

    private fun gesture(commit: Boolean) {
        composeRule.runOnUiThread { composeRule.activity.backGesture(commit) }
        composeRule.waitForIdle()
    }

    private fun waitForText(@StringRes id: Int) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(string(id))).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(string(id)).assertIsDisplayed()
    }

    private fun assertGone(@StringRes id: Int) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(string(id))).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        val PLACE = SavedPlace.fromCoordinates(latitude = 44.0, longitude = -31.0)
            .copy(name = "Back Gesture Test Site", isFavorite = true)
        val OPEN_PANEL_HEIGHT = 120.dp
        const val DRAG_STEPS = 15
        const val TIMEOUT_MILLIS = 20_000L
    }
}
