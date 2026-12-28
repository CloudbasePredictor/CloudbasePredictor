package com.cloudbasepredictor

import android.content.pm.ActivityInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.di.AppGraph
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import dev.zacsweers.metro.createGraphFactory
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith

/** The forecast as the user left it, after the app comes back from the background or the device turns. */
@RunWith(AndroidJUnit4::class)
class ForecastRestoreInstrumentedTest {
    private val application = ApplicationProvider.getApplicationContext<CloudbasePredictorApplication>()

    /** Around the activity: the graph remembers the chosen chart and data source, and other tests need their own. */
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
        setFakeSource(application.appGraph)
        runBlocking {
            check(application.appGraph.placeRepository.saveFavoritePlace(PLACE))
            check(application.appGraph.placeRepository.saveFavoritePlace(OTHER_PLACE))
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            application.appGraph.placeRepository.deleteFavorite(PLACE.id)
            application.appGraph.placeRepository.deleteFavorite(OTHER_PLACE.id)
        }
    }

    @Test
    fun chartDayHourAndMapPanel_surviveTheEndOfTheProcess() {
        leaveForecastChanged()

        restartFromSavedState()

        assertForecastIsAsLeft()
        assertMapWaitsForTheUser()
    }

    /** Back to the map ends the forecast and what it saved; the chart holds for the next one all the same. */
    @Test
    fun chart_survivesTheEndOfTheProcessOnTheMap() {
        openFromTheMap(PLACE)
        waitForTag(ForecastTestTags.THERMIC_VIEW)
        composeRule.onNodeWithTag(ForecastTestTags.STUVE_MODE_TAB).performClick()
        waitForTag(ForecastTestTags.STUVE_VIEW)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        waitForTag(MapTestTags.FAVORITES_CHIP)

        restartFromSavedState()

        waitForTag(MapTestTags.FAVORITES_CHIP)
        openFromTheMap(OTHER_PLACE)
        waitForTag(ForecastTestTags.STUVE_VIEW)
    }

    @Test
    fun dayHourAndMapPanel_surviveRotation() {
        leaveForecastChanged()

        rotateTo(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        waitForTag(ForecastTestTags.STUVE_VIEW)
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).assertDoesNotExist()
        rotateTo(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

        assertForecastIsAsLeft()
        assertMapWaitsForTheUser()
    }

    @Test
    fun anotherPlaceFromTheList_keepsDayAndMapPanelAndHasItsOwnHour() {
        leaveForecastChanged()

        chooseFromTheList(OTHER_PLACE)
        assertForecastIsAsLeft(OTHER_PLACE, hour = "12:00")

        chooseFromTheList(PLACE)
        assertForecastIsAsLeft()
    }

    private fun chooseFromTheList(place: SavedPlace) {
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        val row = hasText(place.name) and hasAnyAncestor(hasTestTag(ForecastTestTags.PLACES_LIST))
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNode(row).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(ForecastTestTags.PLACES_LIST)).fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodes(hasText(place.name)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun openFromTheMap(place: SavedPlace) {
        val favorite = hasText(place.name) and hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(favorite).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(favorite).performClick()
        waitForTag(DAY_CHIP)
    }

    private fun leaveForecastChanged() {
        openFromTheMap(PLACE)

        composeRule.onNodeWithTag(DAY_CHIP).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.STUVE_MODE_TAB).performClick()
        waitForTag(ForecastTestTags.STUVE_VIEW)
        composeRule.onNode(
            SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) and
                hasAnyAncestor(hasTestTag(ForecastTestTags.STUVE_TIME_SLIDER)),
        ).performSemanticsAction(SemanticsActions.SetProgress) { it(HOUR) }
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).performTouchInput {
            down(Offset(centerX, 12.dp.toPx()))
            repeat(DRAG_STEPS) { moveBy(Offset(0f, -20.dp.toPx())) }
            up()
        }

        assertForecastIsAsLeft()
    }

    private fun assertForecastIsAsLeft(place: SavedPlace = PLACE, hour: String = "15:00") {
        waitForTag(ForecastTestTags.STUVE_VIEW)
        composeRule.onNodeWithTag(DAY_CHIP).assertIsSelected()
        composeRule.onNodeWithTag(ForecastTestTags.STUVE_SELECTED_HOUR).assertTextEquals(hour)
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).assertHeightIsAtLeast(120.dp)
        composeRule.onNodeWithText(place.name).assertIsDisplayed()
    }

    /** The map moves to the place by itself, which must not count as choosing another one. */
    private fun assertMapWaitsForTheUser() {
        Thread.sleep(MAP_START_MILLIS)
        val tooClose = composeRule.activity.getString(
            R.string.forecast_map_update_too_close,
            FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS.roundToInt(),
        )
        composeRule.onNodeWithText(tooClose).assertDoesNotExist()
        composeRule.onNodeWithText(PLACE.name).assertIsDisplayed()
    }

    /**
     * What is left when Android stops the app in the background: the saved state. A test cannot end
     * its own process, so the view models and the application graph are dropped instead.
     */
    private fun restartFromSavedState() {
        val scenario = composeRule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        scenario.onActivity { it.viewModelStore.clear() }
        application.appGraph = createGraphFactory<AppGraph.Factory>().create(application).also(::setFakeSource)
        scenario.recreate()
        scenario.moveToState(Lifecycle.State.RESUMED)
    }

    private fun rotateTo(orientation: Int) {
        composeRule.activityRule.scenario.onActivity { it.requestedOrientation = orientation }
        val isPortrait = orientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            with(composeRule.activity.window.decorView) { (height > width) == isPortrait }
        }
        composeRule.waitForIdle()
    }

    private fun setFakeSource(graph: AppGraph) = composeRule.runOnUiThread {
        graph.dataSourceRepository.setPreference(DataSourcePreference.FAKE)
    }

    private fun waitForTag(tag: String) {
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private companion object {
        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        val PLACE = SavedPlace.fromCoordinates(latitude = 45.0, longitude = -30.0)
            .copy(name = "Restore Test Site", isFavorite = true)
        val OTHER_PLACE = SavedPlace.fromCoordinates(latitude = 44.0, longitude = -31.0)
            .copy(name = "Restore Test Other", isFavorite = true)
        const val DAY_CHIP = ForecastTestTags.DAY_CHIP_PREFIX + "2"
        const val HOUR = 15f
        const val DRAG_STEPS = 15
        const val MAP_START_MILLIS = 5_000L
        const val TIMEOUT_MILLIS = 20_000L
    }
}
