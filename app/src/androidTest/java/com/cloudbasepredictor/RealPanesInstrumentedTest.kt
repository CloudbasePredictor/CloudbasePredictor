package com.cloudbasepredictor

import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.testutil.ShellInput
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.windowLayout
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.settings.SettingsTestTags
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.maplibre.android.maps.MapView

/** The real map and the real forecast beside each other, with the bundled simulated forecast. */
@RunWith(AndroidJUnit4::class)
class RealPanesInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val graph get() = (composeRule.activity.application as CloudbasePredictorApplication).appGraph
    private var startsWithFavorites = true

    @Before
    fun setUp() {
        deleteFavorites()
        composeRule.runOnUiThread {
            startsWithFavorites = graph.mapStartupRepository.startWithFavorites.value
            graph.mapStartupRepository.setStartWithFavorites(true)
            graph.dataSourceRepository.setPreference(DataSourcePreference.SIMULATED)
        }
        turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        composeRule.runOnUiThread {
            graph.panePreferences.isForecastOpen = true
            graph.panePreferences.setMapOpen(currentLayout(), true)
        }
    }

    @After
    fun tearDown() {
        deleteFavorites()
        composeRule.runOnUiThread {
            graph.panePreferences.isForecastOpen = true
            graph.panePreferences.setMapOpen(currentLayout(), !currentLayout().isShort)
            graph.mapStartupRepository.setStartWithFavorites(startsWithFavorites)
            graph.dataSourceRepository.setPreference(DataSourcePreference.REAL)
        }
    }

    @Test
    fun movedMap_movesTheForecast_andATapBringsAClosedOneBack() {
        saveFavorite(FIRST)
        openFavorite(FIRST)

        repeatUntil({ !isForecastOf(FIRST) }) { swipeMap() }
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).assertIsDisplayed()

        // Beside the map only the map has a close button; the forecast is closed as a restart would find it.
        composeRule.onAllNodesWithTag(ForecastTestTags.CLOSE_BUTTON).assertCountEquals(0)
        composeRule.runOnUiThread { graph.panePreferences.isForecastOpen = false }
        composeRule.onNodeWithTag(ForecastTestTags.THERMIC_VIEW).assertDoesNotExist()
        openForecastFromMap()
        composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT).assertIsDisplayed()
    }

    @Test
    fun openingTheShownFavoriteAgain_endsTheWaitForTheMovedMap() {
        saveFavorite(FIRST)
        openFavorite(FIRST)
        repeatUntil({ !isForecastOf(FIRST) }) { swipeMap() }
        openFavorite(FIRST)

        // The second that the map has to rest passes only with the frames that the test draws.
        composeRule.mainClock.autoAdvance = false
        moveMap()
        composeRule.onNodeWithTag(MainNavigationItem.FAVORITES.testTag).performClick()
        repeat(FRAMES_BEFORE_LOAD) { drawFrame() }
        // The forecast shows the name as well.
        val isInList = hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))
        composeRule.onNode(hasText(FIRST.name) and isInList).performClick()
        repeat(FRAMES_AFTER_LOAD) { drawFrame() }
        assertFalse("the list is still open", exists(MapTestTags.FAVORITES_DIALOG))

        assertTrue("the forecast left the favorite that was opened", isForecastOf(FIRST))
    }

    @Test
    fun closingTheMapPane_keepsTheWaitOfTheMovedMap() {
        saveFavorite(FIRST)
        openFavorite(FIRST)
        repeatUntil({ !isForecastOf(FIRST) }) { swipeMap() }
        openFavorite(FIRST)

        composeRule.mainClock.autoAdvance = false
        moveMap()
        repeat(FRAMES_OF_A_STOP) { drawFrame() }
        composeRule.runOnUiThread { graph.panePreferences.setMapOpen(currentLayout(), false) }
        repeat(2) { drawFrame() }
        composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT).assertDoesNotExist()
        assertTrue("it loaded before the map was closed", isForecastOf(FIRST))
        repeat(FRAMES_AFTER_LOAD) { drawFrame() }

        assertFalse("the stop was dropped with the map", isForecastOf(FIRST))
    }

    @Test
    fun turningTheDevice_keepsTheWaitOfTheMovedMap() {
        saveFavorite(FIRST)
        openFavorite(FIRST)
        assertTurnKeepsTheStop(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)

        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).performTouchInput {
            swipe(start = topCenter + Offset(0f, HANDLE_MIDDLE.toPx()), end = topCenter - Offset(0f, PANEL_DRAG.toPx()))
        }
        assertTurnKeepsTheStop(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        assertIsNear("the map beside the forecast", awaitMapAtRest())
    }

    /** From the map pane to the panel of an upright phone, or back. */
    private fun assertTurnKeepsTheStop(orientation: Int) {
        val loads = graph.forecastMapLoads
        val before = loads.loadedPlace
        composeRule.mainClock.autoAdvance = false
        val stop = moveMap()
        repeat(FRAMES_OF_A_STOP) { drawFrame() }
        turn(orientation)
        assertEquals("it loaded before the turn", before, loads.loadedPlace)
        repeat(FRAMES_AFTER_LOAD) { if (loads.loadedPlace == before) drawFrame() }
        assertIsNear("the stop of the map", stop)
        composeRule.mainClock.autoAdvance = true
    }

    private fun assertIsNear(name: String, place: ForecastMapLocation) {
        val loaded = checkNotNull(graph.forecastMapLoads.loadedPlace)
        val distance = forecastMapDistanceMeters(loaded, place)
        assertTrue("the forecast of $loaded, not of $name at $place", distance < NEAR_METERS)
    }

    /** The map and the saved places need real time as well. */
    private fun drawFrame() {
        composeRule.mainClock.advanceTimeByFrame()
        Thread.sleep(FRAME_MILLIS)
    }

    @Test
    fun turningTheDevice_keepsTheFormOfAFavorite() {
        clickRail(MainNavigationItem.FAVORITES)
        composeRule.onNodeWithTag(MapTestTags.ADD_MANUAL_FAVORITE_BUTTON).performClick()
        composeRule.onNodeWithText(string(R.string.label_name)).performTextInput(FIRST.name)

        turn(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        composeRule.onNodeWithText(FIRST.name).assertExists()
        turn(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE)
        composeRule.onNodeWithText(FIRST.name).assertExists()

        composeRule.onNodeWithText(string(R.string.action_cancel)).performClick()
    }

    @Test
    fun favorites_openOnlyAtTheStart() {
        // Not from the list: opening it by hand is the end of the start as well.
        openForecastFromMap()

        saveFavorite(FIRST)
        // The second favorite makes the list long enough to open by itself.
        saveFavorite(SECOND)
        assertFavoritesStayClosed()

        clickRail(MainNavigationItem.SETTINGS)
        val switch = composeRule.onNodeWithTag(SettingsTestTags.START_WITH_FAVORITES_SWITCH)
        switch.performScrollTo().performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { !graph.mapStartupRepository.startWithFavorites.value }
        switch.performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { graph.mapStartupRepository.startWithFavorites.value }
        assertFavoritesStayClosed()
        clickRail(MainNavigationItem.MAP)
        assertFavoritesStayClosed()
    }

    private fun assertFavoritesStayClosed() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertDoesNotExist()
    }

    private fun openForecastFromMap() = repeatUntil({ exists(ForecastTestTags.THERMIC_VIEW) }) {
        composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT).performTouchInput { click(center) }
    }

    private fun openFavorite(place: SavedPlace) {
        clickRail(MainNavigationItem.FAVORITES)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodes(hasText(place.name)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(place.name).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { exists(ForecastTestTags.THERMIC_VIEW) && isForecastOf(place) }
    }

    /** The name is in the header, or in the button of the one low row on a phone. */
    private fun isForecastOf(place: SavedPlace): Boolean {
        val isInRow = composeRule.onAllNodes(hasTestTag(ForecastTestTags.DAY_BUTTON)).fetchSemanticsNodes().any {
            it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { text -> place.name in text }
        }
        return isInRow || composeRule.onAllNodes(hasText(place.name) or hasContentDescription(place.name))
            .fetchSemanticsNodes().isNotEmpty()
    }

    private fun exists(tag: String) = composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun clickRail(item: MainNavigationItem) {
        composeRule.onNodeWithTag(item.testTag).performClick()
        composeRule.waitForIdle()
    }

    /** The map takes no input before its style is there, and says nothing about it. */
    private fun repeatUntil(isDone: () -> Boolean, action: () -> Unit) {
        val end = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!isDone() && System.currentTimeMillis() < end) {
            action()
            val next = System.currentTimeMillis() + RETRY_MILLIS
            composeRule.waitUntil(TIMEOUT_MILLIS) { isDone() || System.currentTimeMillis() > next }
        }
        composeRule.waitUntil(RETRY_MILLIS) { isDone() }
    }

    /** The user moves the map; returns where it comes to rest. It takes no input before its style is there. */
    private fun moveMap(): ForecastMapLocation {
        val start = awaitMapAtRest()
        repeat(SWIPES) {
            swipeMap()
            val center = awaitMapAtRest()
            val distance = forecastMapDistanceMeters(start, center)
            if (distance > FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS) return center
        }
        throw AssertionError("the map did not move")
    }

    private fun swipeMap() {
        val corner = IntArray(2)
        val map = composeRule.runOnUiThread { checkNotNull(findMap()).also { it.getLocationOnScreen(corner) } }
        val x = corner[0] + map.width / 2
        val y = corner[1] + map.height / 2
        ShellInput.swipe(composeRule.activity, x, y, x, y + map.height / 4)
    }

    private fun awaitMapAtRest(): ForecastMapLocation {
        composeRule.waitUntil(TIMEOUT_MILLIS) { composeRule.runOnUiThread { findMap() != null } }
        var last: ForecastMapLocation? = null
        var isAtRest = false
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            Thread.sleep(MAP_POLL_MILLIS)
            var center: ForecastMapLocation? = null
            composeRule.runOnUiThread {
                findMap()?.getMapAsync { map ->
                    center = map.cameraPosition.target?.let { ForecastMapLocation(it.latitude, it.longitude) }
                }
            }
            isAtRest = center != null && center == last
            last = center
            isAtRest
        }
        return checkNotNull(last)
    }

    private fun findMap(): MapView? =
        (composeRule.activity.window.decorView as ViewGroup).allViews.filterIsInstance<MapView>().firstOrNull()

    private fun turn(orientation: Int) {
        val isLandscape = orientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        composeRule.runOnUiThread { composeRule.activity.requestedOrientation = orientation }
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            val size = composeRule.activity.resources.configuration
            size.screenWidthDp > size.screenHeightDp == isLandscape
        }
        composeRule.waitForIdle()
    }

    private fun currentLayout() = composeRule.activity.resources.configuration.run {
        windowLayout(screenWidthDp.toFloat(), screenHeightDp.toFloat())
    }

    private fun saveFavorite(place: SavedPlace) {
        runBlocking {
            check(graph.placeRepository.saveFavoritePlace(place))
            graph.placeRepository.observeFavoritePlaces().first { places -> places.any { it.id == place.id } }
        }
        composeRule.waitForIdle()
    }

    private fun deleteFavorites() = runBlocking {
        listOf(FIRST, SECOND).forEach { graph.placeRepository.deleteFavorite(it.id) }
    }

    private fun string(@StringRes id: Int): String = composeRule.activity.getString(id)

    private companion object {
        // Open Atlantic: no launch site nearby that could be merged with the favorite.
        val FIRST = SavedPlace.fromCoordinates(latitude = 45.0, longitude = -30.0)
            .copy(name = "Panes Test One", isFavorite = true)
        val SECOND = SavedPlace.fromCoordinates(latitude = 40.0, longitude = -35.0)
            .copy(name = "Panes Test Two", isFavorite = true)
        const val TIMEOUT_MILLIS = 30_000L
        const val RETRY_MILLIS = 4_000L
        const val FRAME_MILLIS = 60L
        const val MAP_POLL_MILLIS = 300L
        const val SWIPES = 5
        const val NEAR_METERS = 50.0
        val HANDLE_MIDDLE = 12.dp
        val PANEL_DRAG = 400.dp
        const val FRAMES_OF_A_STOP = 20
        const val FRAMES_BEFORE_LOAD = 40
        const val FRAMES_AFTER_LOAD = 150
    }
}
