package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.FIRST_LATER_DAY_INDEX
import com.cloudbasepredictor.data.forecast.FORECAST_CACHE_RETENTION_MILLIS
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastLoadController
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.forecast.expiresAtMillis
import com.cloudbasepredictor.data.forecast.firstShownDateAt
import com.cloudbasepredictor.data.forecast.forecastAge
import com.cloudbasepredictor.data.forecast.forecastClock
import com.cloudbasepredictor.data.forecast.forecastLoadController
import com.cloudbasepredictor.data.forecast.isOutdatedFor
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.forecast.nextLocalMidnightMillis
import com.cloudbasepredictor.data.forecast.refreshAtMillis
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.network.NetworkReturns
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.places.PlacesOverviewController
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.resolveForecastPlace
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.places.recordOpened
import com.cloudbasepredictor.ui.text.AndroidForecastTexts
import com.cloudbasepredictor.ui.text.AppStringResources
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class ForecastViewModel(
    private val forecastRepository: ForecastRepository,
    private val placeRepository: PlaceRepository,
    private val forecastModeRepository: ForecastModeRepository,
    private val userPreferences: UserPreferences,
    private val forecastViewportRepository: ForecastViewportRepository,
    private val stuveHours: StuveHourStore,
    private val foehnStates: FoehnStateSource,
    stringResources: AppStringResources,
    private val clock: AppClock,
    /** Lasts as long as the forecast is open, also when Android ends the app in the background. */
    @Assisted savedState: SavedStateHandle,
    placesOverviewSource: PlacesOverviewSource,
    /** Where the map last saw the device, for the distances of the list of places. */
    deviceLocationState: DeviceLocationState,
    val terrainMessages: TerrainMessages,
    private val recentPlaces: RecentPlacesStore,
    networkConnection: NetworkConnection,
) : ViewModel() {
    /** The day the user chose as a calendar date, or null for today; see [selectedDayIndex]. */
    private val selectedDate = savedState.getMutableStateFlow<String?>("selected_date", null)
    private val chartViewport = MutableStateFlow(
        ForecastChartViewport(
            visibleTopAltitudeKm = forecastViewportRepository.visibleTopAltitudeKm.value,
        ),
    )
    /** The hour chosen for the place on screen; [stuveHours] keeps it. */
    private val stuveHour = MutableStateFlow(ForecastLink.DEFAULT_HOUR)
    private val mapPanelExpanded = savedState.getMutableStateFlow("map_panel_expanded", false)

    /** True when the user left the map below the charts open. */
    val isMapPanelExpanded: StateFlow<Boolean> = mapPanelExpanded.asStateFlow()

    private val placeLocation = MutableStateFlow<PlaceLocation?>(null)

    /** What the load controller of the current target shows. */
    private val targetLoad = MutableStateFlow(TargetLoad(ForecastLoadTarget(null, ForecastModel.BEST_MATCH)))

    /** The last refresh the user asked for; only the target it was asked for runs it. */
    private val userRefresh = MutableStateFlow<UserRefresh?>(null)
    private var handledRefresh = 0L

    private val _networkErrorEvent = MutableSharedFlow<ForecastLoadError>(extraBufferCapacity = 1)

    /** Emits why a refresh that the user asked for failed. */
    val networkErrorEvent: SharedFlow<ForecastLoadError> = _networkErrorEvent

    private val _favoriteUpdateFailedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when saving or removing a favorite could not be stored. */
    val favoriteUpdateFailedEvent: SharedFlow<Unit> = _favoriteUpdateFailedEvent

    /** True while the forecast screen is on display; nothing is refreshed without it. */
    private val isObserved = MutableStateFlow(false)
    private val textLocales = MutableStateFlow("")
    private val forecastTexts = AndroidForecastTexts(stringResources)

    private val forecastPlace: StateFlow<SavedPlace?> = placeLocation
        .map { location -> location?.toSavedPlace() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val favoritePlaces = placeRepository.observeFavoritePlaces().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    private val selectedPlace: StateFlow<SavedPlace?> = combine(
        placeLocation,
        favoritePlaces,
    ) { location, favorites ->
        location?.resolveForecastPlace(favorites)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null,
    )

    private val forecastTarget = combine(
        forecastPlace,
        userPreferences.forecastModel,
        forecastRepository.cacheGeneration,
    ) { place, model, generation ->
        ForecastLoadTarget(place = place, model = model, generation = generation)
    }.distinctUntilChanged { previous, current ->
        previous.place?.id == current.place?.id &&
            previous.model == current.model &&
            previous.generation == current.generation
    }

    /** True while the shown forecast lacks its terrain, see [runPlacesOverview]. */
    private val isTerrainMissing = MutableStateFlow(false)

    /** The shown forecast with its terrain; a change of the loading flags alone does not start it again. */
    private val observedForecast = targetLoad
        .map { load -> load.target to load.state.value }
        .distinctUntilChanged()
        .flatMapLatest { (target, snapshot) ->
            val place = target.place
            if (place == null || snapshot == null) {
                flowOf(ObservedForecast(target, snapshot = null))
            } else {
                forecastRepository.withTerrain(place, snapshot).map { ObservedForecast(target, it) }
            }
        }.onEach { isTerrainMissing.value = it.snapshot?.hourlyData?.isTerrainMissing == true }
        .runningReduce { previous, current ->
            if (current.dated == null) current.copy(dated = previous.dated) else current
        }

    /**
     * The observed forecast with the time, emitted again when the date or the freshness changes.
     * A forecast that got too old in memory is left out; its refresh goes on.
     */
    private val datedForecast = observedForecast.flatMapLatest { forecast ->
        val snapshot = forecast.snapshot
        val hourlyData = snapshot?.hourlyData
        if (hourlyData == null) {
            flowOf(DatedForecast(forecast, clock.nowMillis()))
        } else {
            val expiresAtMillis = snapshot.expiresAtMillis(forecast.target.model)
            val tooOldAtMillis = snapshot.updatedAtUtcMillis + FORECAST_CACHE_RETENTION_MILLIS + 1
            val laterDaysOutdatedAtMillis = snapshot.modelRun?.laterDaysOutdatedAtMillis ?: Long.MAX_VALUE
            forecastClock(clock::nowMillis) { now ->
                listOf(
                    expiresAtMillis,
                    laterDaysOutdatedAtMillis,
                    tooOldAtMillis,
                    hourlyData.nextLocalMidnightMillis(now),
                ).filter { it > now }.min()
            }
                .distinctUntilChangedBy { now ->
                    val model = forecast.target.model
                    listOf(
                        hourlyData.localDateAt(now),
                        snapshot.isOutdatedFor(model, dayIndex = 0, nowMillis = now),
                        snapshot.isOutdatedFor(model, dayIndex = FIRST_LATER_DAY_INDEX, nowMillis = now),
                        now >= tooOldAtMillis,
                    )
                }
                .map { now ->
                    DatedForecast(if (now >= tooOldAtMillis) forecast.copy(snapshot = null) else forecast, now)
                }
        }
    }

    private val chartContext = combine(
        forecastModeRepository.selectedMode,
        selectedDate,
        chartViewport,
        stuveHour,
    ) { mode, date, currentChartViewport, currentStuveHour ->
        ForecastChartContext(
            selectedForecastMode = mode,
            selectedDate = date,
            chartViewport = currentChartViewport,
            stuveHour = currentStuveHour,
        )
    }

    private val mapAndUnitPreferences = combine(
        userPreferences.mapLayer,
        userPreferences.unitPreset,
        userPreferences.displayUnits,
    ) { mapLayer, unitPreset, displayUnits ->
        MapAndUnitPreferences(
            mapLayer = mapLayer,
            unitPreset = unitPreset,
            displayUnits = displayUnits,
        )
    }

    /** The place id and model on screen now; a forecast or load state of another target is not shown. */
    private val shownTarget = combine(forecastPlace, userPreferences.forecastModel) { place, model ->
        place?.id to model
    }

    private val uiInputs = combine(
        combine(selectedPlace, shownTarget, ::Pair),
        datedForecast,
        chartContext,
        targetLoad.map { LoadFlags(it.target, it.state.isLoading, it.state.error) }.distinctUntilChanged(),
    ) { (place, shown), dated, currentChartContext, flags ->
        // The flows of a target switch arrive one after another. Until all of them are for the shown
        // place and model, nothing is emitted: the old target's forecast never shows under the new one.
        fun ForecastLoadTarget.isShown() = (this.place?.id to model) == shown
        if (!flags.target.isShown() || !dated.forecast.target.isShown()) return@combine null
        // The model label comes with the inputs: a later model switch must not label these charts.
        shown to ForecastUiInputs(
            place = place,
            snapshot = dated.forecast.snapshot,
            chartContext = currentChartContext,
            isLoading = flags.isLoading,
            error = flags.error,
            nowMillis = dated.nowMillis,
            firstDate = dated.forecast.dated?.hourlyData?.firstShownDateAt(dated.nowMillis),
            chartRequestedModel = dated.forecast.target.model,
        )
    }
        .filterNotNull()
        .onStart { isObserved.value = true }
        .onCompletion { isObserved.value = false }

    /** Foehn at the point of the forecast, with the id of its place; nothing is asked for outside the region. */
    private val foehn = placeLocation
        .map { location -> location?.toSavedPlace() }
        .distinctUntilChangedBy { it?.latitude to it?.longitude }
        .flatMapLatest { place ->
            val states = place?.let { foehnStates.observe(it.latitude, it.longitude) } ?: flowOf(null)
            states.map { state -> place?.id to state }
        }

    private val chartCache = ForecastChartCache()

    private val reducedUiState = combine(
        uiInputs,
        favoritePlaces,
        mapAndUnitPreferences,
        textLocales,
        foehn,
    ) { (shown, inputs), favorites, preferences, _, (foehnPlaceId, foehnState) ->
        val (shownPlaceId, currentModel) = shown
        reduceForecastUiState(
            // Until the foehn of a new place comes, there is none: that of the place before must not show.
            inputs = inputs.copy(foehn = foehnState.takeIf { foehnPlaceId == shownPlaceId }),
            selectedModel = currentModel,
            favoritePlaces = favorites,
            preferences = preferences,
            chartCache = chartCache,
            buildDayChip = { date, isToday -> buildForecastDayChip(date, isToday, forecastTexts) },
            buildSummary = { mode, place, days, dayIndex, today ->
                buildForecastSummary(forecastTexts, mode, place, days, dayIndex, today)
            },
        )
    }

    private val placesOverviewController = PlacesOverviewController(placesOverviewSource, clock::nowMillis)

    /** True while the list of places is open; only then, and while the screen is seen, it reads and loads. */
    private val isPlacesListShown = MutableStateFlow(false)

    /** True while the screen is started: with the app in the background nothing loads. */
    private val isScreenStarted = MutableStateFlow(false)

    private val networkReturns = NetworkReturns(networkConnection, clock.timeSource)

    /** The network is back; the forecast on screen loads once if it failed without it. */
    private val networkReturned = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** The list of places, with the time that tells which of its forecasts are out of date. */
    val placesOverview: StateFlow<ForecastPlacesOverview> = combine(
        placesOverviewController.state,
        forecastClock(clock::nowMillis) { now -> now + AGE_UPDATE_MILLIS },
        deviceLocationState.location,
    ) { state, _, device -> ForecastPlacesOverview(state, clock.nowMillis(), device) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ForecastPlacesOverview(PlacesOverviewState.EMPTY, clock.nowMillis()),
        )

    /** The age moves on every minute without preparing the charts again. */
    val uiState: StateFlow<ForecastUiState> = combine(
        reducedUiState,
        forecastClock(clock::nowMillis) { now -> now + AGE_UPDATE_MILLIS },
    ) { state, _ ->
        val fetchedAtMillis = (state as? ForecastReadyUiState)?.forecastUpdatedAtMillis
        if (fetchedAtMillis == null) state else state.copy(age = forecastAge(fetchedAtMillis, clock.nowMillis()))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ForecastLoadingUiState(),
    )

    init {
        viewModelScope.launch { runPlacesOverview() }
        viewModelScope.launch {
            isScreenStarted.collectLatest { isStarted ->
                if (!isStarted) {
                    // A loss and a return in the background can still let the running load fail after them.
                    if (targetLoad.value.state.isLoading) networkReturns.noteLoss()
                    return@collectLatest
                }
                // Waiting for a running load here, it starts no new one after the screen was left.
                networkReturns.watch(awaitIdle = { targetLoad.first { !it.state.isLoading } }).collect {
                    networkReturned.tryEmit(Unit)
                    foehnStates.retryAfterOffline()
                }
            }
        }
        viewModelScope.launch {
            var previousGeneration: ForecastCacheGeneration? = null
            forecastTarget
                // The screen leaves the old target at once: collectLatest below waits for the old load to
                // end, and its decoding and saving do not stop at cancellation.
                .onEach { target ->
                    val seed = target.place?.let { forecastRepository.peek(it, target.model) }
                    targetLoad.value = TargetLoad(target, ForecastLoadController.State(value = seed))
                }
                .collectLatest { target ->
                    val isNewGeneration = previousGeneration != null && previousGeneration != target.generation
                    previousGeneration = target.generation
                    val place = target.place
                    if (place != null) runTarget(target, place, waitForScreen = isNewGeneration)
                }
        }
    }

    /**
     * Loads and refreshes one place and model until the target changes or the view model is cleared.
     * The controller, with its failures and the wait the service named, lives as long as the target;
     * the first load does not wait for the screen, unless the data source changed or the caches were
     * cleared while it was hidden; automatic refreshes run only while the screen is shown.
     */
    private suspend fun runTarget(target: ForecastLoadTarget, place: SavedPlace, waitForScreen: Boolean) {
        val controller =
            forecastLoadController(forecastRepository, place, target.model, clock::nowMillis, clock.timeSource)
        targetLoad.value = TargetLoad(target, controller.state.value)
        coroutineScope {
            launch {
                controller.state.collect {
                    // A cancelled target, still finishing its load, must not show over the next one.
                    currentCoroutineContext().ensureActive()
                    // Before the state is out: a return that waits for the end of this load covers the failure.
                    if (it.error == ForecastLoadError.Offline && !it.isLoading) networkReturns.noteLoss()
                    targetLoad.value = TargetLoad(target, it)
                }
            }
            // Like the first load, it goes on when the screen is left meanwhile.
            launch { networkReturned.collect { controller.loadAfterOffline() } }
            launch { isObserved.collectLatest { observed -> if (observed) controller.runAutoRefresh() } }
            launch {
                userRefresh.filterNotNull()
                    .filter { it.placeId == place.id && it.model == target.model && it.number > handledRefresh }
                    .collect { request ->
                        handledRefresh = request.number
                        controller.refresh()?.let(_networkErrorEvent::tryEmit)
                    }
            }
            if (waitForScreen) isObserved.first { it }
            val shown = controller.state.value.value
            val now = clock.nowMillis()
            if (shown == null || now >= shown.refreshAtMillis(target.model, now)) controller.load()
        }
    }

    /**
     * While the list of places is open it reads the saved forecasts again when the places, the model or the
     * forecast on screen change or get their terrain, and every few minutes, so that the near places that got out
     * of date load. A new data source or cleared caches forget its forecasts.
     */
    private suspend fun runPlacesOverview() {
        val shownForecast = combine(targetLoad, isTerrainMissing) { load, isMissing ->
            load.state.value?.updatedAtUtcMillis to isMissing
        }.distinctUntilChanged()
        var previousGeneration: ForecastCacheGeneration? = null
        combine(
            combine(isPlacesListShown, isScreenStarted) { shown, started -> shown && started },
            combine(selectedPlace, favoritePlaces, ::Pair),
            userPreferences.forecastModel,
            forecastRepository.cacheGeneration,
            shownForecast,
        ) { shown, (place, favorites), model, generation, _ ->
            PlacesOverviewInputs(shown, place, favorites, model, generation)
        }.collectLatest { inputs ->
            if (previousGeneration != null && previousGeneration != inputs.generation) placesOverviewController.clear()
            previousGeneration = inputs.generation
            if (!inputs.isShown) return@collectLatest
            while (true) {
                placesOverviewController.show(inputs.place, inputs.favorites, inputs.model)
                delay(PLACES_OVERVIEW_READ_MILLIS)
            }
        }
    }

    /** The list of places opened (true) or closed. */
    fun setPlacesListShown(isShown: Boolean) {
        isPlacesListShown.value = isShown
    }

    /** The screen started (true) or stopped, such as when the app went to the background. */
    fun setScreenStarted(isStarted: Boolean) {
        isScreenStarted.value = isStarted
    }

    /** A tap on Load forecast in the list of places. */
    fun loadPlaceForecast(place: SavedPlace) {
        val model = userPreferences.forecastModel.value
        viewModelScope.launch { placesOverviewController.load(place, model) }
    }

    fun setPlaceLocation(location: PlaceLocation) {
        stuveHour.value = stuveHours.hourFor(location)
        placeLocation.value = location
    }

    /** Rebuilds the localized texts of the state after the app language changed. */
    fun setTextLocales(languageTags: String) {
        textLocales.value = languageTags
    }

    /** Selects the calendar day [date] (yyyy-MM-dd) of a day chip; all days of the model are loaded. */
    fun selectDay(date: String) {
        selectedDate.value = date
    }

    fun selectForecastMode(mode: ForecastMode) {
        forecastModeRepository.selectMode(mode)
    }

    fun updateChartTopAltitude(topAltitudeKm: Float) {
        chartViewport.update { currentViewport ->
            currentViewport.withVisibleTopAltitudeKm(topAltitudeKm)
        }
        forecastViewportRepository.setVisibleTopAltitudeKm(topAltitudeKm)
    }

    /** The list of places opens the forecast of [place]; moving the small map records nothing. */
    fun recordOpened(place: SavedPlace) {
        val favorites = favoritePlaces.value + listOfNotNull(place.takeIf { it.isFavorite })
        recentPlaces.recordOpened(PlaceLocation.fromSavedPlace(place), favorites)
    }

    fun savedStuveTopAltitude(): Float? = forecastViewportRepository.readStuveTopAltitudeKm()

    fun saveStuveTopAltitude(topAltitudeKm: Float) = forecastViewportRepository.saveStuveTopAltitudeKm(topAltitudeKm)

    fun selectFavoritePlace(place: SavedPlace) {
        setPlaceLocation(PlaceLocation.fromSavedPlace(place))
    }

    fun saveFavorite(name: String) {
        val place = selectedPlace.value ?: return
        viewModelScope.launch {
            val saved = placeRepository.saveFavoritePlace(
                place.copy(
                    name = name,
                    isFavorite = true,
                ),
            )
            if (!saved) _favoriteUpdateFailedEvent.tryEmit(Unit)
        }
    }

    fun deleteFavorite() {
        deleteFavorite(selectedPlace.value ?: return)
    }

    /** A favorite of the list of places, also one that is not on screen. */
    fun deleteFavorite(place: SavedPlace) {
        viewModelScope.launch {
            if (!placeRepository.deleteFavorite(place.id)) _favoriteUpdateFailedEvent.tryEmit(Unit)
        }
    }

    /** Gives a favorite of the list of places that is not on screen another name. */
    fun renameFavorite(place: SavedPlace, name: String) {
        viewModelScope.launch {
            val saved = placeRepository.saveFavoritePlace(place.copy(name = name, isFavorite = true))
            if (!saved) _favoriteUpdateFailedEvent.tryEmit(Unit)
        }
    }

    fun updateStuveHour(hour: Int) {
        val location = placeLocation.value ?: return
        stuveHours.choose(location, hour)
        stuveHour.value = stuveHours.hourFor(location)
    }

    fun setMapPanelExpanded(isExpanded: Boolean) {
        mapPanelExpanded.value = isExpanded
    }

    fun selectModel(model: ForecastModel) {
        userPreferences.selectForecastModel(model)
    }

    /**
     * A refresh the user asked for. It may come before the next automatic one, but not before the
     * time the service named; until then only the reason is repeated. It runs for the current place
     * and model only.
     */
    fun retryLoad() {
        foehnStates.retryFailed()
        // From another server than the forecast, which may be loading or have asked for a wait.
        placeLocation.value?.toSavedPlace()?.let { viewModelScope.launch { forecastRepository.askForTerrain(it) } }
        userRefresh.update { last ->
            UserRefresh(
                placeId = placeLocation.value?.toSavedPlace()?.id,
                model = userPreferences.forecastModel.value,
                number = (last?.number ?: 0) + 1,
            )
        }
    }

    @AssistedFactory
    @ViewModelAssistedFactoryKey(ForecastViewModel::class)
    @ContributesIntoMap(AppScope::class)
    fun interface Factory : ViewModelAssistedFactory {
        override fun create(extras: CreationExtras): ForecastViewModel = create(extras.createSavedStateHandle())

        fun create(savedState: SavedStateHandle): ForecastViewModel
    }
}

private const val AGE_UPDATE_MILLIS = 60_000L

/** How often the open list of places reads the saved forecasts again; reading downloads nothing. */
private const val PLACES_OVERVIEW_READ_MILLIS = 5 * 60_000L

private data class PlacesOverviewInputs(
    val isShown: Boolean,
    val place: SavedPlace?,
    val favorites: List<SavedPlace>,
    val model: ForecastModel,
    val generation: ForecastCacheGeneration,
)

private data class ForecastLoadTarget(
    val place: SavedPlace?,
    val model: ForecastModel,
    /** A new one makes the forecast shown before obsolete; null without a place. */
    val generation: ForecastCacheGeneration? = null,
)

private data class LoadFlags(
    val target: ForecastLoadTarget,
    val isLoading: Boolean,
    val error: ForecastLoadError?,
)

/** A refresh the user asked for while [placeId] and [model] were shown; [number] counts them. */
private data class UserRefresh(val placeId: String?, val model: ForecastModel, val number: Long)

private data class TargetLoad(
    val target: ForecastLoadTarget,
    val state: ForecastLoadController.State<ForecastSnapshot> = ForecastLoadController.State(),
)

private data class ObservedForecast(
    val target: ForecastLoadTarget,
    val snapshot: ForecastSnapshot?,
    /** The last forecast that told the time zone; it dates the days while the next one loads. */
    val dated: DatingForecast? = target.place?.id?.let { placeId ->
        snapshot?.hourlyData?.let { DatingForecast(placeId, it) }
    },
)

private data class DatingForecast(val placeId: String, val hourlyData: HourlyForecastData)

private data class DatedForecast(
    val forecast: ObservedForecast,
    val nowMillis: Long,
)
