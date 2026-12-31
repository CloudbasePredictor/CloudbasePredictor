package com.cloudbasepredictor.ui.screens.map

import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.PlaceSheetRowKind
import com.cloudbasepredictor.ui.places.launchSiteSheetBounds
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
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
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
    private val inbox = SharedFavoritesInbox()
    private val preferences = userPreferences(FakeSharedPreferences()).apply { setStartWithFavorites(false) }
    private val recentPlaces = RecentPlacesStore(InMemoryKeyValueStorage()) { 1_000L }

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
    fun tapFarFromEveryFavorite_selectsTheBarePoint() = runTest {
        val viewModel = createViewModel(saveSucceeds = true, favorites = listOf(PLACE))
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        // More than 1 km north of the favorite.
        viewModel.selectPoint(PLACE.latitude + 0.0108, PLACE.longitude)
        runCurrent()

        assertEquals(SavedPlace.fromCoordinates(47.6708, 11.52), viewModel.uiState.value.selectedPlace)
        assertEquals("47.6708, 11.5200", viewModel.uiState.value.selectedPlace?.name)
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

    @Test
    fun sharedLinkAddsOnlyTheNewPlaces() = runTest {
        val saved = mutableListOf<SavedPlace>()
        val viewModel = createViewModel(
            saveSucceeds = true,
            favorites = listOf(PLACE.copy(isFavorite = true)),
            savedPlaces = saved,
        )
        backgroundScope.launch { viewModel.sharedFavoritesImport.collect {} }
        inbox.receive(
            "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
                "#1~47.66,11.52,Brauneck~46.9792,8.2555,Pilatus~n2",
        )
        runCurrent()

        val plan = requireNotNull(viewModel.sharedFavoritesImport.value)
        assertEquals(listOf("Brauneck"), plan.alreadySaved.map(SavedPlace::name))
        viewModel.addSharedFavorites(plan.newPlaces)
        runCurrent()

        assertEquals(listOf(SharedFavorite("Pilatus", 46.9792, 8.2555).toSavedPlace()), saved)
        assertEquals(null, viewModel.sharedFavoritesImport.value)
    }

    @Test
    fun sharedLinkAddsOnlyTheTickedPlaces_andANewLinkTicksAllAgain() = runTest {
        val saved = mutableListOf<SavedPlace>()
        val viewModel = createViewModel(saveSucceeds = true, savedPlaces = saved)
        backgroundScope.launch { viewModel.sharedFavoritesImport.collect {} }
        val link = "https://cloudbasepredictor.github.io/CloudbasePredictor/favorites/" +
            "#1~46.9792,8.2555,Pilatus~47.0549,8.4862,Rigi~46.9313,8.3473,Stanserhorn~n3"
        inbox.receive(link)
        runCurrent()
        val rigi = SharedFavorite("Rigi", 47.0549, 8.4862)

        viewModel.selectSharedFavorites(viewModel.sharedFavoritesSelection.value.toggled(rigi))
        val plan = requireNotNull(viewModel.sharedFavoritesImport.value)
        val ticked = viewModel.sharedFavoritesSelection.value.tickedIn(plan)
        assertEquals(listOf("Pilatus", "Stanserhorn"), ticked.map(SharedFavorite::name))

        inbox.receive(link)
        assertEquals(true, viewModel.sharedFavoritesSelection.value.isTicked(rigi))

        viewModel.addSharedFavorites(ticked)
        runCurrent()
        assertEquals(listOf("Pilatus", "Stanserhorn"), saved.map(SavedPlace::name))
    }

    @Test
    fun failedSharedFavorites_reportFailure() = runTest {
        val viewModel = createViewModel(saveSucceeds = false)
        val events = mutableListOf<MapEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }
        runCurrent()

        viewModel.addSharedFavorites(listOf(SharedFavorite("Pilatus", 46.9792, 8.2555)))
        runCurrent()

        assertEquals(listOf(MapEvent.FavoriteUpdateFailed), events)
    }

    @Test
    fun openedForecast_isRecordedAsRecentWithItsKind() = runTest {
        val viewModel = createViewModel(saveSucceeds = true)
        backgroundScope.launch { viewModel.events.collect {} }

        viewModel.selectLaunchSite(LAUNCH_SITE)
        viewModel.openSelectedForecast()
        viewModel.selectPoint(46.0, 10.0)
        viewModel.openSelectedForecast()
        runCurrent()

        assertEquals(
            listOf(RecentPlaceKind.POINT, RecentPlaceKind.LAUNCH_SITE),
            viewModel.recentPlaces.value.map { it.kind },
        )
        assertEquals("Brauneck Süd", viewModel.recentPlaces.value.last().name)
    }

    @Test
    fun myLocation_opensTheForecastOfTheFavoriteWithinReach_elseOfTheBarePoint() = runTest {
        val viewModel = createViewModel(saveSucceeds = true, favorites = listOf(PLACE.copy(isFavorite = true)))
        backgroundScope.launch { viewModel.uiState.collect {} }
        val events = mutableListOf<MapEvent>()
        backgroundScope.launch { viewModel.events.collect { events += it } }
        runCurrent()

        // About 50 m from the favorite, then far from it.
        viewModel.openForecastAt(PlaceLocation(latitude = PLACE.latitude + 0.0005, longitude = PLACE.longitude))
        viewModel.openForecastAt(PlaceLocation(latitude = 46.0, longitude = 10.0))
        runCurrent()

        assertEquals(
            listOf(PLACE.latitude to PLACE.longitude, 46.0 to 10.0),
            events.filterIsInstance<MapEvent.OpenForecast>()
                .map { it.placeLocation.latitude to it.placeLocation.longitude },
        )
        assertEquals(
            listOf(RecentPlaceKind.POINT, RecentPlaceKind.FAVORITE),
            viewModel.recentPlaces.value.map { it.kind },
        )
    }

    @Test
    fun starOfASheet_savesTheFavoriteUnderItsName() = runTest {
        val saved = mutableListOf<SavedPlace>()
        val viewModel = createViewModel(saveSucceeds = true, savedPlaces = saved)

        viewModel.addFavorite(LAUNCH_SITE.toPlaceLocation())
        runCurrent()

        assertEquals(listOf("Brauneck Süd"), saved.map { it.name })
        assertEquals(true, saved.single().isFavorite)
    }

    @Test
    fun recentLaunchSite_isSelectedAsItsLaunchSiteOnceLoaded() = runTest {
        val viewModel = createViewModel(saveSucceeds = true, loadLaunchSites = { listOf(LAUNCH_SITE) })
        backgroundScope.launch { viewModel.uiState.collect {} }
        val sites = viewModel.sheetLaunchSites(launchSiteSheetBounds(LAUNCH_SITE.toPlaceLocation()))

        viewModel.selectSheetPlace(recentRow(LAUNCH_SITE.toPlaceLocation()))
        runCurrent()

        assertEquals(listOf(LAUNCH_SITE), sites)
        assertEquals(LAUNCH_SITE, viewModel.uiState.value.selectedLaunchSite)
    }

    @Test
    fun recentPoint_isSelectedUnderItsName() = runTest {
        val viewModel = createViewModel(saveSucceeds = true)
        backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.selectSheetPlace(recentRow(PlaceLocation(46.0, 10.0, "Somewhere")))
        runCurrent()

        assertEquals("Somewhere", viewModel.uiState.value.selectedPlace?.name)
    }

    @Test
    fun searchedLaunchSite_showsItsPointAtOnce_thenItsSiteAndForecast() = runTest {
        val loaded = CompletableDeferred<Unit>()
        val viewModel = createViewModel(saveSucceeds = true, loadLaunchSites = { loaded.await(); listOf(LAUNCH_SITE) })
        val events = mutableListOf<MapEvent>()
        backgroundScope.launch { viewModel.uiState.collect {} }
        backgroundScope.launch { viewModel.events.collect { events += it } }

        viewModel.selectSheetPlace(searchedSiteRow(), openForecast = true)
        runCurrent()
        assertEquals(LAUNCH_SITE.name, viewModel.uiState.value.selectedPlace?.name)
        loaded.complete(Unit)
        runCurrent()

        assertEquals(LAUNCH_SITE, viewModel.uiState.value.selectedLaunchSite)
        assertEquals(listOf(LAUNCH_SITE.toPlaceLocation()), events.filterIsInstance<MapEvent.OpenForecast>().map {
            it.placeLocation
        })
    }

    @Test
    fun searchedLaunchSite_thatLoadsAfterANewerSelection_leavesThatSelection() = runTest {
        val loaded = CompletableDeferred<Unit>()
        val viewModel = createViewModel(saveSucceeds = true, loadLaunchSites = { loaded.await(); listOf(LAUNCH_SITE) })
        val events = mutableListOf<MapEvent>()
        backgroundScope.launch { viewModel.uiState.collect {} }
        backgroundScope.launch { viewModel.events.collect { events += it } }

        viewModel.selectSheetPlace(searchedSiteRow(), openForecast = true)
        runCurrent()
        viewModel.selectFavoritePlace(PLACE)
        loaded.complete(Unit)
        runCurrent()

        assertEquals(PLACE, viewModel.uiState.value.selectedPlace)
        assertEquals(null, viewModel.uiState.value.selectedLaunchSite)
        assertEquals(emptyList<MapEvent>(), events.filterIsInstance<MapEvent.OpenForecast>())
    }

    @Test
    fun searchedLaunchSite_thatFailsToLoad_staysItsPoint() = runTest {
        val viewModel = createViewModel(saveSucceeds = true, loadLaunchSites = { throw IOException("offline") })
        backgroundScope.launch { viewModel.uiState.collect {} }

        viewModel.selectSheetPlace(searchedSiteRow())
        runCurrent()

        assertEquals(LAUNCH_SITE.name, viewModel.uiState.value.selectedPlace?.name)
        assertEquals(null, viewModel.uiState.value.selectedLaunchSite)
    }

    @Test
    fun forecastPlace_atASelectedLaunchSiteThatTheMapHides_isSelectedAsAPoint() = runTest {
        val viewModel = createViewModel(saveSucceeds = true)
        preferences.setShowLaunchSites(false)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()
        viewModel.selectLaunchSite(LAUNCH_SITE)

        viewModel.selectForecastPlace(LAUNCH_SITE.toPlaceLocation())
        runCurrent()

        assertEquals(LAUNCH_SITE.name, viewModel.uiState.value.selectedPlace?.name)
    }

    @Test
    fun forecastPlace_becomesItsFavoriteOnceLoaded() = runTest {
        val loaded = CompletableDeferred<Unit>()
        val favorite = PLACE.copy(isFavorite = true)
        val viewModel = createViewModel(saveSucceeds = true, favorites = listOf(favorite), favoritesLoaded = loaded)

        viewModel.selectForecastPlace(PlaceLocation(PLACE.latitude, PLACE.longitude))
        runCurrent()
        loaded.complete(Unit)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        assertEquals(favorite, viewModel.uiState.value.selectedPlace)
    }

    @Test
    fun forecastPlace_whoseFavoritesLoadAfterANewerSelection_leavesThatSelection() = runTest {
        val loaded = CompletableDeferred<Unit>()
        val viewModel = createViewModel(saveSucceeds = true, favoritesLoaded = loaded)

        viewModel.selectForecastPlace(PlaceLocation(46.0, 10.0))
        runCurrent()
        viewModel.selectLaunchSite(LAUNCH_SITE)
        loaded.complete(Unit)
        backgroundScope.launch { viewModel.uiState.collect {} }
        runCurrent()

        assertEquals(LAUNCH_SITE, viewModel.uiState.value.selectedLaunchSite)
        assertEquals(null, viewModel.uiState.value.selectedPlace)
    }

    /** A launch site of the search, which carries only its id and point. */
    private fun searchedSiteRow() = recentRow(LAUNCH_SITE.toPlaceLocation()).copy(
        key = "search-launch-${LAUNCH_SITE.id}",
        kind = PlaceSheetRowKind.LAUNCH_SITE,
        searchedLaunchSiteId = LAUNCH_SITE.id,
    )

    /** A row of the Recent sheet, which knows only the place. */
    private fun recentRow(location: PlaceLocation) = PlaceSheetRow(
        key = location.name.orEmpty(),
        title = location.name.orEmpty(),
        detail = "",
        kind = PlaceSheetRowKind.RECENT,
        location = location,
        isFavorite = false,
    )

    private fun MapViewModel.loadBrauneckLaunchSites() =
        loadLaunchSitesForVisibleBounds(north = 47.7, south = 47.6, west = 11.4, east = 11.6, zoom = 12.0)

    private fun createViewModel(
        saveSucceeds: Boolean,
        favorites: List<SavedPlace> = emptyList(),
        loadLaunchSites: suspend () -> List<ParaglidingLaunchSite> = { emptyList() },
        savedPlaces: MutableList<SavedPlace> = mutableListOf(),
        favoritesLoaded: CompletableDeferred<Unit> = CompletableDeferred(Unit),
    ) = MapViewModel(
        placeRepository = object : PlaceRepository {
            private val stored = MutableStateFlow(favorites)
            override fun observeFavoritePlaces() = flow { favoritesLoaded.await(); emitAll(stored) }
            override suspend fun saveFavoritePlace(place: SavedPlace): Boolean {
                if (saveSucceeds) {
                    savedPlaces += place
                    stored.value += place
                }
                return saveSucceeds
            }
            override suspend fun deleteFavorite(placeId: String) = saveSucceeds
        },
        userPreferences = preferences,
        launchSiteRepository = object : LaunchSiteRepository {
            override fun translations(language: String) = emptyFlow<Nothing>()
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = loadLaunchSites()
        },
        mapCameraStore = object : MapCameraStore {
            override fun read(): MapCameraPosition? = null
            override fun write(position: MapCameraPosition) = Unit
            override fun clear() = Unit
        },
        sharedFavoritesInbox = inbox,
        recentPlacesStore = recentPlaces,
        launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
        deviceLocationState = DeviceLocationState(),
        networkConnection = NetworkConnection { flowOf(true) },
        placeSearch = object : PlaceSearch {
            override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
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
