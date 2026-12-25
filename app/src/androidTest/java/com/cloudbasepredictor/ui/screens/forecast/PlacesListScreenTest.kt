package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.places.DaySummary
import com.cloudbasepredictor.data.places.ForecastSummary
import com.cloudbasepredictor.data.places.GoodHour
import com.cloudbasepredictor.data.places.PLACES_SUMMARY_VERSION
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlaceOverviewEntry
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The list of places of the forecast screen: what its rows offer and where a tap leads. */
class PlacesListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun forecastScreen_placeNameOpensTheListOfPlaces() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val zurichPlace = SavedPlace(
            id = "favorite-zurich",
            name = "Zurich",
            latitude = 47.3769,
            longitude = 8.5417,
            isFavorite = true,
        )
        val favoritePlaces = listOf(SimulatedTestData.brauneckPlace, zurichPlace)
        var selectedPlace: SavedPlace? = null
        var loadedPlace: SavedPlace? = null
        var isListShown = false

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context).copy(
                        favoritePlaces = favoritePlaces,
                    ),
                    onDateSelected = {},
                    onFavoriteSelected = { selectedPlace = it },
                    onOpenMap = {},
                    placesOverview = ForecastPlacesOverview(PlacesOverviewState.EMPTY, nowMillis = 0L),
                    onPlacesShown = { isListShown = it },
                    onLoadPlaceForecast = { loadedPlace = it },
                )
            }
        }

        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(true, isListShown) }
        // Zurich has no forecast yet: the list offers to load it.
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LOAD_PREFIX + zurichPlace.id).performClick()
        composeRule.runOnIdle { assertEquals(zurichPlace, loadedPlace) }

        composeRule.onNodeWithText(zurichPlace.name).assertIsDisplayed().performClick()

        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(zurichPlace, selectedPlace)
            assertEquals(false, isListShown)
        }
    }

    @Test
    fun forecastScreen_aDayOfAPlaceInTheListOpensThatPlaceOnThatDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val brauneck = SimulatedTestData.brauneckPlace
        val zurichPlace = SavedPlace("favorite-zurich", "Zurich", 47.3769, 8.5417, isFavorite = true)
        val uiState = SimulatedTestData.forecastUiState(context).copy(favoritePlaces = listOf(brauneck, zurichPlace))
        val date = uiState.dayChips.first().date
        val forecast = PlaceForecastSummary(
            fetchedAtMillis = 0L,
            resolvedModel = ForecastModel.ICON_SEAMLESS,
            expiresAtMillis = Long.MAX_VALUE,
            modelRun = null,
            summary = ForecastSummary(
                version = PLACES_SUMMARY_VERSION,
                terrainKnown = true,
                days = listOf(DaySummary(date, listOf(GoodHour(13, 2.1f)), bestHeightM = 900, reason = null)),
            ),
        )
        val overview = ForecastPlacesOverview(
            PlacesOverviewState(
                entries = mapOf(
                    brauneck.id to PlaceOverviewEntry(forecast = forecast),
                    zurichPlace.id to PlaceOverviewEntry(forecast = forecast),
                ),
                model = ForecastModel.ICON_SEAMLESS,
            ),
            nowMillis = 0L,
        )
        var openedDay: Pair<SavedPlace, String>? = null
        var shownDate: String? = null

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = uiState,
                    onDateSelected = { shownDate = it },
                    onOpenMap = {},
                    placesOverview = overview,
                    onPlaceDaySelected = { place, day -> openedDay = place to day },
                )
            }
        }

        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag("${ForecastTestTags.PLACES_CELL_PREFIX}${zurichPlace.id}:$date")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(zurichPlace to date, openedDay) }

        // A day of the place on screen only changes the day.
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag("${ForecastTestTags.PLACES_CELL_PREFIX}${brauneck.id}:$date").performClick()
        composeRule.runOnIdle {
            assertEquals(date, shownDate)
            assertEquals(zurichPlace to date, openedDay)
        }
    }
}
