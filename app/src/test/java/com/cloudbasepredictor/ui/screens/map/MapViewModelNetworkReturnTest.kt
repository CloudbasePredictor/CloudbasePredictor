package com.cloudbasepredictor.ui.screens.map

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchSitesUnavailableException
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The launch sites of a map opened without network and without a local copy, as an app without bundled ones has it. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelNetworkReturnTest {
    private val viewModelStore = ViewModelStore()
    private val isOnline = MutableStateFlow(false)
    private var isServerUp = true
    private var requests = 0

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun theSitesAppearWhenTheNetworkIsBackWithoutMovingTheMap() = runTest {
        val viewModel = createViewModel()
        openMap(viewModel)
        wait(60_000)
        assertEquals(emptyList<Any>(), viewModel.uiState.value.launchSites)
        assertEquals("nothing is asked without network", 1, requests)

        isOnline.value = true
        wait(3_000)

        assertEquals(listOf(SITE), viewModel.uiState.value.launchSites)
        assertEquals(2, requests)
    }

    @Test
    fun aServerThatFailsIsAskedOncePerReturn() = runTest {
        isServerUp = false
        isOnline.value = true
        val viewModel = createViewModel()
        openMap(viewModel)
        wait(600_000)
        assertEquals("the load and one more", 2, requests)

        isServerUp = true
        isOnline.value = false
        wait(1_000)
        isOnline.value = true
        wait(60_000)

        assertEquals(listOf(SITE), viewModel.uiState.value.launchSites)
        assertEquals(3, requests)
    }

    @Test
    fun nothingLoadsWhileTheMapIsNotOnTheScreen() = runTest {
        val viewModel = createViewModel()
        val screen = openMap(viewModel)
        screen.cancel()
        wait(10_000)

        isOnline.value = true
        wait(60_000)
        assertEquals(1, requests)

        backgroundScope.launch { viewModel.uiState.collect {} }
        wait(1_000)
        assertEquals(listOf(SITE), viewModel.uiState.value.launchSites)
    }

    private fun TestScope.openMap(viewModel: MapViewModel): Job {
        val screen = backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        viewModel.loadLaunchSitesForVisibleBounds(north = 47.7, south = 47.6, west = 11.4, east = 11.6, zoom = 12.0)
        runCurrent()
        return screen
    }

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    private fun createViewModel() = MapViewModel(
        placeRepository = object : PlaceRepository {
            override fun observeFavoritePlaces() = flowOf(emptyList<SavedPlace>())
            override suspend fun saveFavoritePlace(place: SavedPlace) = true
            override suspend fun deleteFavorite(placeId: String) = true
        },
        userPreferences = userPreferences(FakeSharedPreferences()),
        launchSiteRepository = object : LaunchSiteRepository {
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) =
                runCatching { getLaunchSitesOrFail(bounds) }.getOrDefault(emptyList())

            override suspend fun getLaunchSitesOrFail(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
                requests++
                if (!isOnline.value || !isServerUp) throw LaunchSitesUnavailableException()
                return listOf(SITE)
            }
        },
        mapCameraStore = object : MapCameraStore {
            override fun read(): MapCameraPosition? = null
            override fun write(position: MapCameraPosition) = Unit
            override fun clear() = Unit
        },
        sharedFavoritesInbox = SharedFavoritesInbox(),
        recentPlacesStore = RecentPlacesStore(InMemoryKeyValueStorage()) { 1_000L },
        deviceLocationState = DeviceLocationState(),
        networkConnection = NetworkConnection { isOnline },
        placeSearch = object : PlaceSearch {
            override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
        },
    ).also { viewModelStore.put("map", it) }

    private companion object {
        val SITE = ParaglidingLaunchSite("brauneck-sued", "Brauneck Süd", latitude = 47.66, longitude = 11.52)
    }
}
