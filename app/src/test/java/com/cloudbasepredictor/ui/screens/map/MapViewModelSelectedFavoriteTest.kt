package com.cloudbasepredictor.ui.screens.map

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** A favorite that is selected on the map while it is deleted or renamed. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelSelectedFavoriteTest {
    private val viewModelStore = ViewModelStore()
    private val repository = StoredFavorites(FAVORITE, OTHER)
    private var launchSites = emptyList<ParaglidingLaunchSite>()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun deletedFavorite_staysSelectedAsAPlainPoint() = runTest {
        val viewModel = viewModelWithSelectedFavorite()

        viewModel.deleteFavorite(FAVORITE)
        runCurrent()

        assertPlainPoint(viewModel)
    }

    /** The list of places of the forecast deletes through its own view model. */
    @Test
    fun favoriteDeletedOutsideTheMap_staysSelectedAsAPlainPoint() = runTest {
        val viewModel = viewModelWithSelectedFavorite()

        repository.deleteFavorite(FAVORITE.id)
        runCurrent()

        assertPlainPoint(viewModel)
    }

    @Test
    fun forecastOfADeletedFavorite_isRecentAsAPoint() = runTest {
        val viewModel = viewModelWithSelectedFavorite()
        viewModel.deleteFavorite(FAVORITE)
        runCurrent()

        viewModel.openSelectedForecast()

        assertEquals(RecentPlaceKind.POINT, viewModel.recentPlaces.value.single().kind)
    }

    @Test
    fun renamedFavorite_isSelectedUnderItsNewName() = runTest {
        val viewModel = viewModelWithSelectedFavorite()

        viewModel.renameFavorite(FAVORITE, "Brauneck Nord")
        runCurrent()

        assertEquals(FAVORITE.copy(name = "Brauneck Nord"), viewModel.uiState.value.selectedPlace)
        viewModel.openSelectedForecast()
        assertEquals(RecentPlaceKind.FAVORITE, viewModel.recentPlaces.value.single().kind)
    }

    @Test
    fun deletedFavoriteOnALaunchSite_leavesTheLaunchSiteSelected() = runTest {
        launchSites = listOf(SITE)
        val viewModel = viewModelWithSelectedFavorite()
        viewModel.loadLaunchSitesForVisibleBounds(north = 47.7, south = 47.6, west = 11.4, east = 11.6, zoom = 12.0)
        runCurrent()
        assertEquals(listOf(SITE), viewModel.uiState.value.launchSites)

        viewModel.deleteFavorite(FAVORITE)
        runCurrent()

        assertNull(viewModel.uiState.value.selectedPlace)
        assertEquals(SITE, viewModel.uiState.value.selectedLaunchSite)
        assertEquals(SITE, buildMapMarkerLayerData(viewModel.uiState.value).selectedLaunchSite)
        viewModel.openSelectedForecast()
        val recent = viewModel.recentPlaces.value.single()
        assertEquals(SITE.name to RecentPlaceKind.LAUNCH_SITE, recent.name to recent.kind)
    }

    private fun assertPlainPoint(viewModel: MapViewModel) {
        val selected = requireNotNull(viewModel.uiState.value.selectedPlace)
        assertEquals("47.6600, 11.5200", selected.name)
        assertEquals(FAVORITE.latitude to FAVORITE.longitude, selected.latitude to selected.longitude)

        val markers = buildMapMarkerLayerData(viewModel.uiState.value)
        assertEquals(selected, markers.selectedCoordinatePlace)
        assertNull(markers.selectedFavoritePlace)
        assertTrue(markers.favoriteLabelPlaces.none { it.id == FAVORITE.id })
    }

    private fun TestScope.viewModelWithSelectedFavorite(): MapViewModel {
        val viewModel = createViewModel()
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        viewModel.selectFavoritePlace(FAVORITE)
        runCurrent()
        assertEquals(FAVORITE, viewModel.uiState.value.selectedPlace)
        return viewModel
    }

    private fun createViewModel() = MapViewModel(
        placeRepository = repository,
        userPreferences = userPreferences(FakeSharedPreferences()).apply { setStartWithFavorites(false) },
        launchSiteRepository = object : LaunchSiteRepository {
            override fun translations(language: String) = emptyFlow<Nothing>()
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = launchSites
        },
        mapCameraStore = object : MapCameraStore {
            override fun read(): MapCameraPosition? = null
            override fun write(position: MapCameraPosition) = Unit
            override fun clear() = Unit
        },
        sharedFavoritesInbox = SharedFavoritesInbox(),
        recentPlacesStore = RecentPlacesStore(InMemoryKeyValueStorage()) { 1_000L },
        launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
        deviceLocationState = DeviceLocationState(),
        networkConnection = NetworkConnection { flowOf(true) },
        placeSearch = object : PlaceSearch {
            override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
        },
    ).also { viewModelStore.put("map", it) }

    private class StoredFavorites(vararg places: SavedPlace) : PlaceRepository {
        private val stored = MutableStateFlow(places.toList())
        override fun observeFavoritePlaces() = stored
        override suspend fun saveFavoritePlace(place: SavedPlace): Boolean {
            stored.value = stored.value.filterNot { it.id == place.id } + place
            return true
        }
        override suspend fun deleteFavorite(placeId: String): Boolean {
            stored.value = stored.value.filterNot { it.id == placeId }
            return true
        }
    }

    private companion object {
        val FAVORITE = SavedPlace.fromCoordinates(latitude = 47.66, longitude = 11.52)
            .copy(name = "Brauneck", isFavorite = true)
        val OTHER = SavedPlace.fromCoordinates(latitude = 47.42, longitude = 10.985)
            .copy(name = "Zugspitze", isFavorite = true)
        val SITE = ParaglidingLaunchSite(
            id = "brauneck-sued",
            name = "Brauneck Süd",
            // About 10 m from the favorite.
            latitude = 47.6601,
            longitude = 11.52,
        )
    }
}
