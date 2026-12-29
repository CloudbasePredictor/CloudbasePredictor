package com.cloudbasepredictor.ui.screens.map

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The controls and cards over the map; the map itself is left out, see [MapGesturesTest] for what needs it. */
@RunWith(AndroidJUnit4::class)
class MapScreenTest {
    /** The v2 rule, for the location provider resumes from its own thread, see [MapLocationPermissionTest]. */
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun mapScreen_showsFavoritesButtonWhenNoFavoritesExist() {
        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = MapUiState(),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).assertIsDisplayed()
    }

    @Test
    fun mapScreen_showsCurrentLocationButton() {
        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = MapUiState(),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag(MapTestTags.NEAR_ME_BUTTON).assertIsDisplayed()
    }

    @Test
    fun launchSiteCard_showsTheAltitudeInTheUnitOfTheSettings() {
        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = MapUiState(selectedLaunchSite = PreviewData.paraglidingLaunchSite),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                    places = MapPlacesState(altitudeUnit = AltitudeUnit.FEET),
                )
            }
        }

        composeRule.onNodeWithText("5797 ft · paragliding, hang gliding").assertExists()
    }

    @Test
    fun favoritesDialogs_openAtStart_butNotAfterTheUserWentOn() {
        val favorites = mutableStateOf(emptyList<SavedPlace>())
        val isStartOver = mutableStateOf(true)
        composeRule.setContent {
            CloudbasePredictorTheme {
                val dialogs = remember(isStartOver.value) {
                    FavoritesDialogsState().apply { if (isStartOver.value) endStart() }
                }
                FavoritesDialogs(
                    state = dialogs,
                    favorites = favorites.value,
                    opensAtStart = true,
                    onPlaceClick = {},
                    onManualFavoriteSave = {},
                )
            }
        }
        favorites.value = favoritePlaces
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertDoesNotExist()

        isStartOver.value = false

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertIsDisplayed()
    }

    @Test
    fun mapScreen_selectedPlaceCloseButtonDismissesSelection() {
        var dismissed = false

        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = MapUiState(selectedPlace = favoritePlaces.first()),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onDismissSelection = { dismissed = true },
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON)
            .assertIsDisplayed()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(dismissed)
        }
    }

    @Test
    fun mapScreen_selectedPlaceHasOneCloseAndShowsTheForecast() {
        var opened = false

        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = MapUiState(selectedPlace = favoritePlaces.first()),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = { opened = true },
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        val activity = composeRule.activity
        composeRule.onAllNodesWithText(activity.getString(R.string.action_close)).assertCountEquals(1)
        composeRule.onNodeWithText(activity.getString(R.string.action_show_forecast))
            .assertIsDisplayed()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(opened)
        }
    }

    @Test
    fun mapScreen_tappedPointShowsItsCoordinatesOnce() {
        val point = SavedPlace.fromCoordinates(latitude = 47.65981, longitude = 11.57612)

        composeRule.setContent {
            CloudbasePredictorThemeWithoutMap {
                MapScreen(
                    uiState = MapUiState(selectedPlace = point),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithText("47.6598, 11.5761").assertIsDisplayed()
        composeRule.onAllNodesWithText("Lat", substring = true).assertCountEquals(0)
    }

    private companion object {
        val favoritePlaces = listOf(
            SavedPlace(
                id = "favorite-interlaken",
                name = "Interlaken",
                latitude = 46.5582,
                longitude = 7.8354,
                isFavorite = true,
            ),
            SavedPlace(
                id = "favorite-zurich",
                name = "Zurich",
                latitude = 47.3769,
                longitude = 8.5417,
                isFavorite = true,
            ),
        )
    }
}

/** Inspection mode leaves the native map out, which the host has not. */
@Composable
internal fun CloudbasePredictorThemeWithoutMap(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInspectionMode provides true) {
        CloudbasePredictorTheme(content = content)
    }
}

@Preview(showBackground = true)
@Composable
private fun MapScreenTestPreview() {
    CloudbasePredictorTheme {
        MapScreen(
            uiState = PreviewData.mapUiState,
            onMapTapped = { _, _ -> },
            onFavoriteTapped = {},
            onLaunchSiteTapped = {},
            onOpenForecast = {},
            onSaveCameraPosition = { _, _, _ -> },
        )
    }
}
