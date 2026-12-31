package com.cloudbasepredictor.ui.screens.map

import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.ui.places.findSearchedLaunchSite
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.network.NetworkReturns
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.model.asSavedIn
import com.cloudbasepredictor.model.nearestColocatedLaunchSite
import com.cloudbasepredictor.model.nearestWithinReach
import com.cloudbasepredictor.model.planFavoritesImport
import com.cloudbasepredictor.model.resolveForecastPlace
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.SheetPlaceSelection
import com.cloudbasepredictor.ui.places.recentPlaceKind
import com.cloudbasepredictor.ui.places.recordOpened
import com.cloudbasepredictor.ui.places.selection
import com.cloudbasepredictor.ui.places.toNewFavorite
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.time.TimeSource

data class MapCameraData(
    val latitude: Double,
    val longitude: Double,
    val zoom: Double,
)

data class MapUiState(
    val selectedPlace: SavedPlace? = null,
    val selectedLaunchSite: ParaglidingLaunchSite? = null,
    val favoritePlaces: List<SavedPlace> = emptyList(),
    val launchSites: List<ParaglidingLaunchSite> = emptyList(),
    val showLaunchSites: Boolean = true,
    val startWithFavorites: Boolean = true,
    val initialCamera: MapCameraData? = null,
    val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
)

sealed interface MapEvent {
    data class OpenForecast(val placeLocation: PlaceLocation) : MapEvent

    /** Saving a favorite could not be stored. */
    data object FavoriteUpdateFailed : MapEvent
}

