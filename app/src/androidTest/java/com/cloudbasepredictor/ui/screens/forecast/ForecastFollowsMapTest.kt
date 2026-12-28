package com.cloudbasepredictor.ui.screens.forecast

import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.testutil.ShellInput
import com.cloudbasepredictor.testutil.findMapView
import com.cloudbasepredictor.testutil.mapCenter
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.map.MapChrome
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** The forecast follows the real map of the panel, at a clock that only the test moves. */
@RunWith(AndroidJUnit4::class)
class ForecastFollowsMapTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val clock = AtomicLong(FIRST_MILLIS)
    /** How often the map came to rest at a new place. */
    private val stops = AtomicInteger()
    private val loaded = mutableListOf<ForecastMapLocation>()
    private var isShown by mutableStateOf(true)
    private val loads = ForecastMapLoads(
        nowMillis = clock::get,
        isSaved = { stops.incrementAndGet(); false },
    )

    @Test
    fun aStopInThePause_waitsUnderTheTimerAndLoadsByItself() {
        showOpenPanel()
        loadFirstPlace()

        swipeMap()
        awaitThat { timerText() == seconds(2) }
        passTime(PAUSE_MILLIS - 1)
        assertEquals(1, loaded.size)
        passTime(1)
        awaitThat { loaded.size == 2 }
        val loading = composeRule.activity.getString(R.string.loading_forecast)
        awaitThat { timerText() == loading }
        composeRule.runOnUiThread { loads.forecastLoaded(loaded.last()) }
        awaitThat { timerText() == null }
    }

    @Test
    fun aNewMove_startsTheSecondAgain() {
        showOpenPanel()
        swipeMap()
        passTime(REST_MILLIS - 100)
        swipeMap()
        passTime(REST_MILLIS - 100)
        assertTrue("it loaded ${loaded.size} times before a second at rest", loaded.isEmpty())

        passTime(100)
        awaitThat { loaded.size == 1 }
    }

    @Test
    fun leavingTheForecast_endsTheWait() {
        showOpenPanel()
        swipeMap()
        isShown = false
        passTime(LONG_MILLIS)

        assertTrue(loaded.isEmpty())
    }

    @Test
    fun closingThePanel_keepsTheWait_andTheMapStaysWhereTheForecastIs() {
        showOpenPanel()
        loadFirstPlace()
        swipeMap()
        dragPanel(down = true)
        awaitThat { panelHeight() < CLOSED_HEIGHT }
        assertEquals("it loaded before the panel was closed", 1, loaded.size)
        passTime(PAUSE_MILLIS)
        awaitThat { loaded.size == 2 }

        dragPanel(down = false)
        awaitThat { panelHeight() > OPEN_HEIGHT }
        assertNear(loaded[1], startOfSwipe())
        passTime(LONG_MILLIS)
        awaitThat { loaded.size == 3 }
        assertNear(checkNotNull(composeRule.activity.mapCenter()), loaded[2])
    }

    @Test
    fun openingTheShownPlaceAgain_endsTheWaitAndBringsTheMapBack() {
        showOpenPanel()
        loadFirstPlace()
        openShownPlace()
        // Each to another place: a stop where the map was before the opening would not wait at all.
        repeat(2) {
            swipeMap(down = SWIPE / 4 * (it + 1))
            openShownPlace()
        }
        passTime(LONG_MILLIS)
        assertEquals("a stop loaded after the place was opened again", 1, loaded.size)

        assertNear(home, startOfSwipe())
        passTime(LONG_MILLIS)
        awaitThat { loaded.size == 2 }
        assertNear(checkNotNull(composeRule.activity.mapCenter()), loaded[1])
    }

    /** The user opens it, for example in the list of places; the map then flies there. */
    private fun openShownPlace() {
        composeRule.runOnUiThread { loads.placeOpened() }
        awaitThat {
            val center = composeRule.activity.mapCenter()
            center != null && forecastMapDistanceMeters(home, center) < LANDED_METERS
        }
        assertEquals(null, timerText())
    }

    /** Swipes the map and returns where it stood when the finger came down: its own listeners tell that later. */
    private fun startOfSwipe(): ForecastMapLocation {
        awaitThat { composeRule.activity.mapCenter() != null }
        val start = AtomicReference<ForecastMapLocation>()
        composeRule.runOnUiThread {
            val view = checkNotNull(composeRule.activity.findMapView())
            view.getMapAsync { map ->
                view.setOnTouchListener { _, event ->
                    val center = map.cameraPosition.target
                    if (event.actionMasked == MotionEvent.ACTION_DOWN && center != null) {
                        start.compareAndSet(null, ForecastMapLocation(center.latitude, center.longitude))
                    }
                    false
                }
            }
        }
        swipeMap()
        return checkNotNull(start.get()) { "no finger came down on the map" }
    }

    private fun assertNear(expected: ForecastMapLocation, actual: ForecastMapLocation) {
        val distance = forecastMapDistanceMeters(expected, actual)
        assertTrue("$actual is $distance m from $expected", distance < LANDED_METERS)
    }

    /** Drags the handle of the panel as far as it goes. */
    private fun dragPanel(down: Boolean) {
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).performTouchInput {
            down(Offset(centerX, HANDLE_MIDDLE.toPx()))
            val step = PANEL_DRAG.toPx() / DRAG_STEPS * if (down) 1 else -1
            repeat(DRAG_STEPS) { moveBy(Offset(0f, step)) }
            up()
        }
    }

    @Test
    fun aTouchOnTheTimer_movesTheMap() {
        showOpenPanel()
        loadFirstPlace()
        swipeMap()
        awaitThat { timerText() != null }
        val before = stops.get()

        // Down: a swipe to the side so near the edge can be the back gesture of the system.
        swipe(MapTestTags.FORECAST_TIMER, fromX = 0.5f, fromY = 0.5f, down = SWIPE)
        awaitThat { stops.get() > before }
    }

    @Test
    fun theTimerOfTheMapPane_standsOnTheAttributionAndOnAnOpenCard() {
        var hasCard by mutableStateOf(false)
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapChrome(
                    mapLayer = MapLayerPreference.OPENFREEMAP,
                    bearing = 0.0,
                    onFavoritesClick = {},
                    onSettingsClick = {},
                    onNearMeClick = {},
                    onResetNorthClick = {},
                    onMapLayerSelected = {},
                    card = { if (hasCard) Box(Modifier.fillMaxWidth().height(CARD_HEIGHT).testTag(CARD)) },
                    timer = { Box(Modifier.size(TIMER_SIZE).testTag(MapTestTags.FORECAST_TIMER)) },
                    attribution = { Box(Modifier.fillMaxWidth().height(ATTRIBUTION_HEIGHT).testTag(ATTRIBUTION)) },
                )
            }
        }
        assertStandsOn(ATTRIBUTION)
        hasCard = true
        composeRule.waitForIdle()
        assertStandsOn(CARD)
    }

    private fun assertStandsOn(tag: String) {
        val timer = composeRule.onNodeWithTag(MapTestTags.FORECAST_TIMER).getBoundsInRoot()
        val below = composeRule.onNodeWithTag(tag).getBoundsInRoot()
        assertEquals(EDGE.value, timer.left.value, 1f)
        assertEquals(GAP.value, (below.top - timer.bottom).value, 1f)
    }

    private fun showOpenPanel() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                if (isShown) {
                    ForecastMapPanel(
                        currentPlace = PreviewData.savedPlace,
                        favoritePlaces = emptyList(),
                        loader = rememberRestingMapLoader(loads) { loaded += it },
                        initiallyExpanded = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        composeRule.waitUntil(TIMEOUT_MILLIS) { panelHeight() > OPEN_HEIGHT }
        // The rule would run its clock until the timer is gone, before anything can look at it.
        composeRule.mainClock.autoAdvance = false
    }

    private fun loadFirstPlace() {
        swipeMap()
        passTime(REST_MILLIS)
        awaitThat { loaded.size == 1 }
    }

    /** Moves the map until it tells a new place: it takes no input before its style is there. */
    private fun swipeMap(down: Dp = 0.dp) {
        val before = stops.get()
        val end = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (stops.get() == before && System.currentTimeMillis() < end) {
            swipe(ForecastTestTags.MAP_PANEL_SURFACE, fromX = 0.7f, fromY = 0.6f, right = -SWIPE, down = down)
            val next = System.currentTimeMillis() + RETRY_MILLIS
            awaitThat { stops.get() > before || System.currentTimeMillis() > next }
        }
        assertTrue("the map did not move", stops.get() > before)
    }

    /** Draws frame after frame, for the map needs real time. */
    private fun awaitThat(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (!condition()) {
            assertTrue("nothing happened within $TIMEOUT_MILLIS ms", System.currentTimeMillis() < end)
            composeRule.mainClock.advanceTimeByFrame()
            Thread.sleep(FRAME_MILLIS)
        }
    }

    /** A real touch, for the map does not follow the ones of the test rule. */
    private fun swipe(tag: String, fromX: Float, fromY: Float, right: Dp = 0.dp, down: Dp = 0.dp) {
        val node = composeRule.onNodeWithTag(tag).fetchSemanticsNode()
        val x = (node.positionOnScreen.x + node.size.width * fromX).toInt()
        val y = (node.positionOnScreen.y + node.size.height * fromY).toInt()
        with(composeRule.density) {
            ShellInput.steadySwipe(composeRule.activity, x, y, x + right.roundToPx(), y + down.roundToPx())
        }
    }

    /** Moves the clock and gives a load that is due the time to start. */
    private fun passTime(millis: Long) {
        clock.addAndGet(millis)
        composeRule.mainClock.advanceTimeBy(LONG_MILLIS)
        composeRule.waitForIdle()
    }

    private fun panelHeight() =
        composeRule.onNodeWithTag(ForecastTestTags.MAP_PANEL_SURFACE).getBoundsInRoot().run { bottom - top }

    private fun timerText(): String? = composeRule.onNodeWithTag(MapTestTags.FORECAST_TIMER)
        .fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()

    private fun seconds(count: Int) = composeRule.activity.resources
        .getQuantityString(R.plurals.forecast_map_updates_in_seconds, count, count)

    private companion object {
        const val FIRST_MILLIS = 1_000L
        const val REST_MILLIS = 1_000L
        const val PAUSE_MILLIS = 2_000L
        const val LONG_MILLIS = 15_000L
        const val TIMEOUT_MILLIS = 20_000L
        const val RETRY_MILLIS = 3_000L
        const val FRAME_MILLIS = 16L
        const val DRAG_STEPS = 10
        const val LANDED_METERS = 1.0
        val home = PreviewData.savedPlace.run { ForecastMapLocation(latitude, longitude) }
        val PANEL_DRAG = 400.dp
        const val CARD = "card"
        const val ATTRIBUTION = "attribution"
        val SWIPE = 80.dp
        val HANDLE_MIDDLE = 12.dp
        val OPEN_HEIGHT = 120.dp
        val CLOSED_HEIGHT = 30.dp
        val EDGE = 12.dp
        val GAP = 8.dp
        val TIMER_SIZE = 36.dp
        val CARD_HEIGHT = 120.dp
        val ATTRIBUTION_HEIGHT = 40.dp
    }
}
