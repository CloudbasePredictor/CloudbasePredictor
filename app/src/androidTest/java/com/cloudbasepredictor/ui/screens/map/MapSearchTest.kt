package com.cloudbasepredictor.ui.screens.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.platform.ViewRootForTest
import android.graphics.Rect
import android.util.Log
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import org.junit.Assert.assertTrue
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.search.TownSearchStatus
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The search of the map: the bar, the field, what each source and state shows, a row tap and Back. */
class MapSearchTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiState = mutableStateOf(MapUiState(initialCamera = BRAUNECK_CAMERA))
    private var shown: PlaceSheetRow? = null

    @Test
    fun theBar_opensAFocusedField_andTheEmptyFieldSaysWhatItSearches() {
        setMap()

        composeRule.onNodeWithTag(MapSearchTestTags.BAR).assertIsDisplayed().performClick()

        composeRule.onNodeWithTag(MapSearchTestTags.FIELD).assertIsFocused()
        composeRule.onNode(inSearch(string(R.string.map_search_hint))).assertIsDisplayed()
    }

    @Test
    fun twoCharacters_searchUntilTheTownsAnswer() {
        openAndType("br")

        composeRule.onNode(inSearch(string(R.string.map_search_searching))).assertIsDisplayed()
    }

    @Test
    fun results_showEverySource_aTapShowsTheCard_andBackReopensTheSearch_closesIt_thenEmptiesTheBar() {
        openAndType(PlacesSheetPreviewData.searchText)

        listOf("Brauneck", "Brauneck SW", "Brauneck Nord", "Braunsried").forEach { name ->
            composeRule.onNode(inSearch(name)).assertExists()
        }
        composeRule.onNode(inSearch("Braunsried")).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapSearchTestTags.SEARCH) }
        assertEquals("Braunsried", shown?.location?.name)
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD).assertIsDisplayed()

        back()
        composeRule.waitUntil(TIMEOUT_MILLIS) { exists(MapSearchTestTags.SEARCH) }
        composeRule.onNode(inSearch("Braunsried")).assertExists()

        back()
        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapSearchTestTags.SEARCH) }
        composeRule.onNode(inBar(PlacesSheetPreviewData.searchText)).assertIsDisplayed()

        back()
        composeRule.onNode(inBar(string(R.string.map_search_placeholder))).assertIsDisplayed()
    }

    @Test
    fun offline_keepsTheLaunchSites_andSaysThatTownsNeedTheNetwork() {
        openAndType(OFFLINE)

        composeRule.onNodeWithTag(MapSearchTestTags.TOWNS_NOTICE).assertIsDisplayed()
        composeRule.onNode(inSearch(string(R.string.map_search_towns_offline))).assertIsDisplayed()
        composeRule.onNode(inSearch("Brauneck SW")).assertIsDisplayed()
    }

    @Test
    fun noResults_sayNothingWasFound() {
        openAndType(NOTHING)

        composeRule.onNode(inSearch(composeRule.activity.getString(R.string.map_search_nothing_found, NOTHING)))
            .assertIsDisplayed()
    }

    @Test
    fun aGeocodingError_saysThatTownsFailed() {
        openAndType(FAILING)

        composeRule.onNode(inSearch(string(R.string.map_search_towns_failed))).assertIsDisplayed()
    }

    @Test
    fun clear_emptiesTheField_andClose_closesTheSearch() {
        openAndType(PlacesSheetPreviewData.searchText)

        composeRule.onNode(hasContentDescription(string(R.string.cd_map_search_clear)) and inSearchPanel())
            .performClick()
        composeRule.onNode(inSearch(string(R.string.map_search_hint))).assertIsDisplayed()

        composeRule.onNode(hasContentDescription(string(R.string.cd_map_search_close)) and inSearchPanel())
            .performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapSearchTestTags.SEARCH) }
    }

    @Test
    fun inTheLowestPaneUnderTheForecast_theSearchTakesTheWindow_andShowsSeveralRowsAboveTheKeyboard() {
        setMap(stackedPaneHeight = LOWEST_STACKED_PANE)
        composeRule.onNodeWithTag(MapSearchTestTags.BAR).performClick()
        composeRule.onNodeWithTag(MapSearchTestTags.FIELD).performTextReplacement(PlacesSheetPreviewData.searchText)
        val keyboard = showKeyboard()

        val panel = composeRule.onNodeWithTag(MapSearchTestTags.SEARCH).getUnclippedBoundsInRoot()
        val panelHeight = panel.bottom - panel.top
        // Over the window it is well taller than the pane, also with the keyboard up.
        assertTrue("the search is $panelHeight high", panelHeight > LOWEST_STACKED_PANE * 1.5f)
        val rows = listOf("Brauneck", "Brauneck SW", "Brauneck Nord")
        rows.forEach { name -> composeRule.onNode(inSearch(name)).assertIsDisplayed() }
        val lowest = composeRule.onNode(inSearch(rows.last())).fetchSemanticsNode().boundsInWindow.bottom
        Log.i(TAG, "The soft keyboard starts at $keyboard px; the last row ends at $lowest px")
        assertTrue("the last row ends at $lowest px, under the keyboard at $keyboard px", lowest <= keyboard + 1)
    }

    /**
     * Asks for the soft keyboard and waits for it: the top of the keyboard in the window of the search, in pixels of
     * that window. Fails when no keyboard comes, as the emulators of the checks have a soft keyboard.
     */
    private fun showKeyboard(): Float {
        val view = requireNotNull(
            (composeRule.onNodeWithTag(MapSearchTestTags.FIELD).fetchSemanticsNode().root as? ViewRootForTest)?.view,
        )
        composeRule.runOnUiThread {
            ViewCompat.getWindowInsetsController(view)?.show(WindowInsetsCompat.Type.ime())
            view.context.getSystemService(InputMethodManager::class.java).showSoftInput(view, 0)
        }
        var top: Float? = null
        runCatching {
            composeRule.waitUntil(KEYBOARD_TIMEOUT_MILLIS) {
                top = keyboardTop(view)
                top != null
            }
        }
        composeRule.waitForIdle()
        return checkNotNull(keyboardTop(view) ?: top) { "No soft keyboard showed in $KEYBOARD_TIMEOUT_MILLIS ms" }
    }

    /**
     * The top of the keyboard in the window of [view], or null while none shows. From Android 11 the keyboard is an
     * inset of the window; below, a window that resizes for it ends where it starts, which the visible frame tells.
     */
    private fun keyboardTop(view: View): Float? {
        val root = view.rootView
        val ime = ViewCompat.getRootWindowInsets(view)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        if (ime > 0) return (root.height - ime).toFloat()
        val frame = Rect().also(view::getWindowVisibleDisplayFrame)
        val screenHeight = view.resources.displayMetrics.heightPixels
        val covered = screenHeight - frame.bottom
        val origin = IntArray(2).also(root::getLocationOnScreen)
        val minimum = KEYBOARD_MINIMUM_HEIGHT.value * view.resources.displayMetrics.density
        return if (covered >= minimum) (frame.bottom - origin[1]).toFloat() else null
    }

    private fun openAndType(text: String) {
        setMap()
        composeRule.onNodeWithTag(MapSearchTestTags.BAR).performClick()
        composeRule.onNodeWithTag(MapSearchTestTags.FIELD).performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun setMap(stackedPaneHeight: Dp? = null) {
        composeRule.setContent {
            CloudbasePredictorTheme {
                if (stackedPaneHeight == null) Map(pane = null) else StackedUnderAForecast(stackedPaneHeight)
            }
        }
    }

    /** The map in the pane under the forecast, as on a tablet held upright. */
    @Composable
    private fun StackedUnderAForecast(height: Dp) {
        val loads = remember { ForecastMapLoads() }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth().weight(1f))
            Box(Modifier.fillMaxWidth().height(height)) {
                Map(
                    pane = MapPane(
                        place = null,
                        isForecastOpen = true,
                        isBelowForecast = true,
                        onClose = {},
                        loader = rememberRestingMapLoader(loads, onLoad = {}),
                        loads = loads,
                    ),
                )
            }
        }
    }

    @Composable
    private fun Map(pane: MapPane?) {
                MapScreen(
                    uiState = uiState.value,
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onDismissSelection = { uiState.value = uiState.value.copy(selectedPlace = null) },
                    onSaveCameraPosition = { _, _, _ -> },
                    places = MapPlacesState(
                        placeSearch = FakeSearch,
                        onPlaceSelected = { row ->
                            shown = row
                            val point = SavedPlace.fromCoordinates(row.location.latitude, row.location.longitude)
                            uiState.value = uiState.value.copy(selectedPlace = point.copy(name = row.title))
                        },
                    ),
                    pane = pane,
                )
    }

    private fun inSearch(text: String) = hasText(text) and inSearchPanel()

    private fun inSearchPanel() = hasAnyAncestor(hasTestTag(MapSearchTestTags.SEARCH))

    /** The bar merges its text into itself. */
    private fun inBar(text: String) = hasText(text) and hasTestTag(MapSearchTestTags.BAR)

    private fun string(id: Int) = composeRule.activity.getString(id)

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun back() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    /** Answers each text at once, as the real search would for its sources. */
    private object FakeSearch : PlaceSearch {
        override fun results(queries: Flow<String>, origin: () -> SearchOrigin?): Flow<PlaceSearchState> =
            queries.map { text ->
                val preview = PlacesSheetPreviewData.searchResults
                when (text) {
                    PlacesSheetPreviewData.searchText -> preview
                    OFFLINE -> PlaceSearchState(text, listOf(preview.results[1]), TownSearchStatus.OFFLINE)
                    FAILING -> PlaceSearchState(text, emptyList(), TownSearchStatus.ERROR)
                    "br" -> PlaceSearchState(text, emptyList(), TownSearchStatus.LOADING)
                    else -> PlaceSearchState(text, emptyList(), TownSearchStatus.READY)
                }
            }
    }

    private companion object {
        val BRAUNECK_CAMERA = MapCameraData(latitude = 47.665, longitude = 11.53, zoom = 12.0)
        const val TIMEOUT_MILLIS = 5_000L
        const val KEYBOARD_TIMEOUT_MILLIS = 10_000L

        /** Less than any soft keyboard, more than the navigation bar. */
        val KEYBOARD_MINIMUM_HEIGHT = 120.dp
        val LOWEST_STACKED_PANE = 200.dp
        const val TAG = "MapSearchTest"
        const val OFFLINE = "brauneck"
        const val FAILING = "braunsee"
        const val NOTHING = "zzz"
    }
}
