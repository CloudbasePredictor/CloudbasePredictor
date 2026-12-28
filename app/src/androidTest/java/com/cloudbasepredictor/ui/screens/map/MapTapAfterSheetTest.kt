package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A tap on the real map after a row of a sheet was shown on it. */
@RunWith(AndroidJUnit4::class)
class MapTapAfterSheetTest {
    /** The v2 rule, for the location provider resumes from its own thread, see [MapLocationPermissionTest]. */
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiState = mutableStateOf(MapUiState(initialCamera = BRAUNECK_CAMERA))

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

    private fun exists(tag: String) = composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun setMap(places: MapPlacesState, onMapTapped: (Double, Double) -> Unit) {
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

    private companion object {
        val BRAUNECK_CAMERA = MapCameraData(latitude = 47.665, longitude = 11.53, zoom = 12.0)
        const val TIMEOUT_MILLIS = 5_000L
    }
}