@ContributesIntoMap(AppScope::class)
@ViewModelKey
class MapViewModel @Inject constructor(
    private val placeRepository: PlaceRepository,
    private val userPreferences: UserPreferences,
    private val launchSiteRepository: LaunchSiteRepository,
    private val mapCameraStore: MapCameraStore,
    private val sharedFavoritesInbox: SharedFavoritesInbox,
    private val recentPlacesStore: RecentPlacesStore,
    private val deviceLocationState: DeviceLocationState,
    networkConnection: NetworkConnection,
    /** The search by name of the map: favorites, launch sites and towns. */
    val placeSearch: PlaceSearch,
    /** Which texts of launch sites the card shows translated. */
    val launchTextTranslations: LaunchTextTranslationStore,
) : ViewModel() {
    /** What was selected; its name and star are those of the saved favorites, see [asSavedIn]. */
    private val selectedPlaceDraft = MutableStateFlow<SavedPlace?>(null)
    private val selectedLaunchSiteDraft = MutableStateFlow<ParaglidingLaunchSite?>(null)
    private val visibleLaunchSites = MutableStateFlow<List<ParaglidingLaunchSite>>(emptyList())
    private val mutableEvents = MutableSharedFlow<MapEvent>()
    private var launchSiteLoadJob: Job? = null
    private var lastLaunchSiteBoundsKey: String? = null
    private val networkReturns = NetworkReturns(networkConnection, TimeSource.Monotonic)

    // The startup camera is read from SharedPreferences once and reused; the UI only consumes it
    // on first composition, so re-reading it on every uiState emission is wasteful.
    private val initialCameraPosition: MapCameraData? by lazy { loadCameraPosition() }

    /** Where the map was when it last left the screen; null until then. */
    var lastCamera: MapCameraData? = null
        private set

    val events = mutableEvents.asSharedFlow()

    /** The launch sites that the Launch sites sheet loaded last; a recent place may be one of them. */
    private var sheetLaunchSitesCache: List<ParaglidingLaunchSite> = emptyList()

    /** The places whose forecast was opened, newest first. */
    val recentPlaces: StateFlow<List<RecentPlace>> = recentPlacesStore.places

    /** The distances in the sheets follow the units of the heights. */
    val displayUnits: StateFlow<DisplayUnits> = userPreferences.displayUnits

    /** Where the device was when the map last saw it; null while unknown. */
    val deviceLocation: StateFlow<PlaceLocation?> = deviceLocationState.location

    private val mapPreferences = combine(
        userPreferences.mapLayer,
        userPreferences.showLaunchSites,
        userPreferences.startWithFavorites,
    ) { mapLayer, showLaunchSites, startWithFavorites ->
        MapPreferences(
            mapLayer = mapLayer,
            showLaunchSites = showLaunchSites,
            startWithFavorites = startWithFavorites,
        )
    }

    val uiState: StateFlow<MapUiState> = combine(
        selectedPlaceDraft,
        selectedLaunchSiteDraft,
        placeRepository.observeFavoritePlaces(),
        visibleLaunchSites,
        mapPreferences,
    ) { selectedPlace, selectedLaunchSite, favorites, launchSites, preferences ->
        MapUiState(
            selectedPlace = selectedPlace?.asSavedIn(favorites),
            selectedLaunchSite = selectedLaunchSite.takeIf { preferences.showLaunchSites },
            favoritePlaces = favorites,
            launchSites = launchSites.takeIf { preferences.showLaunchSites }.orEmpty(),
            showLaunchSites = preferences.showLaunchSites,
            startWithFavorites = preferences.startWithFavorites,
            initialCamera = initialCameraPosition,
            mapLayer = preferences.mapLayer,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MapUiState(
            initialCamera = initialCameraPosition,
            mapLayer = userPreferences.mapLayer.value,
            showLaunchSites = userPreferences.showLaunchSites.value,
            startWithFavorites = userPreferences.startWithFavorites.value,
        ),
    )

    /** What a received link of favorites adds, once the saved favorites are known; null without a link. */
    val sharedFavoritesImport: StateFlow<FavoritesImportPlan?> = combine(
        sharedFavoritesInbox.pending,
        placeRepository.observeFavoritePlaces(),
    ) { incoming, favorites ->
        incoming?.let { planFavoritesImport(saved = favorites, incoming = it) }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    /** Adds [places] of a received link; the saved favorites stay as they are. */
    fun addSharedFavorites(places: List<SharedFavorite>) {
        sharedFavoritesInbox.clear()
        viewModelScope.launch {
            var allSaved = true
            places.forEach { place -> allSaved = placeRepository.saveFavoritePlace(place.toSavedPlace()) && allSaved }
            if (!allSaved) mutableEvents.emit(MapEvent.FavoriteUpdateFailed)
        }
    }

    fun dismissSharedFavorites() = sharedFavoritesInbox.clear()

    /** Which new places of the received link are ticked; kept while a forecast is opened from the list. */
    val sharedFavoritesSelection: StateFlow<SharedFavoritesSelection> = sharedFavoritesInbox.selection

    fun selectSharedFavorites(selection: SharedFavoritesSelection) = sharedFavoritesInbox.select(selection)

    /** Counts the received links; a new one is asked at once, also over a forecast opened from the last one. */
    val receivedSharedFavoritesLinks: StateFlow<Int> = sharedFavoritesInbox.received

    init {
        viewModelScope.launch {
            userPreferences.showLaunchSites.collect { showLaunchSites ->
                if (!showLaunchSites) {
                    clearLaunchSites(clearSelection = true)
                }
            }
        }
        viewModelScope.launch {
            var known = emptyList<SavedPlace>()
            placeRepository.observeFavoritePlaces().collect { favorites ->
                val deleted = known.filter { place -> favorites.none { it.id == place.id } }
                known = favorites
                selectLaunchSiteOfDeleted(deleted)
            }
        }
    }

    /** A selected favorite that is deleted leaves the launch site it stood on selected, if that is loaded. */
    private fun selectLaunchSiteOfDeleted(deleted: List<SavedPlace>) {
        val favorite = deleted.firstOrNull { it.id == selectedPlaceDraft.value?.id } ?: return
        if (!userPreferences.showLaunchSites.value) return
        val known = visibleLaunchSites.value + sheetLaunchSitesCache
        nearestColocatedLaunchSite(favorite, known)?.let { selectLaunchSite(it.launchSite) }
    }

    fun selectPoint(
        latitude: Double,
        longitude: Double,
    ) {
        val matchingFavorite = uiState.value.favoritePlaces.nearestWithinReach(latitude, longitude)
        selectedLaunchSiteDraft.value = null
        selectedPlaceDraft.value = matchingFavorite ?: SavedPlace.fromCoordinates(
            latitude = latitude,
            longitude = longitude,
        )
    }

    fun selectFavoritePlace(place: SavedPlace) {
        selectedLaunchSiteDraft.value = null
        selectedPlaceDraft.value = place
    }

    fun selectLaunchSite(site: ParaglidingLaunchSite) {
        selectedPlaceDraft.value = null
        selectedLaunchSiteDraft.value = site
    }

    /**
     * Selects the place of a forecast: its launch site if the map shows that as selected already, else its favorite
     * or the point.
     */
    fun selectForecastPlace(place: PlaceLocation) {
        val isSelectedSite = selectedLaunchSiteDraft.value?.let { place.isSameSite(it.latitude, it.longitude) } == true
        if (isSelectedSite && userPreferences.showLaunchSites.value) return
        // The state has no favorites yet when the app comes back on the forecast: the place shows at once, and its
        // favorite takes its place once loaded, unless another selection came first.
        val shown = place.resolveForecastPlace(uiState.value.favoritePlaces)
        selectFavoritePlace(shown)
        viewModelScope.launch {
            val loaded = place.resolveForecastPlace(placeRepository.observeFavoritePlaces().first())
            selectedPlaceDraft.compareAndSet(shown, loaded)
        }
    }

    fun clearSelection() {
        selectedPlaceDraft.value = null
        selectedLaunchSiteDraft.value = null
    }

    fun openSelectedForecast() {
        val favorites = uiState.value.favoritePlaces
        val selectedPlace = selectedPlaceDraft.value?.asSavedIn(favorites)
        val launchSite = selectedLaunchSiteDraft.value
            ?: selectedPlace?.matchingLaunchSite(visibleLaunchSites.value)
        if (launchSite != null) {
            val location = launchSite.toPlaceLocation()
            val kind = recentPlaceKind(location, isLaunchSite = true, favorites)
            recentPlacesStore.record(location, kind)
            viewModelScope.launch {
                mutableEvents.emit(MapEvent.OpenForecast(location))
            }
            return
        }

        val place = selectedPlace ?: return
        val location = PlaceLocation.fromSavedPlace(place)
        recentPlacesStore.recordOpened(location, favorites)

        viewModelScope.launch {
            mutableEvents.emit(MapEvent.OpenForecast(location))
        }
    }

    /**
     * The forecast of the place of the device, from the "My location" card: that of a favorite within reach, else
     * of the bare point, which Recent then lists by its coordinates.
     */
    fun openForecastAt(location: PlaceLocation) {
        val favorites = uiState.value.favoritePlaces
        val place = favorites.nearestWithinReach(location.latitude, location.longitude)
            ?: SavedPlace.fromCoordinates(latitude = location.latitude, longitude = location.longitude)
        val target = PlaceLocation.fromSavedPlace(place)
        recentPlacesStore.record(target, recentPlaceKind(target, isLaunchSite = false, favorites))
        viewModelScope.launch { mutableEvents.emit(MapEvent.OpenForecast(target)) }
    }

    /** A favorite of the list opens its forecast directly. */
    fun recordFavoriteOpened(place: SavedPlace) {
        recentPlacesStore.recordOpened(PlaceLocation.fromSavedPlace(place), listOf(place))
    }

    /** The forecast of a place of a received link, which opens without the map. */
    fun recordLinkedPlaceOpened(location: PlaceLocation) =
        recentPlacesStore.recordOpened(location, uiState.value.favoritePlaces)

    fun clearRecentPlaces() = recentPlacesStore.clear()

    fun updateDeviceLocation(location: PlaceLocation?) = deviceLocationState.update(location)

    suspend fun loadTranslations(site: ParaglidingLaunchSite, appLanguage: String): ParaglidingLaunchSite =
        launchSiteRepository.loadTranslatedSite(site, appLanguage)

    /**
     * The launch sites of the Launch sites sheet within [bounds]; none while launch sites are turned off.
     * Throws when they did not load, so that the sheet offers to try again.
     */
    suspend fun sheetLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        if (!userPreferences.showLaunchSites.value) return emptyList()
        return try {
            launchSiteRepository.getLaunchSitesOrFail(bounds).also { sheetLaunchSitesCache = it }
        } catch (throwable: CancellationException) {
            throw throwable
        } catch (throwable: Exception) {
            Timber.w(throwable, "Unable to load the launch sites of the sheet")
            throw throwable
        }
    }

    /**
     * A row of a sheet: selects its favorite, its launch site or the point, as the shared rule says, then opens
     * its forecast when [openForecast]. A launch site of the search carries only its id and point, so its details
     * load first, also while the map hides launch sites; without them the place opens as the point.
     */
    fun selectSheetPlace(row: PlaceSheetRow, openForecast: Boolean = false) {
        val selection = row.selection(sheetLaunchSitesCache + visibleLaunchSites.value)
        if (selection is SheetPlaceSelection.Point && row.searchedLaunchSiteId != null) {
            // The point shows at once; its site takes its place once loaded, unless another selection came first.
            selectFavoritePlace(selection.place)
            viewModelScope.launch {
                val site = row.findSearchedLaunchSite(launchSiteRepository::getLaunchSitesOrFail)
                if (selectedPlaceDraft.value != selection.place) return@launch
                if (site != null) selectLaunchSite(site)
                if (openForecast) openSelectedForecast()
            }
            return
        }
        when (selection) {
            is SheetPlaceSelection.Favorite -> selectFavoritePlace(selection.place)
            is SheetPlaceSelection.LaunchSite -> selectLaunchSite(selection.site)
            is SheetPlaceSelection.Point -> selectFavoritePlace(selection.place)
        }
        if (openForecast) openSelectedForecast()
    }

    /** The star of a sheet: saves the place as a favorite under its name. */
    fun addFavorite(location: PlaceLocation) {
        viewModelScope.launch {
            if (!placeRepository.saveFavoritePlace(location.toNewFavorite())) {
                mutableEvents.emit(MapEvent.FavoriteUpdateFailed)
            }
        }
    }

    /** Gives a favorite of the list of places another name. */
    fun renameFavorite(place: SavedPlace, name: String) {
        viewModelScope.launch {
            if (!placeRepository.saveFavoritePlace(place.copy(name = name, isFavorite = true))) {
                mutableEvents.emit(MapEvent.FavoriteUpdateFailed)
            }
        }
    }

    /** Deletes a favorite of the list of places, after its question. */
    fun deleteFavorite(place: SavedPlace) {
        viewModelScope.launch {
            if (!placeRepository.deleteFavorite(place.id)) mutableEvents.emit(MapEvent.FavoriteUpdateFailed)
        }
    }

    fun addManualFavorite(place: SavedPlace) {
        val favoritePlace = place.copy(isFavorite = true)
        val previousPlace = selectedPlaceDraft.value
        val previousLaunchSite = selectedLaunchSiteDraft.value
        selectedLaunchSiteDraft.value = null
        selectedPlaceDraft.value = favoritePlace
        viewModelScope.launch {
            if (!placeRepository.saveFavoritePlace(favoritePlace)) {
                // Undo the optimistic selection unless the user has moved on since.
                if (selectedPlaceDraft.compareAndSet(favoritePlace, previousPlace)) {
                    selectedLaunchSiteDraft.value = previousLaunchSite
                }
                mutableEvents.emit(MapEvent.FavoriteUpdateFailed)
            }
        }
    }

    fun saveCameraPosition(latitude: Double, longitude: Double, zoom: Double) {
        lastCamera = MapCameraData(latitude = latitude, longitude = longitude, zoom = zoom)
        mapCameraStore.write(
            MapCameraPosition(
                latitude = latitude,
                longitude = longitude,
                zoom = zoom,
            ),
        )
    }

    fun selectMapLayer(layer: MapLayerPreference) {
        userPreferences.selectMapLayer(layer)
    }

    fun loadLaunchSitesForVisibleBounds(
        north: Double,
        south: Double,
        west: Double,
        east: Double,
        zoom: Double,
    ) {
        if (!userPreferences.showLaunchSites.value) {
            clearLaunchSites(clearSelection = true)
            return
        }

        val bounds = LaunchSiteBounds.normalizedForMap(
            north = north,
            south = south,
            west = west,
            east = east,
            zoom = zoom,
        )
        if (bounds == null) {
            clearLaunchSites(clearSelection = false)
            return
        }

        if (
            !shouldRequestLaunchSites(
                showLaunchSites = userPreferences.showLaunchSites.value,
                boundsKey = bounds.key,
                lastBoundsKey = lastLaunchSiteBoundsKey,
            )
        ) {
            return
        }
        lastLaunchSiteBoundsKey = bounds.key

        launchSiteLoadJob?.cancel()
        launchSiteLoadJob = viewModelScope.launch {
            try {
                showLaunchSites(bounds)
            } catch (throwable: CancellationException) {
                throw throwable
            } catch (throwable: Exception) {
                if (lastLaunchSiteBoundsKey == bounds.key) {
                    lastLaunchSiteBoundsKey = null
                }
                Timber.w(throwable, "Unable to load launch sites")
            }
        }
    }

    /** Shows what loads. The rest, without network and a local copy, follows once the network is back. */
    private suspend fun showLaunchSites(bounds: LaunchSiteBounds) {
        suspend fun load(): Boolean {
            val loaded = launchSiteRepository.loadLaunchSites(bounds)
            if (lastLaunchSiteBoundsKey == bounds.key) visibleLaunchSites.value = loaded.sites
            if (!loaded.isComplete) Timber.w("Not all launch sites of the map loaded")
            return loaded.isComplete
        }

        if (load()) return
        networkReturns.noteLoss()
        // Stay subscribed during the retry. Later failures need a real return before another request.
        networkReturns.watch(awaitIdle = ::awaitMapOnScreen).conflate().first {
            awaitMapOnScreen()
            load()
        }
    }

    /** [uiState] reads the launch sites only while the map shows. */
    private suspend fun awaitMapOnScreen() {
        visibleLaunchSites.subscriptionCount.first { it > 0 }
    }

    private fun clearLaunchSites(clearSelection: Boolean) {
        lastLaunchSiteBoundsKey = null
        launchSiteLoadJob?.cancel()
        launchSiteLoadJob = null
        visibleLaunchSites.value = emptyList()
        if (clearSelection) {
            selectedLaunchSiteDraft.value = null
        }
    }

    private fun loadCameraPosition(): MapCameraData? {
        val position = mapCameraStore.read() ?: return null
        return MapCameraData(
            latitude = position.latitude,
            longitude = position.longitude,
            zoom = position.zoom,
        )
    }
}

private data class MapPreferences(
    val mapLayer: MapLayerPreference,
    val showLaunchSites: Boolean,
    val startWithFavorites: Boolean,
)

internal fun shouldRequestLaunchSites(
    showLaunchSites: Boolean,
    boundsKey: String,
    lastBoundsKey: String?,
): Boolean {
    return showLaunchSites && boundsKey != lastBoundsKey
}

private const val COLOCATED_SELECTED_LAUNCH_SITE_THRESHOLD_METERS = 30.0

private fun SavedPlace.matchingLaunchSite(
    launchSites: List<ParaglidingLaunchSite>,
): ParaglidingLaunchSite? {
    if (!isFavorite) return null
    return launchSites.firstOrNull { launchSite ->
        isNearby(
            lat = launchSite.latitude,
            lon = launchSite.longitude,
            thresholdMeters = COLOCATED_SELECTED_LAUNCH_SITE_THRESHOLD_METERS,
        )
    }
}
