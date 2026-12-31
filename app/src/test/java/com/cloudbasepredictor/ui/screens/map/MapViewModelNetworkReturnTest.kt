package com.cloudbasepredictor.ui.screens.map

import androidx.lifecycle.ViewModelStore
import com.cloudbasepredictor.data.launch.DefaultLaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteRecord
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSection
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
import com.cloudbasepredictor.data.launch.LaunchSiteTileFile
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.launch.LoadedLaunchSites
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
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
import kotlinx.coroutines.CompletableDeferred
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
import java.io.IOException

/** The launch sites of a map opened without network and without a local copy, as an app without bundled ones has it. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelNetworkReturnTest {
    private val viewModelStore = ViewModelStore()
    private val isOnline = MutableStateFlow(false)
    private var isServerUp = true
    private var requests = 0
    private var holdRetry: CompletableDeferred<Unit>? = null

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
    fun aSecondShortOutageDuringTheRetryAlsoCounts() = runTest {
        val viewModel = createViewModel()
        openMap(viewModel)
        holdRetry = CompletableDeferred()

        isOnline.value = true
        wait(3_000)
        assertEquals(2, requests)
        isOnline.value = false
        wait(1_000)
        isOnline.value = true
        wait(3_000)
        checkNotNull(holdRetry).complete(Unit)
        wait(60_000)

        assertEquals(3, requests)
        assertEquals(listOf(SITE), viewModel.uiState.value.launchSites)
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

    @Test
    fun aPartOfTheMapThatFailedFollowsWhenTheNetworkIsBack() = runTest {
        val source = TwoTiles()
        val preferences = userPreferences(FakeSharedPreferences())
        val snapshot = StaticLaunchSiteRepository(source)
        val viewModel = createViewModel(
            DefaultLaunchSiteRepository(snapshot, preferences, StandardTestDispatcher(testScheduler)),
        )
        openMap(viewModel)
        wait(60_000)
        assertEquals(listOf("West"), viewModel.uiState.value.launchSites.map { it.name })
        assertEquals(1, source.eastRequests)

        isOnline.value = true
        wait(600_000)
        assertEquals("a server that still fails is asked once", 2, source.eastRequests)
        assertEquals(listOf("West"), viewModel.uiState.value.launchSites.map { it.name })

        source.isEastUp = true
        isOnline.value = false
        wait(1_000)
        isOnline.value = true
        wait(60_000)
        assertEquals(listOf("East", "West"), viewModel.uiState.value.launchSites.map { it.name })
        assertEquals(3, source.eastRequests)
    }

    /** The view lies over two tiles; the eastern one fails at first. */
    private class TwoTiles : LaunchSiteSnapshotSource {
        var isEastUp = false
        var eastRequests = 0

        override suspend fun loadManifest() = LaunchSiteSnapshotManifest(
            launches = LaunchSiteSnapshotSection(tiles = listOf(tile(WEST, 10.0, 11.5), tile(EAST, 11.5, 13.0))),
        )

        override suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile {
            if (tile.path == WEST) return LaunchSiteTileFile(listOf(site("West", 11.45)))
            eastRequests++
            if (!isEastUp) throw IOException("offline")
            return LaunchSiteTileFile(listOf(site("East", 11.55)))
        }

        override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? = null

        private fun tile(path: String, west: Double, east: Double) =
            LaunchSiteSnapshotTile(path, south = 46.0, west = west, north = 48.0, east = east)

        private fun site(name: String, longitude: Double) =
            LaunchSiteRecord(id = name, name = name, lat = 47.65, lon = longitude)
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

    private fun createViewModel(launchSites: LaunchSiteRepository = AllOrNothing()) = MapViewModel(
        placeRepository = object : PlaceRepository {
            override fun observeFavoritePlaces() = flowOf(emptyList<SavedPlace>())
            override suspend fun saveFavoritePlace(place: SavedPlace) = true
            override suspend fun deleteFavorite(placeId: String) = true
        },
        userPreferences = userPreferences(FakeSharedPreferences()),
        launchSiteRepository = launchSites,
        mapCameraStore = object : MapCameraStore {
            override fun read(): MapCameraPosition? = null
            override fun write(position: MapCameraPosition) = Unit
            override fun clear() = Unit
        },
        sharedFavoritesInbox = SharedFavoritesInbox(),
        recentPlacesStore = RecentPlacesStore(InMemoryKeyValueStorage()) { 1_000L },
        deviceLocationState = DeviceLocationState(),
        launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
        networkConnection = NetworkConnection { isOnline },
        placeSearch = object : PlaceSearch {
            override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
        },
    ).also { viewModelStore.put("map", it) }

    private inner class AllOrNothing : LaunchSiteRepository {
        override fun translations(language: String) = emptyFlow<Nothing>()
        override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = loadLaunchSites(bounds).sites

        override suspend fun loadLaunchSites(bounds: LaunchSiteBounds): LoadedLaunchSites {
            requests++
            if (requests == 2) holdRetry?.let {
                it.await()
                return LoadedLaunchSites(emptyList(), isComplete = false)
            }
            val isUp = isOnline.value && isServerUp
            return LoadedLaunchSites(if (isUp) listOf(SITE) else emptyList(), isComplete = isUp)
        }
    }

    private companion object {
        const val WEST = "launches/68/95.json"
        const val EAST = "launches/68/96.json"
        val SITE = ParaglidingLaunchSite("brauneck-sued", "Brauneck Süd", latitude = 47.66, longitude = 11.52)
    }
}
