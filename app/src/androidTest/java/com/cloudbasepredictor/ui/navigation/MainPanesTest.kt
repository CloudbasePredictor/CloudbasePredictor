package com.cloudbasepredictor.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.ui.panes.PaneTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The map and the forecast beside each other, with stand-ins for the two screens. */
@RunWith(AndroidJUnit4::class)
class MainPanesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val storage = InMemoryKeyValueStorage()
    private var preferences by mutableStateOf(PanePreferences(storage))
    private var window by mutableStateOf(TabletInLandscape)
    private var createdMaps = 0
    private var createdForecasts = 0

    @Test
    fun wideWindow_opensForecastBesideMap() {
        show()
        composeRule.onNodeWithTag(MAP).assertIsDisplayed()
        composeRule.onAllNodesWithTag(FORECAST).assertCountEquals(0)

        openForecast()

        assertBeside()
        assertEquals("The map must not be built again", 1, createdMaps)
    }

    @Test
    fun forecastWithoutPlace_closesForTheMap_andComesBack() {
        show()
        val hint = composeRule.activity.getString(R.string.forecast_choose_location)
        composeRule.onNodeWithText(hint).assertIsDisplayed()
        val beside = bounds(MAP)

        composeRule.onNodeWithTag(ForecastTestTags.CLOSE_BUTTON).performClick()

        composeRule.onNodeWithText(hint).assertDoesNotExist()
        composeRule.onNodeWithTag(CLOSE_MAP).assertDoesNotExist()
        assertTrue("$beside -> ${bounds(MAP)}", bounds(MAP).width > beside.width * 2)
        clickRail(MainNavigationItem.FORECAST)
        composeRule.onNodeWithText(hint).assertIsDisplayed()
        openForecast()
        assertBeside()
    }

    @Test
    fun border_isDraggedOnceForEachArrangement_andRemembered() {
        show()
        openForecast()
        val before = bounds(MAP)

        composeRule.onNodeWithTag(PaneTestTags.BORDER).performTouchInput {
            down(center)
            repeat(DRAG_STEPS) { moveBy(Offset(-20.dp.toPx(), 0f)) }
            up()
        }
        composeRule.waitForIdle()

        val dragged = bounds(MAP)
        assertTrue("$before -> $dragged", dragged.left < before.left - 60.dp)
        assertEquals("The forecast must not be built again", 1, createdForecasts)

        window = TabletInPortrait
        composeRule.waitForIdle()
        assertTrue(bounds(FORECAST).bottom <= bounds(MAP).top)
        window = TabletInLandscape
        preferences = PanePreferences(storage)
        composeRule.waitForIdle()
        assertEquals(dragged.left.value, bounds(MAP).left.value, 1f)
    }

    /** The forecast is the page and the map a panel beside it: one item in the rail, one close button. */
    @Test
    fun forecastIsThePage_andOnlyTheMapCloses() {
        show()
        openForecast()
        assertThePage(MainNavigationItem.FORECAST)
        composeRule.onAllNodesWithTag(CLOSE_FORECAST).assertCountEquals(0)
        composeRule.onNodeWithTag(CLOSE_MAP).assertIsDisplayed()

        // The map is already there: the rail leaves it as it is.
        clickRail(MainNavigationItem.MAP)
        assertBeside()
        assertThePage(MainNavigationItem.FORECAST)

        composeRule.onNodeWithTag(CLOSE_MAP).performClick()
        composeRule.onAllNodesWithTag(MAP).assertCountEquals(0)
        composeRule.onAllNodesWithTag(CLOSE_FORECAST).assertCountEquals(0)
        assertThePage(MainNavigationItem.FORECAST)
        clickRail(MainNavigationItem.MAP)
        assertBeside()

        openForecast(OTHER)
        assertBeside()
        composeRule.onNodeWithText(OTHER).assertIsDisplayed()
        assertThePage(MainNavigationItem.FORECAST)
    }

    /** Without a place the map is the page; the prompt beside it closes, the map does not. */
    @Test
    fun mapIsThePage_besideAForecastWithoutPlace() {
        show()
        assertThePage(MainNavigationItem.MAP)
        composeRule.onAllNodesWithTag(CLOSE_MAP).assertCountEquals(0)
        composeRule.onNodeWithTag(ForecastTestTags.CLOSE_BUTTON).assertIsDisplayed()
    }

    /** A forecast left closed, as by an earlier version of the app, comes back with Back before Back leaves it. */
    @Test
    fun back_bringsAClosedForecastBack() {
        show()
        openForecast()
        composeRule.runOnUiThread { preferences.isForecastOpen = false }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag(FORECAST).assertCountEquals(0)

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

        assertBeside()
        composeRule.onNodeWithText(PLACE).assertIsDisplayed()
    }

    @Test
    fun rotation_keepsScreens_andMapClosedOnPhones() {
        window = PhoneInPortrait
        show()
        openForecast()
        composeRule.onAllNodesWithTag(MAP).assertCountEquals(0)
        composeRule.onAllNodesWithTag(rail(MainNavigationItem.MAP)).assertCountEquals(0)

        window = PhoneInLandscape
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FORECAST).assertIsDisplayed()
        composeRule.onAllNodesWithTag(MAP).assertCountEquals(0)
        clickRail(MainNavigationItem.MAP)
        assertBeside()

        window = PhoneInPortrait
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(FORECAST).assertIsDisplayed()
        composeRule.onAllNodesWithTag(MAP).assertCountEquals(0)
        window = PhoneInLandscape
        composeRule.waitForIdle()
        assertBeside()
        assertEquals("The forecast must not be built again", 1, createdForecasts)
    }

    @Test
    fun narrowWindow_keepsMap_whenForecastWasClosed() {
        show()
        openForecast()
        // Closed beside the map before a restart: the forecast has no close button of its own now.
        composeRule.runOnUiThread { preferences.isForecastOpen = false }

        window = PhoneInPortrait

        composeRule.waitForIdle()
        composeRule.onNodeWithTag(MAP).assertIsDisplayed()
        composeRule.onAllNodesWithTag(FORECAST).assertCountEquals(0)
    }

    @Test
    fun movedPlace_andPanes_surviveRestart() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Content() }
        openForecast()
        openForecast(OTHER)
        composeRule.onNodeWithText(OTHER).assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()

        assertBeside()
        composeRule.onNodeWithText(OTHER).assertIsDisplayed()
    }

    private fun show() = composeRule.setContent { Content() }

    @Composable
    private fun Content() {
        val pixels = LocalDensity.current.density
        val container = composeRule.activity.resources.displayMetrics
        // The whole window must fit on the screen of the device, so it gets a smaller density.
        val scale = minOf(
            container.widthPixels / window.width.value,
            container.heightPixels / window.height.value,
            pixels,
        ) * SCREEN_PART
        val density = Density(scale, fontScale = 1f)
        val size = with(density) { IntSize(window.width.roundToPx(), window.height.roundToPx()) }
        val windowInfo = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize = size
        }
        CompositionLocalProvider(LocalDensity provides density, LocalWindowInfo provides windowInfo) {
            CloudbasePredictorTheme {
                CloudbaseNavGraph(
                    navController = rememberNavController(),
                    modifier = Modifier.wrapContentSize(Alignment.TopStart).requiredSize(window),
                    panePreferences = preferences,
                    mapDestination = { TestMap(it) },
                    forecastDestination = { TestForecast(it) },
                    favoritesDialogs = {},
                )
            }
        }
    }

    @Composable
    private fun TestMap(state: MapDestinationState) {
        remember { createdMaps++ }
        Box(Modifier.fillMaxSize().testTag(MAP)) {
            Column {
                listOf(PLACE, OTHER).forEach { name ->
                    Button(onClick = { state.onOpenForecast(place(name)) }, Modifier.testTag("open $name")) {
                        Text("+")
                    }
                }
                state.pane?.onClose?.let { Button(onClick = it, Modifier.testTag(CLOSE_MAP)) { Text("x") } }
            }
        }
    }

    @Composable
    private fun TestForecast(state: ForecastDestinationState) {
        remember { createdForecasts++ }
        Box(Modifier.fillMaxSize().testTag(FORECAST)) {
            Column {
                Text(state.placeLocation.name.orEmpty())
                state.onClose?.let { Button(onClick = it, Modifier.testTag(CLOSE_FORECAST)) { Text("x") } }
            }
        }
    }

    private fun openForecast(name: String = PLACE) {
        composeRule.onNodeWithTag("open $name").performClick()
        composeRule.waitForIdle()
    }

    private fun clickRail(item: MainNavigationItem) {
        composeRule.onNodeWithTag(rail(item)).performClick()
        composeRule.waitForIdle()
    }

    private fun rail(item: MainNavigationItem) = item.testTag

    private fun assertBeside() {
        composeRule.waitForIdle()
        val forecast = bounds(FORECAST)
        val map = bounds(MAP)
        assertTrue("$forecast $map", forecast.right <= map.left && forecast.width > map.width)
        assertEquals(forecast.height.value, map.height.value, 1f)
    }

    private fun assertThePage(item: MainNavigationItem) {
        composeRule.waitForIdle()
        MainNavigationItem.entries.forEach { other ->
            val node = composeRule.onNodeWithTag(rail(other))
            if (other == item) node.assertIsSelected() else node.assertIsNotSelected()
        }
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun place(name: String) =
        PlaceLocation(latitude = if (name == PLACE) 47.66 else 47.8, longitude = 11.52, name = name)

    private companion object {
        const val MAP = "test_map"
        const val FORECAST = "test_forecast"
        const val CLOSE_MAP = "test_close_map"
        const val CLOSE_FORECAST = "test_close_forecast"
        const val PLACE = "Brauneck"
        const val OTHER = "Wallberg"
        const val DRAG_STEPS = 8
        const val SCREEN_PART = 0.95f
        val TabletInLandscape = DpSize(1280.dp, 800.dp)
        val TabletInPortrait = DpSize(800.dp, 1280.dp)
        val PhoneInPortrait = DpSize(360.dp, 740.dp)
        val PhoneInLandscape = DpSize(740.dp, 360.dp)
    }
}
