package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlacesLoadBudget
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.FavoritesPlacesEffects
import com.cloudbasepredictor.ui.places.FavoritesPlacesState
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.PlacesSheetTestTags
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The Recent and Launch sites sheets of the map and the favorites sheet. */
class MapPlacesSheetsTest {
    /** The v2 rule, for the location provider resumes from its own thread, see [MapLocationPermissionTest]. */
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiState = mutableStateOf(MapUiState(initialCamera = BRAUNECK_CAMERA))

    @Test
    fun recentRow_showsItsCard_andBackOpensTheSheetAgain() {
        var shown: PlaceSheetRow? = null
        setMap(
            MapPlacesState(
                recentPlaces = PlacesSheetPreviewData.recentPlaces,
                onPlaceSelected = { row ->
                    shown = row
                    uiState.value = uiState.value.copy(
                        selectedPlace = SavedPlace.fromCoordinates(row.location.latitude, row.location.longitude),
                    )
                },
            ),
        )

        composeRule.onNodeWithTag(MapTestTags.RECENT_CHIP).performClick()
        composeRule.onNode(hasText("Brauneck SW") and hasAnyAncestor(hasTestTag(MapTestTags.RECENT_SHEET)))
            .performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapTestTags.RECENT_SHEET) }
        assertEquals("Brauneck SW", shown?.location?.name)
        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD).assertIsDisplayed()

        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

        composeRule.waitUntil(TIMEOUT_MILLIS) { exists(MapTestTags.RECENT_SHEET) }
        composeRule.waitUntil(TIMEOUT_MILLIS) { uiState.value.selectedPlace == null }
    }

    @Test
    fun anotherPlaceTappedOnTheMap_backNoLongerReopensTheSheet() {
        var tapped = 0
        // Registered first, so it gets only a Back that the screen leaves: the activity stays for the check.
        var leftToTheActivity = false
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.addCallback(
                object : OnBackPressedCallback(true) {
                    override fun handleOnBackPressed() {
                        leftToTheActivity = true
                    }
                },
            )
        }
        setMap(
            MapPlacesState(
                recentPlaces = PlacesSheetPreviewData.recentPlaces,
                onPlaceSelected = { row ->
                    uiState.value = uiState.value.copy(
                        selectedPlace = SavedPlace.fromCoordinates(row.location.latitude, row.location.longitude),
                    )
                },
            ),
            onMapTapped = { latitude, longitude ->
                tapped++
                uiState.value = uiState.value.copy(selectedPlace = SavedPlace.fromCoordinates(latitude, longitude))
            },
        )
        composeRule.onNodeWithTag(MapTestTags.RECENT_CHIP).performClick()
        composeRule.onNode(hasText("Brauneck SW") and hasAnyAncestor(hasTestTag(MapTestTags.RECENT_SHEET)))
            .performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapTestTags.RECENT_SHEET) }

        // A point in the upper part of the map, away from the chips and the card.
        composeRule.onRoot().performTouchInput { click(Offset(centerX, height * 0.35f)) }
        composeRule.waitUntil(TIMEOUT_MILLIS) { tapped > 0 }
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()

        assertFalse(exists(MapTestTags.RECENT_SHEET))
        // The selection closes, or Back leaves the screen; either way it does not bring the sheet back.
        assertTrue(leftToTheActivity || uiState.value.selectedPlace == null)
    }

    @Test
    fun recentClear_emptiesTheList() {
        var cleared = false
        setMap(MapPlacesState(recentPlaces = PlacesSheetPreviewData.recentPlaces, onClearRecent = { cleared = true }))

        composeRule.onNodeWithTag(MapTestTags.RECENT_CHIP).performClick()
        composeRule.onNodeWithTag(PlacesSheetTestTags.CLEAR).performClick()

        assertTrue(cleared)
    }

    @Test
    fun launchSites_sayThatTheyDidNotLoad_andRetryLoadsThem() {
        var attempts = 0
        setMap(
            MapPlacesState(
                loadLaunchSites = {
                    attempts++
                    if (attempts == 1) error("offline")
                    PlacesSheetPreviewData.launchSites
                },
            ),
        )

        composeRule.onNodeWithTag(MapTestTags.LAUNCH_SITES_CHIP).performClick()
        composeRule.waitUntil(TIMEOUT_MILLIS) { exists(PlacesSheetTestTags.RETRY) }
        composeRule.onNodeWithText(composeRule.activity.getString(R.string.places_launch_sites_failed))
            .assertIsDisplayed()

        composeRule.onNodeWithTag(PlacesSheetTestTags.RETRY).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodesWithText("Brauneck Nord").fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(exists(PlacesSheetTestTags.RETRY))
    }

    @Test
    fun launchSites_areLoadedAroundTheMapCenter_andTheStarAddsTheNearest() {
        var requested: LaunchSiteBounds? = null
        var added: PlaceLocation? = null
        setMap(
            MapPlacesState(
                loadLaunchSites = { bounds ->
                    requested = bounds
                    PlacesSheetPreviewData.launchSites
                },
                onAddFavorite = { added = it },
            ),
        )

        composeRule.onNodeWithTag(MapTestTags.LAUNCH_SITES_CHIP).performClick()

        composeRule.onNodeWithTag(MapTestTags.LAUNCH_SITES_SHEET).assertIsDisplayed()
        composeRule.waitUntil(TIMEOUT_MILLIS) { requested != null }
        val bounds = requireNotNull(requested)
        assertEquals(BRAUNECK_CAMERA.latitude, (bounds.north + bounds.south) / 2, COORDINATE_TOLERANCE)
        composeRule.waitUntil(TIMEOUT_MILLIS) {
            composeRule.onAllNodesWithText("Brauneck Nord").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Brauneck Nord").assertIsDisplayed()
        // The nearest comes first.
        composeRule.onAllNodesWithTag(PlacesSheetTestTags.STAR).onFirst().performClick()
        assertEquals("Brauneck Nord", added?.name)
    }

    @Test
    fun launchSitesChip_isHiddenWithoutLaunchSites() {
        uiState.value = uiState.value.copy(showLaunchSites = false)
        setMap(MapPlacesState())

        composeRule.onNodeWithTag(MapTestTags.RECENT_CHIP).assertIsDisplayed()
        composeRule.onNodeWithTag(MapTestTags.LAUNCH_SITES_CHIP).assertDoesNotExist()
    }

    @Test
    fun favorites_showTheListOfPlaces_andANameOpensItsForecast() {
        val far = SavedPlace("far", "Far hill", 48.5, 11.53, isFavorite = true)
        val near = SavedPlace("near", "Near hill", 47.67, 11.53, isFavorite = true)
        var opened: SavedPlace? = null
        composeRule.setContent {
            CloudbasePredictorTheme {
                FavoritesDialogs(
                    state = FavoritesDialogsState(isListOpen = true),
                    favorites = listOf(far, near),
                    opensAtStart = false,
                    onPlaceClick = { opened = it },
                    onManualFavoriteSave = {},
                )
            }
        }
        val inSheet = hasAnyAncestor(hasTestTag(MapTestTags.FAVORITES_DIALOG))
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
        // Without a place on screen the favorites stand by name.
        composeRule.onNode(hasText("Far hill") and inSheet).assertIsDisplayed()

        composeRule.onNode(hasText("Near hill") and inSheet).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { opened == near }
        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapTestTags.FAVORITES_DIALOG) }
    }

    @Test
    fun favorites_aDayOpensTheForecastOnThatDay() {
        val hill = PlacesOverviewPreviewData.brauneck
        val day = PlacesOverviewPreviewData.dayChips[2].date
        var opened: Pair<SavedPlace, String>? = null
        composeRule.setContent {
            val state = remember { FavoritesPlacesState(SavedForecasts) { PlacesOverviewPreviewData.nowMillis } }
            FavoritesPlacesEffects(state, listOf(hill), ForecastModel.ICON_SEAMLESS, isVisible = true)
            CloudbasePredictorTheme {
                FavoritesDialogs(
                    state = FavoritesDialogsState(isListOpen = true),
                    favorites = listOf(hill),
                    opensAtStart = false,
                    onPlaceClick = {},
                    onManualFavoriteSave = {},
                    onPlaceDayClick = { place, date -> opened = place to date },
                    places = FavoritesPlacesContent(
                        state = state,
                        model = ForecastModel.ICON_SEAMLESS,
                        days = PlacesOverviewPreviewData.dayChips,
                        units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
                        nowMillis = PlacesOverviewPreviewData.nowMillis,
                        onLoad = {},
                    ),
                )
            }
        }
        val cell = "${ForecastTestTags.PLACES_CELL_PREFIX}${hill.id}:$day"
        composeRule.waitUntil(TIMEOUT_MILLIS) { exists(cell) }

        composeRule.onNodeWithTag(cell).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { opened == hill to day }
        composeRule.waitUntil(TIMEOUT_MILLIS) { !exists(MapTestTags.FAVORITES_DIALOG) }
    }

    @Test
    fun favorites_withTheDeviceKnown_measureFromItAndSortByThatDistance() {
        val activity = composeRule.activity
        // By name Annecy comes first; from Bassano's take-off it is the farther one.
        val annecy = SavedPlace("annecy", "Annecy", 45.8130, 6.2470, isFavorite = true)
        val bassano = SavedPlace("bassano", "Bassano", 45.8040, 11.7660, isFavorite = true)
        val device = mutableStateOf<PlaceLocation?>(null)
        composeRule.setContent {
            CloudbasePredictorTheme {
                FavoritesDialogs(
                    state = FavoritesDialogsState(isListOpen = true),
                    favorites = listOf(bassano, annecy),
                    opensAtStart = false,
                    onPlaceClick = {},
                    onManualFavoriteSave = {},
                    places = previewFavoritesPlacesContent().copyWithDevice(device.value),
                )
            }
        }
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_SORT_BY_DISTANCE).assertDoesNotExist()

        device.value = PlaceLocation(latitude = 45.80, longitude = 11.75)
        composeRule.waitUntil(TIMEOUT_MILLIS) { exists(ForecastTestTags.PLACES_SORT_BY_DISTANCE) }
        assertTrue(top(annecy.name) < top(bassano.name))
        composeRule.onAllNodesWithText("from you", substring = true).onFirst().assertIsDisplayed()

        composeRule.onNodeWithTag(ForecastTestTags.PLACES_SORT_BY_DISTANCE).performClick()

        val sectionTitle = activity.getString(R.string.places_by_distance_from_you_section)
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText(sectionTitle, ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(TIMEOUT_MILLIS) { top(bassano.name) < top(annecy.name) }
    }

    private fun top(text: String): Float =
        composeRule.onAllNodesWithText(text).onFirst().fetchSemanticsNode().boundsInRoot.top

    @Test
    fun favorites_deleteFromTheRowActions_afterTheQuestion() {
        val hill = SavedPlace("hill", "Far hill", 48.5, 11.53, isFavorite = true)
        var deleted: SavedPlace? = null
        composeRule.setContent {
            CloudbasePredictorTheme {
                FavoritesDialogs(
                    state = FavoritesDialogsState(isListOpen = true),
                    favorites = listOf(hill),
                    opensAtStart = false,
                    onPlaceClick = {},
                    onManualFavoriteSave = {},
                    places = previewFavoritesPlacesContent().copyWithEdits(FavoriteEdits(onDelete = { deleted = it })),
                )
            }
        }
        val activity = composeRule.activity
        composeRule.onNode(hasContentDescription(activity.getString(R.string.cd_places_row_actions, hill.name)))
            .performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_ACTIONS_DIALOG).assertIsDisplayed()
        composeRule.onNodeWithText(activity.getString(R.string.action_delete)).performClick()
        composeRule.onNodeWithText(activity.getString(R.string.dialog_delete_favorite_question, hill.name))
            .assertIsDisplayed()

        composeRule.onNodeWithText(activity.getString(R.string.action_delete)).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { deleted == hill }
        // The list stays open after a removal.
        assertTrue(exists(MapTestTags.FAVORITES_DIALOG))
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun setMap(places: MapPlacesState, onMapTapped: (Double, Double) -> Unit = { _, _ -> }) {
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = uiState.value,
                    onMapTapped = onMapTapped,
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onDismissSelection = { uiState.value = uiState.value.copy(selectedPlace = null) },
                    onSaveCameraPosition = { _, _, _ -> },
                    places = places,
                )
            }
        }
    }

    /** The saved forecasts of the preview list; none downloads. */
    private object SavedForecasts : PlacesOverviewSource {
        override val loadBudget = PlacesLoadBudget()

        override suspend fun saved(places: List<SavedPlace>, model: ForecastModel): Map<String, PlaceForecastSummary> =
            places.mapNotNull { place ->
                PlacesOverviewPreviewData.state.entries[place.id]?.forecast?.let { place.id to it }
            }.toMap()

        override suspend fun load(place: SavedPlace, model: ForecastModel): PlaceForecastSummary =
            error("No downloads in this test.")
    }

    private companion object {
        val BRAUNECK_CAMERA = MapCameraData(latitude = 47.665, longitude = 11.53, zoom = 12.0)
        const val TIMEOUT_MILLIS = 5_000L
        const val COORDINATE_TOLERANCE = 0.001
    }
}
