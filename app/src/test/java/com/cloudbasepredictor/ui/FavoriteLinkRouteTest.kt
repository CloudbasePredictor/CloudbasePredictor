package com.cloudbasepredictor.ui

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.InMemoryForecastModeRepository
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastRoute
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.LOCATION
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.NOW
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.ReadyForecasts
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.preferencesWithModel
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogsRoute
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogsState
import com.cloudbasepredictor.ui.screens.map.FavoritesPlacesViewModel
import com.cloudbasepredictor.ui.screens.map.MapViewModel
import com.cloudbasepredictor.ui.screens.map.SharedPlaceNavigation
import com.cloudbasepredictor.ui.text.AndroidStringResources
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** "Share link" of a favorite, from the list of the map and from that of the forecast. */
@RunWith(AndroidJUnit4::class)
class FavoriteLinkRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val preferences = preferencesWithModel(ForecastModel.ICON_D2)
    private val viewModels = ViewModelStore()

    @After
    fun tearDown() = viewModels.clear()

    @Test
    fun bothListsShareTheSameLinkWithTheName() {
        val forecast = forecastViewModel(
            repository = ReadyForecasts,
            clock = { NOW },
            preferences = preferences,
            favorites = listOf(ZURICH),
        ).apply { selectForecastMode(ForecastMode.CLOUD) }.also { viewModels.put("forecast", it) }
        val map = mapViewModel()
        val places = FavoritesPlacesViewModel(
            placesOverviewSource = NoPlacesOverviewSource,
            clock = { NOW },
            userPreferences = preferences,
            forecastModeRepository = InMemoryForecastModeRepository().apply { selectMode(ForecastMode.CLOUD) },
            stringResources = AndroidStringResources(application),
        ).also { viewModels.put("places", it) }
        var isMap by mutableStateOf(false)
        composeRule.setContent {
            // Without the native map of the panel.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CloudbasePredictorTheme {
                    if (isMap) {
                        FavoritesDialogsRoute(
                            state = FavoritesDialogsState(isListOpen = true),
                            onOpenForecast = { _, _ -> },
                            opensAddedFavorite = false,
                            navigation = SharedPlaceNavigation(),
                            viewModel = map,
                            placesViewModel = places,
                        )
                    } else {
                        ForecastRoute(
                            placeLocation = LOCATION,
                            onOpenMap = {},
                            onPlaceLocationChanged = {},
                            viewModel = forecast,
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        val fromForecast = shareLink()

        isMap = true
        composeRule.waitForIdle()
        val fromMap = shareLink()

        assertEquals(
            "https://cloudbasepredictor.github.io/CloudbasePredictor/#/forecast" +
                "?lat=47.3769&lon=8.5417&name=Zurich&model=${ForecastModel.ICON_D2.apiName}&view=cloud&day=0",
            fromForecast,
        )
        assertEquals(fromForecast, fromMap)
    }

    /** Shares the link of [ZURICH] from the open list and gives its text. */
    private fun shareLink(): String? {
        composeRule.onNodeWithContentDescription(application.getString(R.string.cd_places_row_actions, ZURICH.name))
            .performClick()
        composeRule.onNodeWithText(application.getString(R.string.action_share_link)).performClick()
        composeRule.waitForIdle()
        val chooser = shadowOf(application).nextStartedActivity
        return IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
            ?.getStringExtra(Intent.EXTRA_TEXT)
    }

    private fun mapViewModel() = MapViewModel(
        placeRepository = object : PlaceRepository {
            override fun observeFavoritePlaces() = flowOf(listOf(ZURICH))
            override suspend fun saveFavoritePlace(place: SavedPlace) = true
            override suspend fun deleteFavorite(placeId: String) = true
        },
        userPreferences = preferences,
        launchSiteRepository = object : LaunchSiteRepository {
            override fun translations(language: String) = emptyFlow<Nothing>()
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = emptyList<ParaglidingLaunchSite>()
        },
        mapCameraStore = object : MapCameraStore {
            override fun read(): MapCameraPosition? = null
            override fun write(position: MapCameraPosition) = Unit
            override fun clear() = Unit
        },
        sharedFavoritesInbox = SharedFavoritesInbox(),
        recentPlacesStore = RecentPlacesStore(InMemoryKeyValueStorage()) { NOW },
        launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
        deviceLocationState = DeviceLocationState(),
        networkConnection = NetworkConnection { flowOf(true) },
        placeSearch = object : PlaceSearch {
            override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
        },
    ).also { viewModels.put("map", it) }

    private companion object {
        val ZURICH = SavedPlace("favorite-zurich", "Zurich", 47.3769, 8.5417, isFavorite = true)
    }
}
