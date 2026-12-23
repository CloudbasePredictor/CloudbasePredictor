package com.cloudbasepredictor.ui.screens.map

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteDisplayRepository
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapLayerRepository
import com.cloudbasepredictor.data.map.MapStartupRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelFavoriteFailureTest {
    private val viewModelStore = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun failedManualFavorite_restoresSelectionAndReportsFailure() = runTest {
        val viewModel = createViewModel(saveSucceeds = false)
        backgroundScope.launch { viewModel.uiState.collect {} }
        val events = mutableListOf<MapEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }
        viewModel.selectLaunchSite(LAUNCH_SITE)
        runCurrent()

        viewModel.addManualFavorite(PLACE)
        runCurrent()

        assertEquals(LAUNCH_SITE, viewModel.uiState.value.selectedLaunchSite)
        assertEquals(null, viewModel.uiState.value.selectedPlace)
        assertEquals(listOf<MapEvent>(MapEvent.FavoriteUpdateFailed), events)
    }

    @Test
    fun savedManualFavorite_staysSelected() = runTest {
        val viewModel = createViewModel(saveSucceeds = true)
        backgroundScope.launch { viewModel.uiState.collect {} }
        val events = mutableListOf<MapEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }

        viewModel.addManualFavorite(PLACE)
        runCurrent()

        assertEquals(PLACE.copy(isFavorite = true), viewModel.uiState.value.selectedPlace)
        assertEquals(emptyList<MapEvent>(), events)
    }

    @Test
    fun tapWithinReachOfTwoFavorites_selectsTheNearest() = runTest {
        val farther = PLACE.copy(id = "farther", name = "Farther", latitude = PLACE.latitude + 0.0013)
        val viewModel = createViewModel(saveSucceeds = true, favorites = listOf(farther, PLACE))
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        viewModel.selectPoint(PLACE.latitude + 0.0002, PLACE.longitude)
        runCurrent()

        assertEquals(PLACE, viewModel.uiState.value.selectedPlace)
    }

    @Test
    fun failedLaunchSiteLoad_isRetriedForTheSameBounds() = runTest {
        var requests = 0
        val viewModel = createViewModel(
            saveSucceeds = true,
            loadLaunchSites = { if (++requests == 1) throw IOException("offline") else listOf(LAUNCH_SITE) },
        )
        backgroundScope.launch { viewModel.uiState.collect {} }

        repeat(2) {
            viewModel.loadBrauneckLaunchSites()
            runCurrent()
        }

        assertEquals(2, requests)
        assertEquals(listOf(LAUNCH_SITE), viewModel.uiState.value.launchSites)
    }

    @Test
    fun outOfMemoryErrorDuringALaunchSiteLoad_isNotHidden() {
        // runTest rethrows what the view model scope leaves uncaught.
        assertThrows(OutOfMemoryError::class.java) {
            runTest {
                val viewModel = createViewModel(
                    saveSucceeds = true,
                    loadLaunchSites = { throw OutOfMemoryError("test") },
                )
                viewModel.loadBrauneckLaunchSites()
                runCurrent()
            }
        }
    }

    private fun MapViewModel.loadBrauneckLaunchSites() =
        loadLaunchSitesForVisibleBounds(north = 47.7, south = 47.6, west = 11.4, east = 11.6, zoom = 12.0)

    private fun createViewModel(
        saveSucceeds: Boolean,
        favorites: List<SavedPlace> = emptyList(),
        loadLaunchSites: () -> List<ParaglidingLaunchSite> = { emptyList() },
    ) = MapViewModel(
        placeRepository = object : PlaceRepository {
            override val selectedPlace = MutableStateFlow<SavedPlace?>(null)
            override fun observeSavedPlaces() = flowOf(emptyList<SavedPlace>())
            override fun observeFavoritePlaces() = flowOf(favorites)
            override suspend fun saveAndSelectPlace(place: SavedPlace) = Unit
            override suspend fun saveFavorite(placeId: String, name: String) = saveSucceeds
            override suspend fun saveFavoritePlace(place: SavedPlace) = saveSucceeds
            override suspend fun deleteFavorite(placeId: String) = saveSucceeds
            override suspend fun selectPlace(place: SavedPlace) = Unit
        },
        mapLayerRepository = object : MapLayerRepository {
            override val selectedLayer = MutableStateFlow(MapLayerPreference.OPENFREEMAP)
            override fun selectLayer(layer: MapLayerPreference) = Unit
        },
        mapStartupRepository = object : MapStartupRepository {
            override val startWithFavorites = MutableStateFlow(false)
            override fun setStartWithFavorites(startWithFavorites: Boolean) = Unit
        },
        launchSiteRepository = object : LaunchSiteRepository {
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = loadLaunchSites()
        },
        launchSiteDisplayRepository = object : LaunchSiteDisplayRepository {
            override val showLaunchSites = MutableStateFlow(true)
            override fun setShowLaunchSites(showLaunchSites: Boolean) = Unit
        },
        mapCameraStore = object : MapCameraStore {
            override fun read(): MapCameraPosition? = null
            override fun write(position: MapCameraPosition) = Unit
            override fun clear() = Unit
        },
    ).also { viewModelStore.put("map", it) }

    private companion object {
        val PLACE = SavedPlace.fromCoordinates(latitude = 47.66, longitude = 11.52).copy(name = "Brauneck")
        val LAUNCH_SITE = ParaglidingLaunchSite(
            id = "brauneck-sued",
            name = "Brauneck Süd",
            latitude = 47.663,
            longitude = 11.524,
        )
    }
}
