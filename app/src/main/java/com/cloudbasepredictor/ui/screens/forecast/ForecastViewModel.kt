package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.FORECAST_CACHE_RETENTION_MILLIS
import com.cloudbasepredictor.data.forecast.ForecastModeRepository
import com.cloudbasepredictor.data.forecast.ForecastModelRepository
import com.cloudbasepredictor.data.forecast.MAX_FORECAST_DAYS
import com.cloudbasepredictor.data.forecast.ForecastViewportRepository
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.cloudbasepredictor.data.forecast.ForecastRefreshScheduler
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.expiresAtMillis
import com.cloudbasepredictor.data.forecast.firstShownDateAt
import com.cloudbasepredictor.data.forecast.refreshAtMillis
import com.cloudbasepredictor.data.forecast.RetryWait
import com.cloudbasepredictor.data.forecast.exposedForecastDayCount
import com.cloudbasepredictor.data.forecast.forecastAge
import com.cloudbasepredictor.data.forecast.forecastClock
import com.cloudbasepredictor.data.forecast.isoDateAfter
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.forecast.nextLocalMidnightMillis
import com.cloudbasepredictor.data.forecast.requestedForecastDaysForDayIndex
import com.cloudbasepredictor.data.forecast.selectedDayIndex
import com.cloudbasepredictor.data.forecast.toForecastLoadError
import com.cloudbasepredictor.data.forecast.withoutPastDays
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapLayerRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.time.AppClock
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.UnitSettingsRepository
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.resolveForecastPlace
import com.cloudbasepredictor.model.WeatherCode
import com.cloudbasepredictor.model.WeatherCondition
import com.cloudbasepredictor.ui.text.AppStringResources
import com.cloudbasepredictor.util.toFixedDecimalString
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactoryKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import timber.log.Timber

