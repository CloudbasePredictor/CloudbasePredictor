@file:Suppress("FunctionNaming", "LongParameterList", "SwallowedException", "TooManyFunctions")

package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.forecast.DEFAULT_TOP_ALTITUDE_KM
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.web.map.rememberWebRestingMapLoader
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartCache
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastErrorUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastLoadingUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastScaffold
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenActions
import com.cloudbasepredictor.ui.screens.forecast.ForecastUiState
import com.cloudbasepredictor.ui.screens.forecast.LocalForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.formatForecastDayMonth
import com.cloudbasepredictor.ui.screens.forecast.StuveAltitudeZoom
import com.cloudbasepredictor.ui.screens.forecast.rememberStuveAltitudeZoom
import com.cloudbasepredictor.ui.screens.forecast.views.forecastWheelZoom
import com.cloudbasepredictor.web.UnavailableDay
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.ui.panes.VisiblePanes
import com.cloudbasepredictor.ui.panes.forecastControls
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.presentation.LocalWindowLayout
import com.cloudbasepredictor.web.favorites.WebShareFavoritesDialog
import com.cloudbasepredictor.web.movedTo
import com.cloudbasepredictor.web.preview.WebPreviewData
import com.cloudbasepredictor.web.showLatest
import com.cloudbasepredictor.web.unavailableDay
import com.cloudbasepredictor.web.withSelectedDate
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastLoadController
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.forecast.forecastClock
import com.cloudbasepredictor.data.forecast.hasRequiredForecastInputs
import com.cloudbasepredictor.data.forecast.FIRST_LATER_DAY_INDEX
import com.cloudbasepredictor.data.forecast.FORECAST_CACHE_RETENTION_MILLIS
import com.cloudbasepredictor.data.forecast.firstShownDateAt
import com.cloudbasepredictor.data.forecast.forecastAge
import com.cloudbasepredictor.data.forecast.forecastLoadController
import com.cloudbasepredictor.data.forecast.isForecastTooOld
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.forecast.nextLocalMidnightMillis
import com.cloudbasepredictor.data.forecast.withoutPastDays
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.terrain.TerrainHeightsRepository
import com.cloudbasepredictor.data.terrain.withTerrain
import com.cloudbasepredictor.ui.screens.forecast.TerrainMessages
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.places.PlacesOverviewController
import com.cloudbasepredictor.data.places.PlacesOverviewSource
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import androidx.compose.ui.tooling.preview.Preview

/**
 * The shared forecast screen for the forecast in the address: loads it, keeps it fresh, and turns
 * what the user does into a new address.
 */
