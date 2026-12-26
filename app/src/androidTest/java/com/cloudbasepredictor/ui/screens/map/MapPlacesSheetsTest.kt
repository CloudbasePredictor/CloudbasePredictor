package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.DistanceReference
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.PlacesSheetTestTags
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The Recent and Launch sites sheets of the map and the favorites sheet. */
class MapPlacesSheetsTest {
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
    fun recentClear_emptiesTheList() {
        var cleared = false
        setMap(MapPlacesState(recentPlaces = PlacesSheetPreviewData.recentPlaces, onClearRecent = { cleared = true }))

        composeRule.onNodeWithTag(MapTestTags.RECENT_CHIP).performClick()
        composeRule.onNodeWithTag(PlacesSheetTestTags.CLEAR).performClick()

        assertTrue(cleared)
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
    fun favorites_sortNearestFirst_onceTheDeviceLocationIsKnown() {
        val far = SavedPlace("far", "Far hill", 48.5, 11.53, isFavorite = true)
        val near = SavedPlace("near", "Near hill", 47.67, 11.53, isFavorite = true)
        composeRule.setContent {
            CloudbasePredictorTheme {
                Surface {
                    FavoritesSheetContent(
                        favorites = listOf(far, near),
                        reference = DistanceReference(PlacesSheetPreviewData.mapCenter, isDevice = true),
                        altitudeUnit = AltitudeUnit.METERS,
                        onPlaceClick = {},
                        onAddManualClick = {},
                        onShareClick = {},
                    )
                }
            }
        }
        val rows = { composeRule.onAllNodesWithTag(PlacesSheetTestTags.ROW).fetchSemanticsNodes() }
        assertTrue(rows().first().config.toString().contains("Far hill"))

        composeRule.onNodeWithText(composeRule.activity.getString(R.string.places_nearest_first)).performClick()

        composeRule.waitUntil(TIMEOUT_MILLIS) { rows().first().config.toString().contains("Near hill") }
    }

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun setMap(places: MapPlacesState) {
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = uiState.value,
                    onMapTapped = { _, _ -> },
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

    private companion object {
        val BRAUNECK_CAMERA = MapCameraData(latitude = 47.665, longitude = 11.53, zoom = 12.0)
        const val TIMEOUT_MILLIS = 5_000L
        const val COORDINATE_TOLERANCE = 0.001
    }
}
