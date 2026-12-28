package com.cloudbasepredictor.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import com.cloudbasepredictor.ui.screens.forecast.ForecastRoute
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.LOCATION
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.NOW
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.snapshot
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogsRoute
import com.cloudbasepredictor.ui.screens.map.FavoritesDialogsState
import com.cloudbasepredictor.ui.screens.map.FavoritesPlacesViewModel
import com.cloudbasepredictor.ui.screens.map.MapViewModel
import com.cloudbasepredictor.ui.screens.map.SharedPlaceNavigation
import com.cloudbasepredictor.ui.text.AndroidStringResources
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The ways to a forecast that leave out the map: its place is recent all the same. */
@RunWith(AndroidJUnit4::class)
class RecentPlacesRouteTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val recentPlaces = RecentPlacesStore(InMemoryKeyValueStorage()) { NOW }
    private val viewModels = ViewModelStore()

    @After
    fun tearDown() = viewModels.clear()

    @Test
    fun aPlaceOfTheListOfPlacesIsRecent_aMoveOfTheSmallMapIsNot() {
        val viewModel = forecastViewModel(
            repository = ReadyForecasts,
            clock = { NOW },
            favorites = listOf(ZURICH),
            recentPlaces = recentPlaces,
        ).also { viewModels.put("forecast", it) }
        var location by mutableStateOf(LOCATION)
        composeRule.setContent {
            // Without the native map of the panel.
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CloudbasePredictorTheme {
                    ForecastRoute(
                        placeLocation = location,
                        onOpenMap = {},
                        onPlaceLocationChanged = { location = it },
                        viewModel = viewModel,
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // The map under the charts moves the forecast by the same way as here.
        location = PlaceLocation(46.6, 7.9)
        composeRule.waitForIdle()
        assertEquals(emptyList<String?>(), recentPlaces.places.value.map { it.name })

        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithText(ZURICH.name).performClick()
        composeRule.waitForIdle()

        assertEquals(ZURICH.latitude, location.latitude, 0.0)
        assertEquals(
            listOf(ZURICH.latitude to RecentPlaceKind.FAVORITE),
            recentPlaces.places.value.map { it.latitude to it.kind },
        )
    }

    @Test
    fun aPlaceOfAReceivedLinkIsRecentOnceItsForecastOpens() {
        val inbox = SharedFavoritesInbox()
        inbox.receive(FavoritesShareLink.toUrl(listOf(ZURICH)))
        val preferences = userPreferences(FakeSharedPreferences())
        val mapViewModel = MapViewModel(
            placeRepository = NoFavorites,
            userPreferences = preferences,
            launchSiteRepository = object : LaunchSiteRepository {
                override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = emptyList<ParaglidingLaunchSite>()
            },
            mapCameraStore = object : MapCameraStore {
                override fun read(): MapCameraPosition? = null
                override fun write(position: MapCameraPosition) = Unit
                override fun clear() = Unit
            },
            sharedFavoritesInbox = inbox,
            recentPlacesStore = recentPlaces,
            deviceLocationState = DeviceLocationState(),
            placeSearch = object : PlaceSearch {
                override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) =
                    emptyFlow<PlaceSearchState>()
            },
        ).also { viewModels.put("map", it) }
        val placesViewModel = FavoritesPlacesViewModel(
            placesOverviewSource = NoPlacesOverviewSource,
            clock = { NOW },
            userPreferences = preferences,
            stringResources = AndroidStringResources(ApplicationProvider.getApplicationContext()),
        ).also { viewModels.put("places", it) }
        val opened = mutableListOf<String?>()
        composeRule.setContent {
            CloudbasePredictorTheme {
                FavoritesDialogsRoute(
                    state = FavoritesDialogsState(),
                    onOpenForecast = { _, _ -> },
                    opensAddedFavorite = false,
                    navigation = SharedPlaceNavigation { place ->
                        opened += place.name
                        "map"
                    },
                    viewModel = mapViewModel,
                    placesViewModel = placesViewModel,
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(emptyList<String?>(), recentPlaces.places.value.map { it.name })

        composeRule.onNodeWithText(ZURICH.name).performClick()
        composeRule.waitForIdle()

        assertEquals(listOf<String?>(ZURICH.name), opened)
        assertEquals(listOf<String?>(ZURICH.name), recentPlaces.places.value.map { it.name })
    }

    private object NoFavorites : PlaceRepository {
        override fun observeFavoritePlaces() = flowOf(emptyList<SavedPlace>())
        override suspend fun saveFavoritePlace(place: SavedPlace) = true
        override suspend fun deleteFavorite(placeId: String) = true
    }

    private object ReadyForecasts : ForecastRepository {
        override val cacheGeneration = flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot = snapshot(LocalDate.of(2026, 7, 11), NOW, model, forecastDays)

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null
        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot) = flowOf(snapshot)
        override suspend fun clearAllCaches() = Unit
    }

    private companion object {
        val ZURICH = SavedPlace("favorite-zurich", "Zurich", 47.3769, 8.5417, isFavorite = true)
    }
}
