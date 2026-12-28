package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The search of the map: the bar, the field, what each source and state shows, a row tap and Back. */
@RunWith(AndroidJUnit4::class)
class MapSearchTest {
    /** The v2 rule, for the location provider resumes from its own thread, see [MapLocationPermissionTest]. */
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
        openAndType(FakePlaceSearch.OFFLINE)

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
        openAndType(FakePlaceSearch.FAILING)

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

    private fun openAndType(text: String) {
        setMap()
        composeRule.onNodeWithTag(MapSearchTestTags.BAR).performClick()
        composeRule.onNodeWithTag(MapSearchTestTags.FIELD).performTextReplacement(text)
        composeRule.waitForIdle()
    }

    private fun setMap() {
        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = uiState.value,
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onDismissSelection = { uiState.value = uiState.value.copy(selectedPlace = null) },
                    onSaveCameraPosition = { _, _, _ -> },
                    places = MapPlacesState(
                        placeSearch = FakePlaceSearch,
                        onPlaceSelected = { row ->
                            shown = row
                            val point = SavedPlace.fromCoordinates(row.location.latitude, row.location.longitude)
                            uiState.value = uiState.value.copy(selectedPlace = point.copy(name = row.title))
                        },
                    ),
                )
            }
        }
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

    private companion object {
        val BRAUNECK_CAMERA = MapCameraData(latitude = 47.665, longitude = 11.53, zoom = 12.0)
        const val TIMEOUT_MILLIS = 5_000L
        const val NOTHING = "zzz"
    }
}

/** Answers each text at once, as the real search would for its sources. */
internal object FakePlaceSearch : PlaceSearch {
    const val OFFLINE = "brauneck"
    const val FAILING = "braunsee"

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