@OptIn(ExperimentalCoroutinesApi::class)
@AssistedInject
class ForecastViewModel(
    private val forecastRepository: ForecastRepository,
    private val placeRepository: PlaceRepository,
    private val forecastModeRepository: ForecastModeRepository,
    private val forecastModelRepository: ForecastModelRepository,
    private val forecastViewportRepository: ForecastViewportRepository,
    private val mapLayerRepository: MapLayerRepository,
    private val unitSettingsRepository: UnitSettingsRepository,
    private val stringResources: AppStringResources,
    private val clock: AppClock,
    /** Lasts as long as the forecast is open, also when Android ends the app in the background. */
    @Assisted savedState: SavedStateHandle,
) : ViewModel() {
    /** The day the user chose as a calendar date, or null for today; see [selectedDayIndex]. */
    private val selectedDate = savedState.getMutableStateFlow<String?>("selected_date", null)
    private val chartViewport = MutableStateFlow(
        ForecastChartViewport(
            visibleTopAltitudeKm = forecastViewportRepository.visibleTopAltitudeKm.value,
        ),
    )
    private val stuveHour = savedState.getMutableStateFlow("stuve_hour", 12)
    private val mapPanelExpanded = savedState.getMutableStateFlow("map_panel_expanded", false)

    /** True when the user left the map below the charts open. */
    val isMapPanelExpanded: StateFlow<Boolean> = mapPanelExpanded.asStateFlow()

    private val isLoading = MutableStateFlow(false)
    private val loadError = MutableStateFlow<ForecastLoadError?>(null)
    private var forecastLoadJob: Job? = null
    private var forecastLoadGeneration = 0
    private var loadingForecastDays = 0
    private val placeLocation = MutableStateFlow<PlaceLocation?>(null)

    private val _networkErrorEvent = MutableSharedFlow<ForecastLoadError>(extraBufferCapacity = 1)

    /** Emits why a refresh that the user asked for failed. */
    val networkErrorEvent: SharedFlow<ForecastLoadError> = _networkErrorEvent

    private val _favoriteUpdateFailedEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits when saving or removing a favorite could not be stored. */
    val favoriteUpdateFailedEvent: SharedFlow<Unit> = _favoriteUpdateFailedEvent

    private val refreshBackoff = MutableStateFlow(RefreshBackoff())

    /** True while the forecast screen is on display; nothing is refreshed without it. */
    private val isObserved = MutableStateFlow(false)
    private val textLocales = MutableStateFlow("")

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
        forecastModelRepository.selectedModel,
    ) { place, model ->
        ForecastLoadTarget(
            place = place,
            model = model,
        )
    }.distinctUntilChanged { previous, current ->
        previous.place?.id == current.place?.id && previous.model == current.model
    }

    private val observedForecast = forecastTarget.flatMapLatest { target ->
        val place = target.place
        if (place == null) {
            flowOf(ObservedForecast(target, snapshot = null))
        } else {
            forecastRepository.observeForecast(place.id, target.model)
                .map { snapshot -> ObservedForecast(target, snapshot) }
        }
    }.runningReduce { previous, current ->
        if (current.dated == null) current.copy(dated = previous.dated) else current
    }

    /** What [observedForecast] emitted last. */
    private var latestForecast = ObservedForecast(ForecastLoadTarget(null, ForecastModel.BEST_MATCH), snapshot = null)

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
            forecastClock(clock::nowMillis) { now ->
                listOf(expiresAtMillis, tooOldAtMillis, hourlyData.nextLocalMidnightMillis(now))
                    .filter { it > now }.min()
            }
                .distinctUntilChangedBy { now ->
                    val isStale = now >= snapshot.refreshAtMillis(forecast.target.model, now)
                    Triple(hourlyData.localDateAt(now), isStale, now >= tooOldAtMillis)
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
        mapLayerRepository.selectedLayer,
        unitSettingsRepository.unitPreset,
        unitSettingsRepository.displayUnits,
    ) { mapLayer, unitPreset, displayUnits ->
        MapAndUnitPreferences(
            mapLayer = mapLayer,
            unitPreset = unitPreset,
            displayUnits = displayUnits,
        )
    }

    private val uiInputs = combine(
        selectedPlace,
        datedForecast,
        chartContext,
        isLoading,
        loadError,
    ) { place, dated, currentChartContext, loading, currentError ->
        ForecastUiInputs(
            place = place,
            snapshot = dated.forecast.snapshot,
            chartContext = currentChartContext,
            isLoading = loading,
            error = currentError,
            nowMillis = dated.nowMillis,
            firstDate = dated.forecast.dated?.hourlyData?.firstShownDateAt(dated.nowMillis),
            chartRequestedModel = dated.forecast.target.model,
        )
    }
        .onStart { isObserved.value = true }
        .onCompletion { isObserved.value = false }

    private val reducedUiState = combine(
        uiInputs,
        forecastModelRepository.selectedModel,
        favoritePlaces,
        mapAndUnitPreferences,
        textLocales,
    ) { inputs, currentModel, favorites, preferences, _ ->
        reduceForecastUiState(
            inputs = inputs,
            selectedModel = currentModel,
            favoritePlaces = favorites,
            preferences = preferences,
            buildDayChip = { date, isToday -> buildDayChip(stringResources, date, isToday) },
            buildSummary = { mode, place, days, dayIndex, today ->
                buildForecastText(
                    resources = stringResources,
                    mode = mode,
                    place = place,
                    days = days,
                    selectedDayIndex = dayIndex,
                    today = today,
                )
            },
        )
    }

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
        viewModelScope.launch {
            forecastTarget
                .collect { target ->
                    val place = target.place
                    val model = target.model
                    loadError.value = null
                    refreshBackoff.value = RefreshBackoff()

                    if (place == null) {
                        cancelForecastLoad()
                        return@collect
                    }

                    val requiredForecastDays = requiredForecastDays(place, model)
                    if (forecastRepository.isCached(
                            placeId = place.id,
                            model = model,
                            minimumForecastDays = requiredForecastDays,
                        )
                    ) {
                        cancelForecastLoad()
                        return@collect
                    }

                    startForecastLoad(
                        place = place,
                        model = model,
                        forecastDays = requiredForecastDays,
                    )
                }
        }

        viewModelScope.launch {
            combine(observedForecast.onEach { latestForecast = it }, refreshBackoff, isObserved, ::Triple)
                .collectLatest { (refreshTarget, backoff, observed) ->
                    if (observed) scheduleRefreshForSnapshot(refreshTarget, backoff)
                }
        }
    }

    fun setPlaceLocation(location: PlaceLocation) {
        placeLocation.value = location
    }

    /** Rebuilds the localized texts of the state after the app language changed. */
    fun setTextLocales(languageTags: String) {
        textLocales.value = languageTags
    }

    /** Selects the calendar day [date] (yyyy-MM-dd) of a day chip. */
    fun selectDay(date: String) {
        // Ignore re-taps on the already-selected day so we don't cancel and restart an
        // in-flight load (the day picker stays interactive during loading).
        if (date != selectedDate.value) {
            selectedDate.value = date
            forecastPlace.value?.let(::loadForecastForSelectedDay)
        }
    }

    /** How many days a download needs from the first shown day to reach the selected one. */
    private fun requiredForecastDays(place: SavedPlace, model: ForecastModel): Int {
        val latest = latestForecast
        val now = clock.nowMillis()
        // After a restart no place has been shown yet, and the date in UTC stands in.
        val firstDate = latest.dated?.hourlyData?.firstShownDateAt(now) ?: isoDateOfEpochDay(now.floorDiv(DAY_MILLIS))
        val dayIndex = selectedDayIndex(selectedDate.value, firstDate)
        // The date is not from this place, which can still be on the day before.
        val margin = if (dayIndex > 0 && latest.dated?.placeId != place.id) 1 else 0
        val resolvedModel = latest.snapshot?.resolvedModel
            ?.takeIf { latest.target.place?.id == place.id && latest.target.model == model }
        return requestedForecastDaysForDayIndex(
            dayIndex = dayIndex + margin,
            maxForecastDays = (resolvedModel ?: model).visibleForecastDays(),
        )
    }

    /** Downloads more days unless the selected one is there, on its way, or must wait for the next retry. */
    private fun loadForecastForSelectedDay(place: SavedPlace) {
        val model = forecastModelRepository.selectedModel.value
        val requiredForecastDays = requiredForecastDays(place, model)
        val isShown = latestForecast.takeIf { it.target.place?.id == place.id && it.target.model == model }
            ?.snapshot?.hourlyData?.dailyForecasts.orEmpty().any { it.date == selectedDate.value }
        val isOnItsWay = isLoading.value && loadingForecastDays >= requiredForecastDays
        val mustWait = refreshBackoff.value.wait.isRunning()
        val isMissing = !isShown && !isOnItsWay && !forecastRepository.isCached(place.id, model, requiredForecastDays)
        if (isMissing && !mustWait) {
            startForecastLoad(
                place = place,
                model = model,
                forecastDays = requiredForecastDays,
            )
        }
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

    fun updateForecastLocation(latitude: Double, longitude: Double) {
        setPlaceLocation(PlaceLocation(latitude = latitude, longitude = longitude))
    }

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
        val place = selectedPlace.value ?: return
        viewModelScope.launch {
            if (!placeRepository.deleteFavorite(place.id)) _favoriteUpdateFailedEvent.tryEmit(Unit)
        }
    }

    fun updateStuveHour(hour: Int) {
        stuveHour.value = hour.coerceIn(6, 22)
    }

    fun setMapPanelExpanded(isExpanded: Boolean) {
        mapPanelExpanded.value = isExpanded
    }

    fun selectModel(model: ForecastModel) {
        forecastModelRepository.selectModel(model)
    }

    /**
     * A refresh the user asked for. It may come before the next automatic one, but not before the
     * time the service named; until then only the reason is repeated.
     */
    fun retryLoad() {
        val place = forecastPlace.value ?: return
        val error = loadError.value
        if (error != null && refreshBackoff.value.serverWait.isRunning()) {
            _networkErrorEvent.tryEmit(error)
            return
        }
        val model = forecastModelRepository.selectedModel.value
        val requiredForecastDays = requiredForecastDays(place, model)
        startForecastLoad(
            place = place,
            model = model,
            forecastDays = requiredForecastDays,
            forceRefresh = true,
            isRequestedByUser = true,
        )
    }

    private fun startForecastLoad(
        place: SavedPlace,
        model: ForecastModel,
        forecastDays: Int,
        forceRefresh: Boolean = false,
        isRequestedByUser: Boolean = false,
    ): Job {
        val generation = ++forecastLoadGeneration
        forecastLoadJob?.cancel()
        isLoading.value = true
        loadingForecastDays = forecastDays
        val job = viewModelScope.launch {
            Timber.i(
                "Loading forecast: model=%s days=%d forceRefresh=%b",
                model.apiName,
                forecastDays,
                forceRefresh,
            )
            try {
                loadForecastWindow(
                    place = place,
                    model = model,
                    forecastDays = forecastDays,
                    forceRefresh = forceRefresh,
                    isRequestedByUser = isRequestedByUser,
                )
                Timber.i(
                    "Forecast load finished: model=%s days=%d",
                    model.apiName,
                    forecastDays,
                )
            } catch (throwable: CancellationException) {
                Timber.i("Forecast load cancelled: model=%s", model.apiName)
                throw throwable
            } finally {
                if (generation == forecastLoadGeneration) {
                    isLoading.value = false
                }
            }
        }
        forecastLoadJob = job
        return job
    }

    private fun cancelForecastLoad() {
        forecastLoadGeneration++
        forecastLoadJob?.cancel()
        forecastLoadJob = null
        isLoading.value = false
    }

    private suspend fun loadForecastWindow(
        place: SavedPlace,
        model: ForecastModel,
        forecastDays: Int,
        forceRefresh: Boolean,
        isRequestedByUser: Boolean,
    ) {
        runCatching {
            forecastRepository.loadForecast(
                place = place,
                forceRefresh = forceRefresh,
                model = model,
                forecastDays = forecastDays,
            )
        }.onSuccess {
            // A download that is already stale backs off like a failure instead of reloading in a loop.
            val isCurrent = forecastRepository.isCached(place.id, model, minimumForecastDays = 1)
            loadError.value = null
            refreshBackoff.value = if (isCurrent) RefreshBackoff() else nextBackoff(error = null)
        }.onFailure { throwable ->
            // An Error, such as OutOfMemoryError, is not a load failure: it must reach the crash report.
            if (throwable is CancellationException || throwable is Error) {
                throw throwable
            }
            val error = throwable.toForecastLoadError()
            Timber.e(
                throwable,
                "Forecast load failed: model=%s days=%d forceRefresh=%b",
                model.apiName,
                forecastDays,
                forceRefresh,
            )
            loadError.value = error
            refreshBackoff.value = nextBackoff(error)
            if (isRequestedByUser) _networkErrorEvent.tryEmit(error)
        }
    }

    private fun nextBackoff(error: ForecastLoadError?): RefreshBackoff {
        val failures = refreshBackoff.value.failures + 1
        fun wait(millis: Long) = RetryWait(millis, clock::nowMillis, clock.timeSource)
        return RefreshBackoff(
            failures = failures,
            wait = wait(ForecastRefreshScheduler.retryDelayMillis(failures, error)),
            serverWait = error?.retryAfterMillis?.let(::wait),
        )
    }

    private suspend fun scheduleRefreshForSnapshot(
        refreshTarget: ObservedForecast,
        backoff: RefreshBackoff,
    ) {
        val target = refreshTarget.target
        val place = target.place ?: return
        val snapshot = refreshTarget.snapshot ?: return
        val failures = backoff.failures
        val refreshAtMillis = { now: Long ->
            backoff.wait?.let { now + it.remainingMillis } ?: snapshot.refreshAtMillis(target.model, now)
        }
        ForecastRefreshScheduler(clock::nowMillis).refreshWhenDue(refreshAtMillis) {
            if (isLoading.value) return@refreshWhenDue false
            val requiredForecastDays = requiredForecastDays(place, target.model)
            if (failures == 0 && forecastRepository.isCached(
                    placeId = place.id,
                    model = target.model,
                    minimumForecastDays = requiredForecastDays,
                )
            ) {
                return@refreshWhenDue true
            }
            val loadJob = startForecastLoad(
                place = place,
                model = target.model,
                forecastDays = requiredForecastDays,
                forceRefresh = failures > 0,
            )
            loadJob.join()
            !loadJob.isCancelled && loadError.value == null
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
private const val DAY_MILLIS = 86_400_000L

internal data class ForecastChartContext(
    val selectedForecastMode: ForecastMode,
    /** The selected calendar date (yyyy-MM-dd), or null for today. */
    val selectedDate: String?,
    val chartViewport: ForecastChartViewport,
    val stuveHour: Int = 12,
)

internal data class ForecastUiInputs(
    val place: SavedPlace?,
    val snapshot: ForecastSnapshot?,
    val chartContext: ForecastChartContext,
    val isLoading: Boolean,
    val error: ForecastLoadError?,
    val nowMillis: Long,
    /** The first day shown, or that of the last forecast known while another one is loading. */
    val firstDate: String? = snapshot?.hourlyData?.firstShownDateAt(nowMillis),
    val chartRequestedModel: ForecastModel? = null,
) {
    val selectedDayIndex: Int
        get() = firstDate?.let { selectedDayIndex(chartContext.selectedDate, it) } ?: 0
    val selectedDate: String?
        get() = firstDate?.let { isoDateAfter(it, selectedDayIndex) }
}

internal data class MapAndUnitPreferences(
    val mapLayer: MapLayerPreference,
    val unitPreset: UnitPreset,
    val displayUnits: DisplayUnits,
)

/**
 * Pure state reduction for the forecast screen. Extracted from the [ForecastViewModel.uiState]
 * `combine` so the branching (no-place, stale-cache preservation, loading, incomplete data,
 * day-index coercion and the ready happy path) is unit-testable without constructing the view
 * model or touching Android/coroutine machinery. Mirrors the map module's `shouldRequestLaunchSites`.
 *
 * Days that are over at the forecast location are dropped here, so index 0 is the first day that
 * can still be flown. [buildDayChip] and [buildSummary] resolve the localized texts; callers pass
 * resource-backed implementations in production and plain lambdas in tests.
 */
@Suppress("LongParameterList")
internal fun reduceForecastUiState(
    inputs: ForecastUiInputs,
    selectedModel: ForecastModel,
    favoritePlaces: List<SavedPlace>,
    preferences: MapAndUnitPreferences,
    buildDayChip: (date: String, isToday: Boolean) -> ForecastDayChipUiModel,
    buildSummary: (
        mode: ForecastMode,
        place: SavedPlace,
        days: List<DailyForecast>,
        dayIndex: Int,
        today: String,
    ) -> String,
): ForecastUiState {
    val chartContext = inputs.chartContext
    val place = inputs.place
        ?: return ForecastNoPlaceUiState(
            selectedForecastMode = chartContext.selectedForecastMode,
            selectedDayIndex = inputs.selectedDayIndex,
            selectedModel = selectedModel,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
        )

    return reduceReadyState(inputs, place, selectedModel, favoritePlaces, preferences, buildDayChip, buildSummary)
        ?: reduceStateWithoutForecast(inputs, place, selectedModel, favoritePlaces, preferences)
}

/** The state with charts, or null when there is nothing to draw for the selected day. */
@Suppress("LongParameterList")
private fun reduceReadyState(
    inputs: ForecastUiInputs,
    place: SavedPlace,
    selectedModel: ForecastModel,
    favoritePlaces: List<SavedPlace>,
    preferences: MapAndUnitPreferences,
    buildDayChip: (date: String, isToday: Boolean) -> ForecastDayChipUiModel,
    buildSummary: (ForecastMode, SavedPlace, List<DailyForecast>, Int, String) -> String,
): ForecastReadyUiState? {
    val chartContext = inputs.chartContext
    val snapshot = inputs.snapshot
    val hourlyData = snapshot?.hourlyData?.withoutPastDays(inputs.nowMillis)
        ?.takeIf { it.dailyForecasts.isNotEmpty() }
        ?: return null
    val days = hourlyData.dailyForecasts
    val today = hourlyData.localDateAt(inputs.nowMillis)
    val dayChips = buildDisplayedDayChips(
        loadedDays = days,
        today = today,
        displayedDayCount = exposedForecastDayCount(
            loadedForecastDays = days.size,
            selectedDayIndex = inputs.selectedDayIndex,
            maxForecastDays = (snapshot.resolvedModel ?: selectedModel).visibleForecastDays(),
        ),
        buildDayChip = buildDayChip,
    )
    val dayIndex = inputs.selectedDayIndex.coerceIn(dayChips.indices)
    return buildForecastReadyUiStateOrNull(
        ForecastRenderInput(
            hourlyData = hourlyData,
            place = place,
            requestedModel = selectedModel,
            resolvedModel = snapshot.resolvedModel,
            selectedForecastMode = chartContext.selectedForecastMode,
            selectedDayIndex = dayIndex,
            stuveHour = chartContext.stuveHour,
            chartViewport = chartContext.chartViewport,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
            fetchedAtMillis = snapshot.updatedAtUtcMillis,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            isStale = inputs.nowMillis >=
                snapshot.refreshAtMillis(inputs.chartRequestedModel ?: selectedModel, inputs.nowMillis),
            refreshError = inputs.error,
            dayChips = dayChips,
            forecastText = buildSummary(chartContext.selectedForecastMode, place, days, dayIndex, today),
        ),
    )?.copy(
        isRefreshing = inputs.isLoading,
        chartRequestedModel = inputs.chartRequestedModel,
    )
}

/** The selected day is on its way, or loading it failed, or its data has a gap. */
private fun reduceStateWithoutForecast(
    inputs: ForecastUiInputs,
    place: SavedPlace,
    selectedModel: ForecastModel,
    favoritePlaces: List<SavedPlace>,
    preferences: MapAndUnitPreferences,
): ForecastUiState {
    val dayIndex = inputs.selectedDayIndex
    return if (inputs.isLoading || (inputs.snapshot == null && inputs.error == null)) {
        ForecastLoadingUiState(
            selectedPlace = place,
            selectedForecastMode = inputs.chartContext.selectedForecastMode,
            selectedDayIndex = dayIndex,
            selectedDate = inputs.selectedDate,
            selectedModel = selectedModel,
            resolvedModel = inputs.snapshot?.resolvedModel,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
        )
    } else {
        ForecastErrorUiState(
            error = inputs.error ?: ForecastLoadError.InvalidData,
            selectedPlace = place,
            selectedForecastMode = inputs.chartContext.selectedForecastMode,
            selectedDayIndex = dayIndex,
            selectedDate = inputs.selectedDate,
            selectedModel = selectedModel,
            resolvedModel = inputs.snapshot?.resolvedModel,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
        )
    }
}

private data class ForecastLoadTarget(
    val place: SavedPlace?,
    val model: ForecastModel,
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

/**
 * No automatic refresh starts before the end of [wait] after [failures] in a row, and none at all
 * before the end of [serverWait], the time the service asked for.
 */
private data class RefreshBackoff(
    val failures: Int = 0,
    val wait: RetryWait? = null,
    val serverWait: RetryWait? = null,
)

private fun RetryWait?.isRunning(): Boolean = this != null && remainingMillis > 0

/**
 * Builds the localized forecast summary from Android string resources. Pure: it depends only on
 * the injected [AppStringResources], so it is unit-testable with a fake resolver.
 *
 * Temperatures use the app-wide Celsius convention (matching the shared `buildForecastSummary`
 * and the Stuve chart axes); the value is formatted via [toFixedDecimalString] rather than a
 * `Locale.US` pattern so it no longer bypasses i18n.
 */
internal fun buildForecastText(
    resources: AppStringResources,
    mode: ForecastMode,
    place: SavedPlace,
    days: List<DailyForecast>,
    selectedDayIndex: Int,
    today: String,
): String {
    val selectedDay = days.getOrNull(selectedDayIndex)
        ?: return when (mode) {
            ForecastMode.THERMIC ->
                resources.getString(R.string.forecast_summary_pending_thermic, place.name)
            ForecastMode.STUVE ->
                resources.getString(R.string.forecast_summary_pending_stuve, place.name)
            ForecastMode.WIND ->
                resources.getString(R.string.forecast_summary_pending_wind, place.name)
            ForecastMode.CLOUD ->
                resources.getString(R.string.forecast_summary_pending_cloud, place.name)
        }

    val weatherLabel = localizedWeatherLabel(resources, selectedDay.weatherCode)
    val dayTitle = if (selectedDay.date == today) {
        resources.getString(R.string.forecast_summary_today)
    } else {
        selectedDay.date
    }

    return when (mode) {
        ForecastMode.THERMIC -> resources.getString(
            R.string.forecast_summary_thermic,
            dayTitle,
            place.name,
            weatherLabel,
            formatTemperature(resources, selectedDay.maxTemperatureCelsius),
            formatTemperature(resources, selectedDay.minTemperatureCelsius),
        )
        ForecastMode.STUVE -> resources.getString(
            R.string.forecast_summary_stuve,
            dayTitle,
            place.name,
            weatherLabel,
        )
        ForecastMode.WIND -> resources.getString(
            R.string.forecast_summary_wind,
            dayTitle,
            place.name,
            weatherLabel,
        )
        ForecastMode.CLOUD -> resources.getString(
            R.string.forecast_summary_cloud,
            dayTitle,
            place.name,
            weatherLabel,
        )
    }
}

private fun localizedWeatherLabel(resources: AppStringResources, weatherCode: Int): String {
    val resourceId = when (WeatherCode.condition(weatherCode)) {
        WeatherCondition.CLEAR_SKY -> R.string.weather_clear_sky
        WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
        WeatherCondition.FOG -> R.string.weather_fog
        WeatherCondition.DRIZZLE -> R.string.weather_drizzle
        WeatherCondition.RAIN -> R.string.weather_rain
        WeatherCondition.SNOW -> R.string.weather_snow
        WeatherCondition.RAIN_SHOWERS -> R.string.weather_rain_showers
        WeatherCondition.SNOW_SHOWERS -> R.string.weather_snow_showers
        WeatherCondition.THUNDERSTORM -> R.string.weather_thunderstorm
        WeatherCondition.UNKNOWN -> R.string.weather_unknown
    }
    return resources.getString(resourceId)
}

internal fun buildDayChip(
    resources: AppStringResources,
    date: String,
    isToday: Boolean,
) = ForecastDayChipUiModel(
    title = if (isToday) resources.getString(R.string.forecast_summary_today) else resources.formatWeekday(date),
    subtitle = resources.formatDayMonth(date),
    date = date,
)

/** The loaded days, then the following dates that a tap would load. */
private fun buildDisplayedDayChips(
    loadedDays: List<DailyForecast>,
    today: String,
    displayedDayCount: Int,
    buildDayChip: (date: String, isToday: Boolean) -> ForecastDayChipUiModel,
): List<ForecastDayChipUiModel> {
    val loadedDates = loadedDays.map { it.date }.take(displayedDayCount)
    val lastEpochDay = epochDayOfIsoDate(loadedDates.last())
    val followingDates = if (lastEpochDay == null) {
        emptyList()
    } else {
        (1..displayedDayCount - loadedDates.size).map { offset -> isoDateOfEpochDay(lastEpochDay + offset) }
    }
    return (loadedDates + followingDates).map { date -> buildDayChip(date, date == today) }
}

private fun formatTemperature(resources: AppStringResources, valueCelsius: Double): String {
    return resources.getString(
        R.string.forecast_summary_temperature_celsius,
        valueCelsius.toFixedDecimalString(1),
    )
}

private fun ForecastModel.visibleForecastDays(): Int {
    return availableForecastDays.coerceAtMost(MAX_FORECAST_DAYS)
}