@Composable
fun WebForecastDestination(
    routeState: WebRouteState,
    repository: ForecastRepository,
    nowMillis: () -> Long,
    terrainHeightsRepository: TerrainHeightsRepository,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    onRouteChanged: (WebRouteState) -> Unit,
    onForecastModelSelected: (ForecastModel) -> Unit,
    onSaveFavorite: (PlaceLocation, String) -> Unit,
    onDeleteFavorite: (PlaceLocation) -> Unit,
    /** The link names the hour on the screen, also one that the address leaves out. */
    onShareRequested: (date: String?, hour: Int) -> Unit,
    onFavoriteLocationsClick: () -> Unit,
    initialTopAltitudeKm: Float?,
    onTopAltitudeChanged: (Float) -> Unit,
    /** The hour of the Stüve chart where the address names none; the slider stores it. */
    stuveHours: StuveHourStore,
    terrainMessages: TerrainMessages,
    onOpenMap: () -> Unit,
    modifier: Modifier = Modifier,
    /** Closes the forecast; null where it is the page or the only pane. */
    onClose: (() -> Unit)? = null,
    /** The map stands beside the forecast as a pane of its own. */
    isBesideMap: Boolean = onClose != null,
    /** The forecasts of the list of places that the place name opens. */
    placesOverviewSource: PlacesOverviewSource = NoPlacesOverviewSource,
    /** Where the map last saw the device, for the distances of the list of places. */
    deviceLocation: StateFlow<PlaceLocation?> = MutableStateFlow(null),
    /** Foehn at the point; asks for nothing outside the region. */
    foehnStates: FoehnStateSource = FoehnStateSource { _, _ -> flowOf(null) },
    /** True while the page is seen; the list of places loads only then. */
    isPageVisible: StateFlow<Boolean> = MutableStateFlow(true),
    /** Counts how often the network has come back; a forecast that failed without it loads then. */
    networkReturns: StateFlow<Int> = MutableStateFlow(0),
    /** What the list of places does to a favorite other than the place on screen. */
    placeListActions: WebPlaceListActions = WebPlaceListActions(),
    /** Moves the forecast with the map under it; it outlives that map. */
    mapLoader: RestingMapLoader = rememberWebRestingMapLoader(),
    stuveZoom: StuveAltitudeZoom = rememberStuveAltitudeZoom(),
) {
    val location = routeState.location
    if (location == null) {
        WebForecastNoLocation(
            onOpenMap = onOpenMap.takeUnless { isBesideMap },
            onClose = onClose,
            onFavoriteLocationsClick = onFavoriteLocationsClick,
            modifier = modifier,
        )
        return
    }

    val strings = LocalWebStrings.current
    val layout = LocalWindowLayout.current
    val currentRoute by rememberUpdatedState(routeState)
    // Keyed by the point, not its name: renaming a favorite must not reload the forecast.
    val point = location.copy(name = null)
    val stuveHour = remember(point, routeState.hour, stuveHours) { stuveHours.hourFor(point, routeState.hour) }
    val currentStuveHour by rememberUpdatedState(stuveHour)
    val controller = rememberForecastController(
        point, currentRoute, repository, nowMillis,
        currentRoute = { currentRoute }, currentHour = { currentStuveHour },
    )
    LoadAfterOffline(controller, foehnStates, networkReturns)
    val loadState = controller.currentState()
    ReportLoaded(controller, point, mapLoader.loads)
    val scope = key(controller) { rememberCoroutineScope() }
    val snackbarHostState = remember(controller) { SnackbarHostState() }
    var visibleTopAltitudeKm by remember(point, routeState.model) {
        mutableFloatStateOf(initialTopAltitudeKm ?: DEFAULT_TOP_ALTITUDE_KM)
    }
    val showTopAltitude: (Float) -> Unit = {
        visibleTopAltitudeKm = it
        onTopAltitudeChanged(it)
    }
    // Like the refresh of the forecast, it stops in a hidden tab. The key drops the foehn of the place before at
    // once, not one composition later.
    val foehn by key(point, foehnStates) {
        remember { foehnStates.observe(point.latitude, point.longitude) }.collectAsStateWithLifecycle(null)
    }
    val shown = remember(loadState.value, routeState.model) { loadState.value?.toWebForecastResult(routeState.model) }
    val readyState = shown?.let { loaded ->
        val result = rememberWithTerrain(loaded, point, terrainHeightsRepository)
        rememberReadyState(
            routeState = routeState,
            stuveHour = stuveHour,
            result = result,
            foehn = foehn,
            isLoading = loadState.isLoading,
            refreshError = loadState.error,
            readClock = nowMillis,
            visibleTopAltitudeKm = visibleTopAltitudeKm,
            preferences = preferences,
            favoritePlaces = favoritePlaces,
            onRouteChanged = onRouteChanged,
            onDayUnavailable = { day ->
                scope.launch { snackbarHostState.showLatest(strings.unavailableDayMessage(day), SnackbarDuration.Long) }
            },
        )
    }
    // The days stay on the screen while another forecast loads, and can be selected then.
    var lastDays by remember { mutableStateOf<List<ForecastDayChipUiModel>>(emptyList()) }
    if (readyState != null) lastDays = readyState.dayChips
    val uiState = readyState?.copy(isRefreshing = loadState.isLoading) ?: messageState(
        routeState = lastDays.firstOrNull()?.let { routeState.withSelectedDate(it.date) } ?: routeState,
        loadState = loadState,
        place = location.resolveWebForecastPlace(favoritePlaces),
        favoritePlaces = favoritePlaces,
    )
    val dayRowScrollState = rememberScrollState()
    val placesOverview = rememberPlacesOverview(
        source = placesOverviewSource,
        isPageVisible = isPageVisible,
        current = location.resolveWebForecastPlace(favoritePlaces),
        favoritePlaces = favoritePlaces,
        model = routeState.model,
        shownForecastAtMillis = loadState.value?.updatedAtUtcMillis,
        isTerrainMissing = readyState?.isTerrainMissing == true,
        nowMillis = nowMillis,
        deviceLocation = deviceLocation,
    )
    val routeForDate: (PlaceLocation, String) -> WebRouteState? = { place, date ->
        val index = lastDays.indexOfFirst { it.date == date }
        if (index < 0) {
            null
        } else {
            routeState.movedTo(place).copy(dayIndex = index, selectedDate = date.takeIf { index > 0 })
        }
    }

    val screenStrings = remember(strings) { WebForecastScreenStrings(strings) }
    CompositionLocalProvider(LocalForecastFoehnStrings provides screenStrings.foehn) {
        ForecastScaffold(
            uiState = uiState,
            strings = screenStrings,
            actions = ForecastScreenActions(
                onDateSelected = { date -> routeForDate(location, date)?.let(onRouteChanged) },
                onModeSelected = { mode -> onRouteChanged(routeState.copy(mode = mode)) },
                onVisibleTopAltitudeChanged = showTopAltitude,
                onStuveHourChanged = { hour ->
                    stuveHours.choose(location, hour)
                    onRouteChanged(routeState.copy(hour = hour))
                },
                onSaveFavorite = { name -> onSaveFavorite(location, name) },
                onDeleteFavorite = { onDeleteFavorite(location) },
                onFavoriteSelected = { place ->
                    mapLoader.loads.placeOpened()
                    placeListActions.onOpened(place)
                    onRouteChanged(routeState.movedTo(PlaceLocation(place.latitude, place.longitude, place.name)))
                },
                onShareLink = {
                    // A forecast without the chosen hour shows the nearest one.
                    val shownHour = (uiState as? ForecastReadyUiState)?.stuveChart?.selectedHour ?: stuveHour
                    onShareRequested(uiState.selectedDate, shownHour)
                },
                onRefresh = {
                    foehnStates.retryFailed()
                    scope.launch {
                        // From another server than the forecast, which may be loading or have asked for a wait.
                        terrainHeightsRepository.askWithForecast(location.latitude, location.longitude)
                        val error = controller.refresh()
                        // Without a forecast the screen itself names the error.
                        if (error != null && controller.state.value.value != null) {
                            snackbarHostState.showLatest(strings.refreshMessageFor(error))
                        }
                    }
                },
                onModelSelected = { model ->
                    onForecastModelSelected(model)
                    onRouteChanged(routeState.copy(model = model))
                },
                onOpenMap = onOpenMap.takeUnless { layout.hasNavigationRail },
                onClose = onClose,
                onPlacesShown = placesOverview.onShown,
                onPlaceDaySelected = { place, date ->
                    mapLoader.loads.placeOpened()
                    placeListActions.onOpened(place)
                    val other = PlaceLocation(place.latitude, place.longitude, place.name)
                    // With its date also for today: at the other place it can be another day.
                    onRouteChanged(routeForDate(other, date)?.copy(selectedDate = date) ?: routeState.movedTo(other))
                },
                onLoadPlaceForecast = { place -> placesOverview.load(place, routeState.model) },
                onRenameFavorite = placeListActions.onRename,
                onDeleteFavoritePlace = placeListActions.onDelete,
                onSharePlaceLink = placeListActions.onShareLink,
                terrainMessages = terrainMessages,
                showTerrainMessage = {
                    // Cancelling the call takes the message away.
                    snackbarHostState.showSnackbar(
                        strings.forecastChart.calculatedWithoutTerrain,
                        duration = SnackbarDuration.Long,
                    )
                },
            ),
            platform = WebForecastScreenPlatform,
            mapPanel = if (layout.hasNavigationRail) {
                null
            } else {
                // The web map panel does not take the back button, so the chart overlay needs no turn first.
                { onHeightChanged, _ ->
                    WebForecastMapPanel(
                        currentLocation = location,
                        favoritePlaces = favoritePlaces,
                        mapLayer = preferences.mapLayer,
                        maxMapHeight = maxHeight / MAP_SHARE,
                        onHeightChanged = onHeightChanged,
                        loader = mapLoader,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
            controls = layout.forecastControls(VisiblePanes(forecast = true, map = isBesideMap)),
            altitudeChartModifier = Modifier.wheelZoomOf(
                routeState.mode, stuveZoom, { visibleTopAltitudeKm }, showTopAltitude,
            ),
            stuveZoom = stuveZoom,
            dayRowScrollState = dayRowScrollState,
            dayRowModifier = Modifier.wheelScrollsSideways(dayRowScrollState),
            messages = { SnackbarHost(snackbarHostState) },
            modifier = modifier,
            placesOverview = placesOverview.shown,
            shareFavoritesDialog = { onDismiss ->
                WebShareFavoritesDialog(favorites = favoritePlaces, onDismiss = onDismiss)
            },
        )
    }
}

/** The wheel zooms the Stüve diagram by its own top, the other charts by the one they share. */
@Composable
private fun Modifier.wheelZoomOf(
    mode: ForecastMode,
    stuveZoom: StuveAltitudeZoom,
    sharedTopAltitudeKm: () -> Float,
    onSharedTopAltitudeChanged: (Float) -> Unit,
): Modifier {
    val isStuve = mode == ForecastMode.STUVE
    return forecastWheelZoom(
        { if (isStuve) stuveZoom.topAltitudeKm else sharedTopAltitudeKm() },
        { if (isStuve) stuveZoom.zoomByHand(it) else onSharedTopAltitudeChanged(it) },
    )
}

/** Tells the maps that the forecast is there. */
@Composable
private fun ReportLoaded(
    controller: ForecastLoadController<ForecastSnapshot>,
    point: PlaceLocation,
    mapLoads: ForecastMapLoads,
) = LaunchedEffect(mapLoads, controller) {
    controller.state.first { !it.isLoading && (it.value != null || it.error != null) }
    mapLoads.forecastLoaded(ForecastMapLocation(point.latitude, point.longitude))
}

/** What the list of places does with a place that is not on screen: open, rename and delete it, share its link. */
class WebPlaceListActions(
    val onOpened: (SavedPlace) -> Unit = {},
    val onRename: (SavedPlace, String) -> Unit = { _, _ -> },
    val onDelete: (SavedPlace) -> Unit = {},
    val onShareLink: (SavedPlace) -> Unit = {},
)

/** The list of places of the forecast screen, and what opening it and a tap in it do. */
private class WebPlacesOverview(
    val shown: ForecastPlacesOverview,
    val onShown: (Boolean) -> Unit,
    val load: (SavedPlace, ForecastModel) -> Unit,
)

/**
 * While the list of places is open it reads the saved forecasts again when the places, the model or the forecast
 * on screen change or get their terrain, and every few minutes, so that the near places that got out of date load.
 */
@Composable
private fun rememberPlacesOverview(
    source: PlacesOverviewSource,
    isPageVisible: StateFlow<Boolean>,
    current: SavedPlace,
    favoritePlaces: List<SavedPlace>,
    model: ForecastModel,
    shownForecastAtMillis: Long?,
    isTerrainMissing: Boolean,
    nowMillis: () -> Long,
    deviceLocation: StateFlow<PlaceLocation?>,
): WebPlacesOverview {
    val controller = remember(source) { PlacesOverviewController(source, nowMillis) }
    var isShown by remember { mutableStateOf(false) }
    val isVisible by isPageVisible.collectAsState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(
        controller, isShown, isVisible, current, favoritePlaces, model, shownForecastAtMillis, isTerrainMissing,
    ) {
        if (!isShown || !isVisible) return@LaunchedEffect
        while (true) {
            controller.show(current, favoritePlaces, model)
            delay(PLACES_OVERVIEW_READ_MILLIS)
        }
    }
    val state by controller.state.collectAsState()
    val device by deviceLocation.collectAsState()
    return WebPlacesOverview(
        shown = ForecastPlacesOverview(state, nowMillis(), device),
        onShown = { isShown = it },
        load = { place, placeModel -> scope.launch { controller.load(place, placeModel) } },
    )
}

/** How often the open list of places reads the saved forecasts again; reading downloads nothing. */
private const val PLACES_OVERVIEW_READ_MILLIS = 5 * 60_000L

/** Loads the forecast of [point] with the model of [routeState], and again when it is due. */
@Composable
private fun rememberForecastController(
    point: PlaceLocation,
    routeState: WebRouteState,
    repository: ForecastRepository,
    nowMillis: () -> Long,
    currentRoute: () -> WebRouteState,
    currentHour: () -> Int,
): ForecastLoadController<ForecastSnapshot> {
    val model = routeState.model
    val controller = remember(point, model, repository) {
        forecastLoadController(
            repository = repository,
            place = SavedPlace.fromCoordinates(point.latitude, point.longitude),
            model = model,
            nowMillis = nowMillis,
            accept = { snapshot -> requireShowable(snapshot, currentRoute(), currentHour(), nowMillis()) },
        )
    }
    LaunchedEffect(controller) { controller.load() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(controller, lifecycle) {
        // A hidden tab makes no requests; it catches up when it is shown again.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { controller.runAutoRefresh() }
    }
    return controller
}

/** Loads once what failed without the network when it is back: the forecast and the foehn on screen. */
@Composable
private fun LoadAfterOffline(
    controller: ForecastLoadController<ForecastSnapshot>,
    foehnStates: FoehnStateSource,
    networkReturns: StateFlow<Int>,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(controller, foehnStates, lifecycle, networkReturns) {
        var seen = networkReturns.value
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            networkReturns.collect { returns ->
                if (returns != seen) {
                    // Like the first load, it goes on when the tab is hidden meanwhile.
                    this@LaunchedEffect.launch { controller.loadAfterOffline() }
                    foehnStates.retryAfterOffline()
                }
                seen = returns
            }
        }
    }
}

/**
 * What this controller holds, already when it replaces another one: collectAsState alone would show the forecast of
 * the model or place before for one more frame.
 */
@Composable
internal fun <T : Any> ForecastLoadController<T>.currentState(): ForecastLoadController.State<T> =
    key(this) { state.collectAsState() }.value

/** Throws when the day of [route] and the [hour] cannot be drawn from [snapshot]. */
private fun requireShowable(snapshot: ForecastSnapshot, route: WebRouteState, hour: Int, now: Long) {
    val shownData = snapshot.hourlyData?.withoutPastDays(now) ?: throw IncompleteForecastDataException()
    val selectedDay = route.withSelectedDate(shownData.firstShownDateAt(now)).dayIndex.coerceIn(
        0, shownData.dailyForecasts.lastIndex.coerceAtLeast(0),
    )
    if (!shownData.hasRequiredForecastInputs(selectedDay, hour)) throw IncompleteForecastDataException()
}

/**
 * [result] with the terrain around [point]; the heights of a new place follow a moment later. A hidden tab does not
 * ask for them.
 */
@Composable
private fun rememberWithTerrain(
    result: WebForecastResult,
    point: PlaceLocation,
    repository: TerrainHeightsRepository,
): WebForecastResult {
    // The key drops the terrain of the place before at once, not one composition later.
    val terrain = key(result, point, repository) {
        remember { repository.observe(point.latitude, point.longitude) }
            .collectAsStateWithLifecycle(repository.current(point.latitude, point.longitude)).value
    }
    return remember(result, terrain) { result.copy(hourlyData = result.hourlyData.withTerrain(terrain)) }
}

/** What the screen shows of [result] now, or null when it has a gap or is too old. */
@Composable
internal fun rememberReadyState(
    routeState: WebRouteState,
    stuveHour: Int,
    result: WebForecastResult,
    foehn: FoehnState?,
    isLoading: Boolean,
    refreshError: ForecastLoadError?,
    readClock: () -> Long,
    visibleTopAltitudeKm: Float,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    onRouteChanged: (WebRouteState) -> Unit,
    onDayUnavailable: (UnavailableDay) -> Unit,
): ForecastReadyUiState? {
    val forecastStrings = LocalWebStrings.current.forecast
    val location = requireNotNull(routeState.location)
    val chartCache = remember { ForecastChartCache() }
    val nowMillis by remember(result) { clockFor(result, readClock) }.collectAsState(readClock())
    val datedRoute = rememberDatedRoute(
        routeState = routeState,
        hourlyData = result.hourlyData,
        isLoading = isLoading,
        nowMillis = nowMillis,
        readClock = readClock,
        onRouteChanged = onRouteChanged,
        onDayUnavailable = onDayUnavailable,
    )
    val readyState = remember(
        result,
        nowMillis,
        refreshError,
        datedRoute,
        stuveHour,
        visibleTopAltitudeKm,
        preferences.unitPreset,
        preferences.mapLayer,
        favoritePlaces,
        forecastStrings,
        foehn,
    ) {
        try {
            buildWebForecastReadyState(
                WebForecastPresentationInput(
                    location = location,
                    requestedModel = routeState.model,
                    result = result,
                    mode = datedRoute.mode,
                    dayIndex = datedRoute.dayIndex,
                    hour = stuveHour,
                    visibleTopAltitudeKm = visibleTopAltitudeKm,
                    unitPreset = preferences.unitPreset,
                    mapLayer = preferences.mapLayer,
                    favoritePlaces = favoritePlaces,
                    forecastStrings = forecastStrings,
                    nowMillis = nowMillis,
                    refreshError = refreshError,
                    foehn = foehn,
                ),
                chartCache,
            )
        } catch (_: IncompleteForecastDataException) {
            null
        }
    }
    // The age moves on every minute without preparing the charts again.
    val age by remember(result) {
        forecastClock(readClock) { now -> now + AGE_UPDATE_MILLIS }
            .map { now -> forecastAge(result.fetchedAtMillis, now) }
    }.collectAsState(forecastAge(result.fetchedAtMillis, readClock()))
    return readyState?.copy(age = age)
}

/** [routeState] with its day tied to a date that the forecast has; tells when that is another day than asked for. */
@Composable
private fun rememberDatedRoute(
    routeState: WebRouteState,
    hourlyData: HourlyForecastData,
    isLoading: Boolean,
    nowMillis: Long,
    readClock: () -> Long,
    onRouteChanged: (WebRouteState) -> Unit,
    onDayUnavailable: (UnavailableDay) -> Unit,
): WebRouteState {
    val currentRoute by rememberUpdatedState(routeState)
    val openedAtMillis = remember(
        routeState.location?.copy(name = null), routeState.dayIndex, routeState.selectedDate,
    ) { readClock() }
    val firstDateWhenOpened = hourlyData.firstShownDateAt(openedAtMillis)
    // While a forecast is loading, the shown one can be an older one that ends earlier.
    val lastDate = hourlyData.dailyForecasts.lastOrNull()?.date.takeUnless { isLoading }
    val datedRoute = remember(hourlyData, nowMillis, routeState, lastDate) {
        routeState.withSelectedDate(
            firstDateWhenOpened = firstDateWhenOpened,
            firstDate = hourlyData.firstShownDateAt(nowMillis),
            lastDate = lastDate,
        )
    }
    LaunchedEffect(datedRoute) {
        if (datedRoute != currentRoute) {
            currentRoute.unavailableDay(firstDateWhenOpened, lastDate)?.let(onDayUnavailable)
            onRouteChanged(datedRoute)
        }
    }
    return datedRoute
}

/** The screen without a forecast that can be shown: it loads, or says why there is none. */
private fun messageState(
    routeState: WebRouteState,
    loadState: ForecastLoadController.State<ForecastSnapshot>,
    place: SavedPlace,
    favoritePlaces: List<SavedPlace>,
): ForecastUiState {
    val hasFailed = if (loadState.value == null) loadState.failed else !loadState.isLoading
    return if (hasFailed) {
        ForecastErrorUiState(
            // A forecast that cannot be drawn without a load error has gaps in its data.
            error = loadState.error ?: ForecastLoadError.InvalidData,
            selectedPlace = place,
            selectedForecastMode = routeState.mode,
            selectedDayIndex = routeState.dayIndex,
            selectedDate = routeState.selectedDate,
            selectedModel = routeState.model,
            favoritePlaces = favoritePlaces,
        )
    } else {
        ForecastLoadingUiState(
            selectedPlace = place,
            selectedForecastMode = routeState.mode,
            selectedDayIndex = routeState.dayIndex,
            selectedDate = routeState.selectedDate,
            selectedModel = routeState.model,
            favoritePlaces = favoritePlaces,
        )
    }
}

/** The time, emitted again when the date at the location or the freshness of [result] changes. */
private fun clockFor(result: WebForecastResult, readClock: () -> Long): Flow<Long> =
    forecastClock(readClock) { now ->
        val tooOldAtMillis = result.fetchedAtMillis + FORECAST_CACHE_RETENTION_MILLIS + 1
        val laterDaysOutdatedAtMillis = result.modelRun?.laterDaysOutdatedAtMillis ?: Long.MAX_VALUE
        listOf(
            result.expiresAtMillis,
            laterDaysOutdatedAtMillis,
            tooOldAtMillis,
            result.hourlyData.nextLocalMidnightMillis(now),
        ).filter { it > now }.min()
    }.distinctUntilChangedBy { now ->
        listOf(
            result.hourlyData.localDateAt(now),
            result.isOutdatedFor(dayIndex = 0, nowMillis = now),
            result.isOutdatedFor(dayIndex = FIRST_LATER_DAY_INDEX, nowMillis = now),
            isForecastTooOld(result.fetchedAtMillis, now),
        )
    }

private fun WebStrings.refreshMessageFor(error: ForecastLoadError): String =
    if (error == ForecastLoadError.Offline) couldNotRefreshOffline else couldNotRefresh

private fun WebStrings.unavailableDayMessage(day: UnavailableDay): String = when (day) {
    is UnavailableDay.Over -> dayIsOver
    is UnavailableDay.TooFar -> dayIsTooFar
}.replace("%s", formatForecastDayMonth(day.date, forecast))

private const val AGE_UPDATE_MILLIS = 60_000L

private const val MAP_SHARE = 3

@Preview(name = "Web forecast", showBackground = true, widthDp = 1024, heightDp = 760)
@Composable
private fun WebForecastDestinationPreview() {
    CloudbasePredictorTheme {
        ForecastScaffold(
            uiState = ForecastPreviewData.readyState,
            strings = WebForecastScreenStrings(LocalWebStrings.current),
            actions = WebPreviewData.forecastScreenActions,
            platform = WebForecastScreenPlatform,
            mapPanel = { _, _ -> },
        )
    }
}
