@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.ui.places.PlaceSheetRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.HtmlElementView
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.ui.panes.RestingMapLoader
import com.cloudbasepredictor.ui.places.SheetPlaceSelection
import com.cloudbasepredictor.ui.places.recordOpened
import com.cloudbasepredictor.ui.places.selection
import com.cloudbasepredictor.ui.places.toNewFavorite
import com.cloudbasepredictor.ui.places.FlyTarget
import com.cloudbasepredictor.ui.places.NearMeAction
import com.cloudbasepredictor.ui.places.NearMeCard
import com.cloudbasepredictor.ui.places.NearMeEffects
import com.cloudbasepredictor.ui.places.NearMeState
import com.cloudbasepredictor.ui.places.NearMeStatus
import com.cloudbasepredictor.ui.places.kind
import com.cloudbasepredictor.ui.places.rememberNearMeState
import com.cloudbasepredictor.ui.places.rememberLaunchSiteCardTranslations
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapZoomLimits
import com.cloudbasepredictor.data.map.MapZoomSteps
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.LaunchSiteSources
import com.cloudbasepredictor.model.ManualFavoriteInputError
import com.cloudbasepredictor.model.ManualFavoriteInputResult
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.nearestWithinReach
import com.cloudbasepredictor.model.mergeColocatedFavoriteLaunchSites
import com.cloudbasepredictor.model.parseManualFavoriteInput
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.forecast.withFavoriteName
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.presentation.LocalWindowLayout
import com.cloudbasepredictor.web.preview.WebPreviewData
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.await
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import androidx.compose.ui.tooling.preview.Preview
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import kotlin.math.abs

@Composable
@Suppress("LongMethod", "FunctionNaming")
internal actual fun WebMapDestination(
    routeState: WebRouteState,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    savedCamera: MapCameraPosition?,
    launchSiteRepository: LaunchSiteRepository,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    onLocationConfirmed: (PlaceLocation) -> Unit,
    onCameraChanged: (MapCameraPosition) -> Unit,
    onAddFavorite: (SavedPlace) -> Unit,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    places: WebMapPlaces,
    modifier: Modifier,
    pane: WebMapPane?,
    onClose: () -> Unit,
    forecastLoader: RestingMapLoader,
    addressOpens: Int,
    networkReturns: StateFlow<Int>,
) {
    val strings = LocalWebStrings.current
    var selectedLocation by remember(routeState.location) { mutableStateOf(routeState.location) }
    // A favorite that is renamed while it is selected takes its new name along.
    LaunchedEffect(selectedLocation, favoritePlaces) {
        selectedLocation = selectedLocation?.withFavoriteName(favoritePlaces)
    }
    var selectedLaunchSite by remember { mutableStateOf<ParaglidingLaunchSite?>(null) }
    var launchSiteLocation by remember { mutableStateOf<PlaceLocation?>(null) }
    var selectedMergedFavorite by remember { mutableStateOf(false) }
    var pendingSearch by remember { mutableStateOf<Job?>(null) }
    val searchScope = rememberMapSearchScope(
        addressOpens, forecastLoader.loads.openings, routeState.location, launchSiteLocation, pendingSearch,
    )
    var viewportBounds by remember { mutableStateOf<LaunchSiteBounds?>(null) }
    val showLaunchSites = preferences.showLaunchSites
    val translatedLaunchTexts by places.launchTextTranslations.translated.collectAsState()
    val launchSites = rememberLaunchSites(launchSiteRepository, viewportBounds, showLaunchSites, networkReturns)
    val waitingCenter = forecastLoader.waitingCenter
    val initialCamera =
        resolveInitialCamera(routeState, preferences, favoritePlaces, savedCamera, pane, waitingCenter)
    // Beside a forecast the card describes the launch site of that forecast.
    val shownLaunchSite = selectedLaunchSite?.takeIf {
        showLaunchSites && (pane == null || launchSiteLocation?.isSamePoint(routeState.location) == true)
    }

    val sheets = rememberWebMapSheets(launchSiteRepository, favoritePlaces, preferences, places)
    // The map can stay beside a forecast that the address opens, but its sheet does not stay over that forecast.
    LaunchedEffect(addressOpens) { sheets.dismiss() }
    val nearMe = rememberNearMeState()
    NearMeEffects(nearMe)
    var mapCenter by remember { mutableStateOf(initialCamera.center()) }
    WebMapSearchEffects(places, sheets, origin = { mapCenter })
    // A forecast that opens counts as recent, with what was selected.
    val confirmLocation: (PlaceLocation) -> Unit = { location ->
        val launchSiteKnown = selectedLaunchSite != null && launchSiteLocation?.isSamePoint(location) == true
        if (launchSiteKnown) {
            places.recent.record(location, RecentPlaceKind.LAUNCH_SITE)
        } else {
            places.recent.recordOpened(location, favoritePlaces)
        }
        onLocationConfirmed(location)
    }
    val confirmCurrentLocation by rememberUpdatedState(confirmLocation)

    // A new selection, from a tap or a row, takes the place of the "My location" card.
    fun select(location: PlaceLocation, site: ParaglidingLaunchSite?, isMergedFavorite: Boolean = false) {
        pendingSearch?.cancel()
        selectedMergedFavorite = isMergedFavorite
        selectedLaunchSite = site
        if (site != null) launchSiteLocation = location
        selectedLocation = location
        nearMe.dismiss()
        if (pane != null) confirmLocation(location)
    }

    // The card of Near me takes the place of that of the selection, and its pin goes with it.
    val shownLocation = selectedLocation.takeUnless { nearMe.isShown }
    val favoriteAtLaunch = launchSiteLocation?.toSavedPlace()?.id.takeIf { selectedMergedFavorite }
    val renderState = WebMapRenderState(
        initialCamera = initialCamera,
        layer = preferences.mapLayer,
        markers = buildMarkers(favoritePlaces, launchSites, shownLocation, sheets.numbers),
        selectedLaunchSite = rememberLaunchSiteCardTranslations(
            shownLaunchSite, strings.launchSiteCard.languageTag, launchSiteRepository::loadTranslatedSite,
        ),
        launchFavoriteName = favoritePlaces.firstOrNull { it.id == favoriteAtLaunch }?.name,
        translatedLaunchTexts = translatedLaunchTexts,
        newLaunchSources = LaunchSiteSources.newNames(launchSites),
        altitudeUnit = preferences.unitPreset.resolveDisplayUnits().altitude,
        showLaunchSites = showLaunchSites,
        showsNavigation = !LocalWindowLayout.current.hasNavigationRail,
        pane = pane,
        nearMe = nearMe.card(strings.nearMe),
        nearMeStatus = nearMe.status.kind.name.takeIf { nearMe.isShown },
        hasSheet = sheets.openSheet != null,
        search = places.searchView(sheets, strings.placeSheets.sheet.search),
    )
    // A row of a sheet or of the search: the place with its card. A launch site of the search carries only its
    // id and point, so its details load first.
    val showPlace: (PlaceSheetRow) -> Unit = { row ->
        pendingSearch?.cancel()
        selectedMergedFavorite = false
        val location = row.favorite?.toLocation() ?: row.location
        val known = (row.selection(sheets.sites + launchSites) as? SheetPlaceSelection.LaunchSite)?.site
        selectedLaunchSite = known
        launchSiteLocation = location
        selectedLocation = location
        nearMe.dismiss()
        pendingSearch = searchScope.launch {
            val site = row.launchSiteToLoad(known, launchSiteRepository)
            ensureActive()
            if (site != null) selectedLaunchSite = site
            if (pane != null) confirmCurrentLocation(location)
        }
    }

    WebMapSurface(
        state = renderState,
        strings = strings,
        onMapTap = { tapped ->
            // Tapping within ~200 m of a favorite selects the favorite (like Android).
            val nearbyFavorite = favoritePlaces.nearestWithinReach(tapped.latitude, tapped.longitude)
            sheets.forgetBehindCard()
            select(nearbyFavorite?.toLocation() ?: tapped, site = null)
        },
        onLaunchSiteTap = { marker ->
            sheets.forgetBehindCard()
            select(marker.location, marker.launchSite, marker.kind == WebMapMarkerKind.FAVORITE_LAUNCH_SITE)
        },
        onSelectionClosed = {
            pendingSearch?.cancel()
            selectedLaunchSite = null
            if (pane == null) selectedLocation = null
            // The card of a place of a sheet goes back to the sheet.
            sheets.reopenBehindCard()
        },
        onViewportChanged = { bounds -> viewportBounds = bounds },
        onLayerSelected = onMapLayerSelected,
        onLocationConfirmed = confirmLocation,
        follower = rememberWebMapForecastFollower(forecastLoader),
        onCameraChanged = { camera ->
            mapCenter = camera.center()
            onCameraChanged(camera)
        },
        onAddFavorite = onAddFavorite,
        onFavoritesClick = onFavoritesClick,
        onSettingsClick = onSettingsClick,
        onClose = onClose,
        sheetCallbacks = WebMapSheetCallbacks(
            onRecentClick = sheets::openRecent,
            onLaunchSitesClick = sheets::openLaunchSites,
            onDeviceLocationChanged = { location ->
                sheets.deviceLocation = location
                places.onDeviceLocationChanged(location)
                nearMe.locationChanged(location)
            },
            onLaunchTextsTranslated = places.launchTextTranslations::choose,
            search = webMapSearchCallbacks(sheets, onPicked = showPlace),
        ),
        nearMeCallbacks = nearMeCallbacks(
            nearMe = nearMe,
            favoritePlaces = favoritePlaces,
            onStart = {
                pendingSearch?.cancel()
                selectedLaunchSite = null
                if (pane == null) selectedLocation = null
                sheets.forgetBehindCard()
            },
            onConfirm = confirmLocation,
        ),
        flyTarget = sheets.flyTarget,
        deviceFlyTarget = nearMe.flyTarget,
        modifier = modifier,
    )

    WebMapSheetHost(
        sheets = sheets,
        onPlaceShown = showPlace,
        onAddFavorite = { row -> onAddFavorite(row.location.toNewFavorite()) },
        onClearRecent = places.recent::clear,
    )
}

/** An explicit opening takes over from search. A map follow can finish the search's own flight. */
@Composable
internal fun rememberMapSearchScope(
    addressOpens: Int,
    forecastOpenings: Int,
    location: PlaceLocation?,
    searchTarget: PlaceLocation?,
    pendingSearch: Job?,
): CoroutineScope {
    LaunchedEffect(location?.toMapLocation()) {
        val stillAtTarget = location != null && searchTarget != null &&
            forecastMapDistanceMeters(location.toMapLocation(), searchTarget.toMapLocation()) <
            FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
        if (!stillAtTarget) pendingSearch?.cancel()
    }
    return key(addressOpens, forecastOpenings) { rememberCoroutineScope() }
}

/**
 * Near me of the map: [onStart] takes the selection away for the "My location" card, whose "Show forecast"
 * opens that of a favorite within reach, else of the bare point.
 */
private fun nearMeCallbacks(
    nearMe: NearMeState,
    favoritePlaces: List<SavedPlace>,
    onStart: () -> Unit,
    onConfirm: (PlaceLocation) -> Unit,
) = WebNearMeCallbacks(
    onAccess = { access, location ->
        if (!nearMe.isShown) onStart()
        nearMe.start(access, location)
    },
    onAction = { action ->
        val found = (nearMe.status as? NearMeStatus.Found)?.location
        if (action == NearMeAction.SHOW_FORECAST && found != null) {
            // The forecast takes over; beside the map its place is the selection now.
            nearMe.dismiss()
            onConfirm(favoritePlaces.nearestWithinReach(found.latitude, found.longitude)?.toLocation() ?: found)
        }
    },
    onClosed = nearMe::dismiss,
)

private fun buildMarkers(
    favoritePlaces: List<SavedPlace>,
    launchSites: List<ParaglidingLaunchSite>,
    selectedLocation: PlaceLocation?,
    numbers: Map<String, Int>,
): List<WebMapMarker> {
    // A favorite saved on a launch site is drawn once (as a favorite-colored flag) instead of two
    // overlapping markers — matching the Android map. Merge first, then suppress the merged inputs.
    val colocated = mergeColocatedFavoriteLaunchSites(favoritePlaces, launchSites)
    val mergedFavoriteIds = colocated.mapTo(mutableSetOf()) { it.favorite.id }
    val mergedLaunchSiteIds = colocated.mapTo(mutableSetOf()) { it.launchSite.id }

    val launchMarkers = launchSites
        .filterNot { site -> site.id in mergedLaunchSiteIds }
        .map { site ->
            WebMapMarker(
                id = "launch-${site.id}",
                location = site.toPlaceLocation(),
                title = site.name,
                kind = WebMapMarkerKind.LAUNCH_SITE,
                launchSite = site,
                number = numbers[site.id],
            )
        }
    val favoriteLaunchMarkers = colocated.map { pair ->
        WebMapMarker(
            id = "favorite-launch-${pair.launchSite.id}",
            location = pair.favorite.toLocation(),
            title = pair.favorite.name,
            kind = WebMapMarkerKind.FAVORITE_LAUNCH_SITE,
            launchSite = pair.launchSite,
            number = numbers[pair.launchSite.id],
        )
    }
    val favoriteMarkers = favoritePlaces
        .filterNot { place -> place.id in mergedFavoriteIds }
        .map { place ->
            WebMapMarker(
                id = place.id,
                location = place.toLocation(),
                title = place.name,
                kind = WebMapMarkerKind.FAVORITE,
            )
        }
    val selectedMarker = selectedLocation?.let { location ->
        listOf(
            WebMapMarker(
                id = SELECTED_MARKER_ID,
                location = location,
                title = location.name ?: formatCoordinates(location),
                kind = WebMapMarkerKind.SELECTED,
            ),
        )
    }.orEmpty()
    // Draw order (bottom → top): plain launch flags, merged favorite flags, favorite pins, selection.
    return launchMarkers + favoriteLaunchMarkers + favoriteMarkers + selectedMarker
}

private fun resolveInitialCamera(
    routeState: WebRouteState,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    savedCamera: MapCameraPosition?,
    pane: WebMapPane?,
    waitingCenter: ForecastMapLocation?,
): MapCameraPosition {
    val location = routeState.location
    val favorite = favoritePlaces.firstOrNull()?.takeIf { preferences.startWithFavorites }
    return when {
        // A map that was closed beside the forecast comes back as it was, also where the forecast is not yet.
        waitingCenter != null ->
            MapCameraPosition(waitingCenter.latitude, waitingCenter.longitude, savedCamera?.zoom ?: INITIAL_MAP_ZOOM)
        pane?.forecastPlace != null && savedCamera?.shows(pane.forecastPlace) == true -> savedCamera
        location != null ->
            MapCameraPosition(location.latitude, location.longitude, INITIAL_MAP_ZOOM)
        savedCamera != null -> savedCamera
        favorite != null ->
            MapCameraPosition(favorite.latitude, favorite.longitude, INITIAL_MAP_ZOOM)
        else -> DEFAULT_MAP_CAMERA
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
@Suppress("LongMethod", "FunctionNaming")
private fun WebMapSurface(
    state: WebMapRenderState,
    strings: WebStrings,
    onMapTap: (PlaceLocation) -> Unit,
    onLaunchSiteTap: (WebMapMarker) -> Unit,
    onSelectionClosed: () -> Unit,
    onViewportChanged: (LaunchSiteBounds?) -> Unit,
    onLayerSelected: (MapLayerPreference) -> Unit,
    onLocationConfirmed: (PlaceLocation) -> Unit,
    follower: WebMapForecastFollower,
    onCameraChanged: (MapCameraPosition) -> Unit,
    onAddFavorite: (SavedPlace) -> Unit,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onClose: () -> Unit,
    sheetCallbacks: WebMapSheetCallbacks,
    nearMeCallbacks: WebNearMeCallbacks,
    flyTarget: FlyTarget?,
    deviceFlyTarget: FlyTarget?,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val currentMapTap = rememberUpdatedState(onMapTap)
    val currentLaunchSiteTap = rememberUpdatedState(onLaunchSiteTap)
    val currentSelectionClosed = rememberUpdatedState(onSelectionClosed)
    val currentViewportChanged = rememberUpdatedState(onViewportChanged)
    val currentLayerSelected = rememberUpdatedState(onLayerSelected)
    val currentLocationConfirmed = rememberUpdatedState(onLocationConfirmed)
    val currentCameraChanged = rememberUpdatedState(onCameraChanged)
    val currentAddFavorite = rememberUpdatedState(onAddFavorite)
    val currentFavoritesClick = rememberUpdatedState(onFavoritesClick)
    val currentSettingsClick = rememberUpdatedState(onSettingsClick)
    val currentClose = rememberUpdatedState(onClose)
    val currentSheetCallbacks = rememberUpdatedState(sheetCallbacks)
    val currentNearMeCallbacks = rememberUpdatedState(nearMeCallbacks)
    val binding = remember {
        MapLibreBinding(
            scope = scope,
            strings = strings,
            onMapTap = { currentMapTap.value(it) },
            onLaunchSiteTap = { currentLaunchSiteTap.value(it) },
            onSelectionClosed = { currentSelectionClosed.value() },
            onViewportChanged = { currentViewportChanged.value(it) },
            onLayerSelected = { currentLayerSelected.value(it) },
            onLocationConfirmed = { currentLocationConfirmed.value(it) },
            follower = follower,
            onCameraChanged = { currentCameraChanged.value(it) },
            onAddFavorite = { currentAddFavorite.value(it) },
            onFavoritesClick = { currentFavoritesClick.value() },
            onSettingsClick = { currentSettingsClick.value() },
            onClose = { currentClose.value() },
            sheetCallbacks = WebMapSheetCallbacks(
                onRecentClick = { currentSheetCallbacks.value.onRecentClick() },
                onLaunchSitesClick = { center -> currentSheetCallbacks.value.onLaunchSitesClick(center) },
                onDeviceLocationChanged = { currentSheetCallbacks.value.onDeviceLocationChanged(it) },
                onLaunchTextsTranslated = { languages, isTranslated ->
                    currentSheetCallbacks.value.onLaunchTextsTranslated(languages, isTranslated)
                },
                search = WebMapSearchCallbacks(
                    onTextChanged = { currentSheetCallbacks.value.search.onTextChanged(it) },
                    onOpen = { currentSheetCallbacks.value.search.onOpen() },
                    onClose = { currentSheetCallbacks.value.search.onClose() },
                    onClear = { currentSheetCallbacks.value.search.onClear() },
                    onPick = { currentSheetCallbacks.value.search.onPick(it) },
                ),
            ),
            nearMeCallbacks = WebNearMeCallbacks(
                onAccess = { access, location -> currentNearMeCallbacks.value.onAccess(access, location) },
                onAction = { currentNearMeCallbacks.value.onAction(it) },
                onClosed = { currentNearMeCallbacks.value.onClosed() },
            ),
        )
    }
    // A place of a sheet: the map flies there once for each tap.
    LaunchedEffect(flyTarget) { flyTarget?.let { binding.flyTo(it.location) } }
    // Near me found the device: the map goes there.
    LaunchedEffect(deviceFlyTarget) { deviceFlyTarget?.let { binding.flyTo(it.location) } }

    val overlay = rememberWebMapOverlay()
    val colors = MaterialTheme.colorScheme.toWebMapColors()

    HtmlElementView(
        modifier = modifier.then(overlay.modifier),
        factory = {
            (document.createElement("div") as HTMLDivElement).apply {
                className = "cloudbase-map-root"
                setAttribute("data-testid", "web-map-host")
                setAttribute("aria-label", strings.mapAriaLabel)
                style.width = "100%"
                style.height = "100%"
            }.also { host -> binding.attach(host, state) }
        },
        update = { host ->
            binding.update(host, state)
            overlay.applyTo(host)
            colors.applyTo(host)
        },
        onRelease = { host -> binding.release(host) },
        onReset = null,
    )
}

@Suppress("LongParameterList")
private class MapLibreBinding(
    private val scope: CoroutineScope,
    private val strings: WebStrings,
    private val onMapTap: (PlaceLocation) -> Unit,
    private val onLaunchSiteTap: (WebMapMarker) -> Unit,
    private val onSelectionClosed: () -> Unit,
    private val onViewportChanged: (LaunchSiteBounds?) -> Unit,
    private val onLayerSelected: (MapLayerPreference) -> Unit,
    private val onLocationConfirmed: (PlaceLocation) -> Unit,
    private val follower: WebMapForecastFollower,
    private val onCameraChanged: (MapCameraPosition) -> Unit,
    private val onAddFavorite: (SavedPlace) -> Unit,
    private val onFavoritesClick: () -> Unit,
    private val onSettingsClick: () -> Unit,
    private val onClose: () -> Unit,
    private val sheetCallbacks: WebMapSheetCallbacks,
    private val nearMeCallbacks: WebNearMeCallbacks,
) {
    private var disposed = false
    private var latestState: WebMapRenderState? = null
    private var loadJob: Job? = null
    private var mapModule: kotlin.js.JsAny? = null
    private var map: MapLibreMap? = null
    private var resizeObserver: WebResizeObserver? = null
    private val subscriptions = mutableListOf<MapLibreSubscription>()
    // Keyed by marker id so map updates can diff the delta instead of tearing down and rebuilding
    // every marker (and regenerating every launch-flag SVG) on each tap. Insertion order is
    // preserved so the draw order matches the order markers first appear.
    private val markers = LinkedHashMap<String, TrackedMarker>()
    private var appliedLayer: MapLayerPreference? = null
    private var root: HTMLDivElement? = null
    private var mapContainer: HTMLDivElement? = null
    private val status = WebMapStatus(strings, onRetry = ::retryMap)
    private var northResetButton: HTMLButtonElement? = null
    private var zoomInButton: HTMLButtonElement? = null
    private var zoomOutButton: HTMLButtonElement? = null
    private val zoomSteps = MapZoomSteps()
    private var isZoomStepRunning = false

    /** A tap beside a forecast, as long as it can become a double tap. */
    private var waitingTap: Job? = null
    private var manualForm: HTMLDivElement? = null
    private var manualNameInput: HTMLInputElement? = null
    private var manualCoordinatesInput: HTMLInputElement? = null
    private var manualUnderstood: WebUnderstoodCoordinates? = null
    private var manualError: HTMLDivElement? = null
    private val selectionCard = WebMapSelectionCard(strings, sheetCallbacks.onLaunchTextsTranslated)
    private var attributionButton: HTMLButtonElement? = null
    private var attributionDetail: HTMLDivElement? = null
    private var launchAttribution: HTMLDivElement? = null

    /** The sources of the shown launch sites that this version has no link for. */
    private val newLaunchSources = document.createTextNode("")
    private var hasTileSinceError = false
    private var chipRow: WebMapChipRow? = null
    private val search = WebMapSearch(sheetCallbacks.search)
    private val deviceLocation = MapDeviceLocation(
        onLocationChanged = sheetCallbacks.onDeviceLocationChanged,
        onAccess = nearMeCallbacks.onAccess,
    )
    private var layerSwitcher: WebMapLayerSwitcher? = null

    /**
     * The one way of Escape on the map: it closes the topmost layer only. Above all a sheet or another overlay of
     * Compose, which closes itself (and marks the key as used); then the layer menu, the add form, and last the
     * "My location" card. The page listens: the focus may be anywhere after a tap on the map.
     */
    private val escapeListener: (Event) -> Unit = escape@{ event ->
        // A wrapper of a released map may stay on the page; it does nothing then.
        if (disposed || !isEscapeKey(event)) return@escape
        if (event.defaultPrevented || latestState?.hasSheet == true) return@escape
        when {
            layerSwitcher?.closeMenu() == true -> Unit
            manualForm?.style?.display == "flex" -> hideManualForm()
            latestState?.nearMe != null -> nearMeCallbacks.onClosed()
            else -> return@escape
        }
        event.preventDefault()
    }

    fun attach(host: HTMLDivElement, state: WebMapRenderState) {
        releaseCurrentMap()
        disposed = false
        root = host
        latestState = state
        buildDom(host)
        renderState(state)
        loadMap(host, state.initialCamera)
        deviceLocation.start()
    }

    private fun loadMap(host: HTMLDivElement, camera: MapCameraPosition) {
        status.clearMapError()
        status.showNotice(strings.loadingMap)
        loadJob = scope.launch {
            try {
                val module = loadMapLibreBundle().await()
                if (disposed || root !== host) return@launch
                mapModule = module
                createMap(host, module, requireNotNull(latestState), camera)
            } catch (_: Throwable) {
                if (!disposed) status.showMapError(strings.mapLoadError)
            }
        }
    }

    /** Starts the map again where it was, like Retry in the Android app. */
    private fun retryMap() {
        val host = root ?: return
        val state = latestState ?: return
        val camera = map?.cameraPosition() ?: state.initialCamera
        loadJob?.cancel()
        follower.onMapGone(map)
        releaseCurrentMap()
        loadMap(host, camera)
    }

    fun update(host: HTMLDivElement, state: WebMapRenderState) {
        if (root !== host || disposed) return
        // Near me closed, by any way: a late answer of the browser no longer opens it again.
        if (latestState?.nearMe != null && state.nearMe == null) deviceLocation.isRequested = false
        latestState = state
        renderState(state)
        syncMap(state)
    }

    fun release(host: HTMLDivElement) {
        if (root !== host) return
        disposed = true
        loadJob?.cancel()
        loadJob = null
        deviceLocation.stop()
        follower.release(map)
        releaseCurrentMap()
        root = null
        mapContainer = null
        northResetButton = null
        zoomInButton = null
        zoomOutButton = null
        manualForm = null
        manualNameInput = null
        manualCoordinatesInput = null
        manualUnderstood = null
        manualError = null
        attributionButton = null
        attributionDetail = null
        launchAttribution = null
        layerSwitcher = null
        chipRow?.release()
        selectionCard.release()
        document.removeEventListener("keydown", escapeListener)
    }

    /** Shows a place of a sheet like a tapped favorite: in the middle, close enough to see the ground. */
    fun flyTo(location: PlaceLocation) {
        map?.let { flyToMarker(it, location) }
    }

    private fun buildDom(host: HTMLDivElement) {
        val canvasHost = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-canvas"
            setAttribute("data-testid", "map-canvas-host")
            // MapLibre adds its `maplibregl-map { position: relative; overflow: hidden }` class to
            // this element, and its lazy-loaded stylesheet arrives after ours, overriding the
            // `.cloudbase-map-canvas { position: absolute }` rule at equal specificity. That
            // collapsed the host to zero height and clipped the fully drawn map to nothing (a grey
            // rectangle on every platform). Inline styles outrank both stylesheets, so pin the
            // geometry here instead of in styles.css.
            style.position = "absolute"
            style.setProperty("inset", "0")
            style.width = "100%"
            style.height = "100%"
        }
        mapContainer = canvasHost
        host.appendChild(canvasHost)

        buildNavigation(host)
        buildManualAddForm(host)
        document.addEventListener("keydown", escapeListener)

        host.appendChild(status.element)
        follower.attach(host, onMessageShown = status::showNotice, onMessageCleared = status::clearNotice)

        // The card stands on the credits, however many lines they take, and the map buttons on the
        // card, or beside it on a short map.
        val bottom = (document.createElement("div") as HTMLDivElement).apply { className = "cloudbase-map-bottom" }
        val aboveCredits = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-above-credits"
        }
        buildMapButtons(aboveCredits, host)
        buildSelectionCard(aboveCredits)
        bottom.appendChild(aboveCredits)
        buildAttribution(bottom)
        host.appendChild(bottom)
    }

    /**
     * The search at the top left, under it the chips that lead to places, settings and the close button at the
     * top right;
     * what styles.css shows of those depends on the window and on the forecast beside the map.
     */
    private fun buildNavigation(host: HTMLDivElement) {
        host.appendChild(search.bar)
        host.appendChild(search.panel)
        (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-chips"
            appendChild(domChip(STAR_ICON_PATH, strings.navFavorites, "cloudbase-map-favorites", onFavoritesClick))
            val recent = strings.placeSheets.recent
            appendChild(domChip(HISTORY_ICON_PATH, recent, "cloudbase-map-recent", sheetCallbacks.onRecentClick))
            val launchSites = domChip(FLAG_ICON_PATH, strings.placeSheets.launchSites, "cloudbase-map-launch-sites") {
                sheetCallbacks.onLaunchSitesClick(map?.cameraPosition()?.center())
            }.also(::appendChild)
            chipRow = WebMapChipRow(this, launchSites)
        }.also(host::appendChild)
        host.appendChild(
            domIconButton(SETTINGS_ICON_PATH, strings.navSettings, "cloudbase-map-settings", onSettingsClick),
        )

        host.appendChild(
            domIconButton(CLOSE_ICON_PATH, strings.closeMap, "cloudbase-map-close", onClose),
        )
        host.appendChild(
            (document.createElement("div") as HTMLDivElement).apply {
                className = "cloudbase-panel-crosshair"
                setAttribute("aria-hidden", "true")
            },
        )
    }

    /**
     * From the top: add a place, north while the map is turned, the layers, + and − and, lowest, my location.
     * styles.css moves + and − beside the others on a short map.
     */
    private fun buildMapButtons(parent: HTMLDivElement, host: HTMLDivElement) {
        val group = (document.createElement("div") as HTMLDivElement).apply { className = "cloudbase-map-buttons" }
        // A pin with a plus, so that it does not look like the + of the zoom.
        val addPoint = domMapButton(ADD_LOCATION_ICON_PATH, strings.addLocationManually, "cloudbase-map-add-point") {
            showManualForm()
        }
        group.appendChild(addPoint)

        northResetButton = domButton("N", "cloudbase-map-north-reset") {
            map?.resetNorth()
        }.apply {
            title = strings.resetNorthContentDescription
            setAttribute("aria-label", strings.resetNorthContentDescription)
            style.display = "none"
        }
        group.appendChild(requireNotNull(northResetButton))

        layerSwitcher = WebMapLayerSwitcher(strings, onLayerSelected).also { it.addTo(group, host) }

        (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-zoom"
            zoomInButton = domMapButton(ZOOM_IN_ICON_PATH, strings.zoomIn, "cloudbase-map-zoom-in") { zoomStep(true) }
                .also(::appendChild)
            zoomOutButton = domMapButton(ZOOM_OUT_ICON_PATH, strings.zoomOut, "cloudbase-map-zoom-out") {
                zoomStep(false)
            }.also(::appendChild)
        }.also(group::appendChild)

        val geolocate = domButton("◎", "cloudbase-map-geolocate") { showNearMe() }.apply {
            title = strings.placeSheets.sheet.nearMe
            setAttribute("aria-label", strings.placeSheets.sheet.nearMe)
        }
        group.appendChild(geolocate)
        parent.appendChild(group)
    }

    /**
     * A step of + or − to the next whole level, around the middle of the map. An off button keeps the focus,
     * so it is only marked off and does nothing.
     */
    private fun zoomStep(zoomIn: Boolean) {
        val currentMap = map ?: return
        val zoom = currentMap.getZoom()
        val limits = currentMap.zoomLimits()
        if (if (zoomIn) !limits.canZoomIn(zoom) else !limits.canZoomOut(zoom)) return
        val target = zoomSteps.next(limits, zoom, isAnimating = isZoomStepRunning, zoomIn = zoomIn)
        currentMap.easeTo(zoomStepOptions(target, MapZoomLimits.STEP_MILLIS))
        // Read after easeTo, which ends the step before with a moveend; with reduced motion it ends at once.
        isZoomStepRunning = currentMap.isEasing()
    }

    private fun updateZoomButtons(currentMap: MapLibreMap) {
        val zoom = currentMap.getZoom()
        val limits = currentMap.zoomLimits()
        zoomInButton?.markOff(!limits.canZoomIn(zoom))
        zoomOutButton?.markOff(!limits.canZoomOut(zoom))
    }

    /** The one entry point of Near me: today the location button, later maybe a chip. */
    private fun showNearMe() {
        deviceLocation.request()
    }

    private fun buildSelectionCard(parent: HTMLDivElement) {
        selectionCard.build(
            parent = parent,
            onConfirm = ::confirmSelection,
            onClose = { if (latestState?.nearMe != null) nearMeCallbacks.onClosed() else onSelectionClosed() },
        )
    }

    private fun buildAttribution(parent: HTMLDivElement) {
        val credits = (document.createElement("div") as HTMLDivElement).apply { className = "cloudbase-map-credits" }
        parent.appendChild(credits)
        attributionButton = domButton("", "cloudbase-map-attribution-button") {
            val detail = attributionDetail ?: return@domButton
            val expanded = detail.style.display == "block"
            detail.style.display = if (expanded) "none" else "block"
            attributionButton?.setAttribute("aria-expanded", (!expanded).toString())
        }.apply {
            setAttribute("aria-expanded", "false")
        }
        attributionDetail = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-attribution-detail"
            style.display = "none"
        }
        launchAttribution = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-launch-attribution"
            setAttribute("data-testid", "launch-attribution")
            style.display = "none"
            appendChild(document.createTextNode(strings.launchSiteDataPrefix))
            LaunchSiteSources.all.forEachIndexed { index, source ->
                if (index > 0) appendChild(document.createTextNode(", "))
                appendChild(domLink(source.shortName, source.url))
            }
            appendChild(newLaunchSources)
            appendChild(document.createTextNode(" · "))
            appendChild(domLink(LaunchSiteSources.LICENCE, LaunchSiteSources.LICENCE_URL))
        }.also(credits::appendChild)

        (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-attribution"
            appendChild(requireNotNull(attributionButton))
            appendChild(requireNotNull(attributionDetail))
        }.also(credits::appendChild)
    }

    private fun buildManualAddForm(host: HTMLDivElement) {
        val nameInput = manualInput(strings.manualNamePlaceholder, strings.manualNameLabel, "manual-favorite-name")
        val coordinatesInput =
            manualInput("47.3769, 8.5417", strings.manualCoordinatesLabel, "manual-favorite-coordinates")
        manualNameInput = nameInput
        manualCoordinatesInput = coordinatesInput
        val understood = WebUnderstoodCoordinates(coordinatesInput)
        manualUnderstood = understood
        val help = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-manual-help"
            textContent = strings.manualCoordinatesHelp
        }
        manualError = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-manual-error"
            setAttribute("role", "alert")
            style.display = "none"
        }
        val actions = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-manual-actions"
            appendChild(domButton(strings.actionCancel, "cloudbase-map-manual-cancel") { hideManualForm() })
            appendChild(domButton(strings.actionSave, "cloudbase-map-manual-save") { submitManualForm() })
        }
        val heading = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-manual-heading"
            textContent = strings.addLocationHeading
        }
        manualForm = (document.createElement("div") as HTMLDivElement).apply {
            className = "cloudbase-map-manual-form"
            setAttribute("data-testid", "manual-favorite-form")
            setAttribute("role", "group")
            setAttribute("aria-label", strings.addLocationManually)
            style.display = "none"
            appendChild(heading)
            appendChild(nameInput)
            appendChild(coordinatesInput)
            appendChild(understood.line)
            appendChild(help)
            appendChild(requireNotNull(manualError))
            appendChild(actions)
        }.also(host::appendChild)
    }

    private fun manualInput(placeholderText: String, label: String, testId: String): HTMLInputElement {
        return (document.createElement("input") as HTMLInputElement).apply {
            type = "text"
            className = "cloudbase-map-manual-input"
            placeholder = placeholderText
            autocomplete = "off"
            setAttribute("aria-label", label)
            setAttribute("data-testid", testId)
            addEventListener("keydown", { event -> if (isEnterKey(event)) submitManualForm() })
        }
    }

    private fun showManualForm() {
        manualNameInput?.value = ""
        manualCoordinatesInput?.value = ""
        manualUnderstood?.update()
        manualError?.style?.display = "none"
        manualForm?.style?.display = "flex"
        manualNameInput?.focus()
    }

    private fun hideManualForm() {
        manualForm?.style?.display = "none"
    }

    private fun submitManualForm() {
        val name = manualNameInput?.value.orEmpty()
        val coordinates = manualCoordinatesInput?.value.orEmpty()
        when (val result = parseManualFavoriteInput(name, coordinates)) {
            is ManualFavoriteInputResult.Valid -> {
                onAddFavorite(result.input.toSavedPlace())
                hideManualForm()
                status.showNotice(strings.addedToFavorites.replace("%s", result.input.name))
            }
            is ManualFavoriteInputResult.Invalid -> {
                manualError?.apply {
                    textContent = strings.manualFavoriteErrorMessage(result.error)
                    style.display = "block"
                }
            }
        }
    }

    private fun createMap(
        host: HTMLDivElement,
        module: kotlin.js.JsAny,
        state: WebMapRenderState,
        camera: MapCameraPosition,
    ) {
        val container = mapContainer ?: return
        // The map before it can report its last stop after the camera was chosen, as when a phone turns during a glide.
        val stop = follower.waitingCenter
        val createdMap = createMapLibreMap(
            module = module,
            options = mapOptions(
                container = container,
                style = styleFor(state.layer),
                longitude = stop?.longitude ?: camera.longitude,
                latitude = stop?.latitude ?: camera.latitude,
                zoom = camera.zoom,
            ),
        )
        map = createdMap
        subscriptions += createdMap.on("data") { event ->
            if (isTileEvent(event)) hasTileSinceError = true
        }
        subscriptions += createdMap.on("idle") {
            if (hasTileSinceError) status.clearMapError()
        }
        subscriptions += createdMap.on("load") {
            // MapLibre also reports "load" when every tile failed: an error outlasts it.
            status.clearNotice(strings.loadingMap)
            createdMap.resize()
            saveCamera(createdMap)
            reportViewport(createdMap)
            updateNorthReset(createdMap)
            updateZoomButtons(createdMap)
        }
        // Also for a pinch, the wheel and the + and − keys of MapLibre while the map has the focus.
        subscriptions += createdMap.on("zoom") { updateZoomButtons(createdMap) }
        subscriptions += createdMap.on("moveend") {
            isZoomStepRunning = false
            saveCamera(createdMap)
            reportViewport(createdMap)
        }
        subscriptions += follower.listenTo(createdMap)
        subscriptions += createdMap.on("rotate") {
            updateNorthReset(createdMap)
        }
        subscriptions += createdMap.on("click") { event ->
            val point = eventLngLat(event)
            onMapClick(PlaceLocation(latitude = point.lat, longitude = point.longitude))
        }
        // The next press wins, which can drag the map; its own click waits anew. A double click zooms and chooses no
        // place; the second tap of a finger only shows by its zoom.
        subscriptions += listOf("mousedown", "touchstart", "dblclick", "zoomstart").map { type ->
            createdMap.on(type) { waitingTap?.cancel() }
        }
        subscriptions += createdMap.on("error") {
            hasTileSinceError = false
            status.showMapError(strings.mapProviderError)
        }
        // A taller map has a higher least zoom.
        resizeObserver = createResizeObserver {
            createdMap.resize()
            updateZoomButtons(createdMap)
        }.also { observer ->
            observer.observe(host)
        }
        syncMap(state, force = true)
        deviceLocation.showOn(module, createdMap)
    }

    /** Beside a forecast a tap loads the forecast there, so it waits for a second one. */
    private fun onMapClick(location: PlaceLocation) {
        waitingTap?.cancel()
        if (latestState?.pane == null) {
            onMapTap(location)
        } else {
            waitingTap = scope.launch {
                delay(DOUBLE_TAP_MILLIS)
                onMapTap(location)
            }
        }
    }

    private fun syncMap(state: WebMapRenderState, force: Boolean = false) {
        val currentMap = map ?: return
        if (force || appliedLayer != state.layer) {
            if (!force) currentMap.setStyle(styleFor(state.layer))
            appliedLayer = state.layer
        }
        follower.follow(state.pane?.forecastPlace, currentMap)
        val module = mapModule ?: return
        val desiredById = state.markers.associateBy { it.id }

        // Remove markers that disappeared or whose model changed; unchanged markers (e.g. the launch
        // flags, which dominate the count) are left in the DOM untouched, so no SVG is regenerated.
        markers.keys.toList().forEach { id ->
            val desired = desiredById[id]
            if (desired == null || desired != markers[id]?.model) {
                markers.remove(id)?.marker?.remove()
            }
        }

        // Add markers that are new or were just invalidated, preserving the intended draw order.
        state.markers.forEach { markerModel ->
            if (markers.containsKey(markerModel.id)) return@forEach
            val marker = createMapLibreMarker(module, markerOptionsFor(markerModel.kind))
                .setLngLat(lngLat(markerModel.location.longitude, markerModel.location.latitude))
                .addTo(currentMap)
            configureMarkerElement(marker.getElement(), markerModel, currentMap)
            markers[markerModel.id] = TrackedMarker(markerModel, marker)
        }
    }

    private fun configureMarkerElement(
        element: HTMLElement,
        markerModel: WebMapMarker,
        currentMap: MapLibreMap,
    ) {
        element.title = markerModel.title
        element.setAttribute("aria-label", markerModel.title)
        if (markerModel.kind.isFavorite) {
            element.classList.add(FAVORITE_MARKER_CLASS)
            element.appendChild(
                (document.createElement("span") as HTMLElement).apply {
                    className = "cloudbase-map-point-label"
                    textContent = markerModel.title
                },
            )
        }
        when (markerModel.kind) {
            WebMapMarkerKind.FAVORITE -> {
                element.style.cursor = "pointer"
                element.addEventListener("click", { event ->
                    event.stopPropagation()
                    onMapTap(markerModel.location)
                    if (latestState?.pane == null) flyToMarker(currentMap, markerModel.location)
                })
            }
            WebMapMarkerKind.LAUNCH_SITE, WebMapMarkerKind.FAVORITE_LAUNCH_SITE -> {
                val existingClass = element.className
                element.className =
                    if (existingClass.isBlank()) LAUNCH_MARKER_CLASS else "$existingClass $LAUNCH_MARKER_CLASS"
                element.setAttribute("data-launch-site-id", markerModel.launchSite?.id.orEmpty())
                markerModel.number?.let { element.appendChild(flagNumberBadge(it)) }
                element.style.cursor = "pointer"
                element.addEventListener("click", { event ->
                    event.stopPropagation()
                    // The flag of a favorite on a launch site shows the site but opens the favorite.
                    onLaunchSiteTap(markerModel)
                })
            }
            WebMapMarkerKind.SELECTED -> Unit
        }
    }

    private fun flyToMarker(currentMap: MapLibreMap, location: PlaceLocation) {
        follower.flyTo(currentMap, location.toMapLocation(), maxOf(currentMap.getZoom(), DEVICE_LOCATION_ZOOM))
    }

    private fun renderState(state: WebMapRenderState) {
        root?.classList?.apply {
            toggle("cloudbase-map-with-navigation", state.showsNavigation)
            toggle("cloudbase-map-closable", state.pane?.canClose == true)
            toggle("cloudbase-map-centered", state.pane?.forecastPlace != null)
        }
        layerSwitcher?.show(state.layer)
        val nearMe = state.nearMe
        if (nearMe != null) selectionCard.showNearMe(nearMe, state.nearMeStatus) else selectionCard.showSelection(state)
        attributionButton?.textContent = state.layer.attributionCompact
        attributionDetail?.textContent = state.layer.attributionFull
        newLaunchSources.textContent = state.newLaunchSources.joinToString("") { ", $it" }
        launchAttribution?.style?.display = if (state.showLaunchSites) "block" else "none"
        chipRow?.showLaunchSites(state.showLaunchSites)
        root?.classList?.toggle("cloudbase-map-with-search", state.search != null)
        state.search?.let(search::render)
        root?.let { host -> search.coverMap(host, state.search?.isOpen == true) }
    }

    private fun confirmSelection() {
        val nearMeAction = latestState?.nearMe?.action
        if (nearMeAction != null) {
            if (nearMeAction == NearMeAction.RETRY) showNearMe() else nearMeCallbacks.onAction(nearMeAction)
            return
        }
        latestState?.markers
            ?.firstOrNull { it.kind == WebMapMarkerKind.SELECTED }
            ?.location
            ?.let(onLocationConfirmed)
    }

    private fun saveCamera(currentMap: MapLibreMap) {
        onCameraChanged(currentMap.cameraPosition())
    }

    private fun updateNorthReset(currentMap: MapLibreMap) {
        val rotated = abs(currentMap.getBearing()) > BEARING_EPSILON_DEGREES
        northResetButton?.style?.display = if (rotated) "flex" else "none"
    }

    private fun reportViewport(currentMap: MapLibreMap) {
        val bounds = currentMap.getBounds()
        onViewportChanged(
            LaunchSiteBounds.normalizedForMap(
                north = bounds.getNorth(),
                south = bounds.getSouth(),
                west = bounds.getWest(),
                east = bounds.getEast(),
                zoom = currentMap.getZoom(),
            ),
        )
    }

    private fun releaseCurrentMap() {
        waitingTap?.cancel()
        resizeObserver?.disconnect()
        resizeObserver = null
        subscriptions.forEach(MapLibreSubscription::unsubscribe)
        subscriptions.clear()
        markers.values.forEach { it.marker.remove() }
        markers.clear()
        deviceLocation.hide()
        hasTileSinceError = false
        map?.remove()
        map = null
        mapModule = null
        appliedLayer = null
    }

    // Pairs a live MapLibre marker with the model it was built from, so [syncMap] can tell whether a
    // marker of the same id still represents the same content and can be left in place.
    private class TrackedMarker(
        val model: WebMapMarker,
        val marker: MapLibreMarker,
    )
}

private val WebMapMarkerKind.isFavorite: Boolean
    get() = this == WebMapMarkerKind.FAVORITE || this == WebMapMarkerKind.FAVORITE_LAUNCH_SITE

// Launch sites (and favorites saved on them) render as flags; plain favorites and the selected
// point keep MapLibre's default teardrop pin, distinguished only by color.
private fun markerOptionsFor(kind: WebMapMarkerKind): kotlin.js.JsAny = when (kind) {
    WebMapMarkerKind.LAUNCH_SITE -> flagMarkerOptions(LAUNCH_SITE_MARKER_COLOR)
    WebMapMarkerKind.FAVORITE_LAUNCH_SITE -> flagMarkerOptions(FAVORITE_MARKER_COLOR)
    WebMapMarkerKind.FAVORITE -> markerOptions(FAVORITE_MARKER_COLOR)
    WebMapMarkerKind.SELECTED -> markerOptions(SELECTED_MARKER_COLOR)
}

private fun styleFor(layer: MapLayerPreference): kotlin.js.JsAny {
    return when (val style = buildWebMapStyle(layer, yesterdayUtcDate())) {
        is WebMapStyle.Url -> styleValue(style.value, isJson = false)
        is WebMapStyle.Raster -> styleValue(style.toMapLibreJson(), isJson = true)
    }
}

/** Rounded like the name of a bare point in the Android app. */
internal fun formatCoordinates(location: PlaceLocation): String =
    SavedPlace.fromCoordinates(location.latitude, location.longitude).name

private fun SavedPlace.toLocation(): PlaceLocation {
    return PlaceLocation(latitude = latitude, longitude = longitude, name = name)
}

// Default camera matches the Android app: Berlin at zoom 5.5 when no location, saved camera, or
// favorite is available.
private val DEFAULT_MAP_CAMERA = MapCameraPosition(
    latitude = 52.5200,
    longitude = 13.4050,
    zoom = DEFAULT_MAP_ZOOM,
)

private const val SELECTED_MARKER_ID = "selected-location"
private const val SELECTED_MARKER_COLOR = "#e64a5b"
private const val FAVORITE_MARKER_COLOR = "#ffc107"
private const val LAUNCH_SITE_MARKER_COLOR = "#00796b"
private const val LAUNCH_MARKER_CLASS = "cloudbase-launch-marker"
private const val FAVORITE_MARKER_CLASS = "cloudbase-favorite-marker"
private const val INITIAL_MAP_ZOOM = 10.0
private const val DEFAULT_MAP_ZOOM = 5.5
private const val DEVICE_LOCATION_ZOOM = 12.0
private const val BEARING_EPSILON_DEGREES = 0.5

/** The time for the second tap on Android. */
private const val DOUBLE_TAP_MILLIS = 300L

@Preview
@Composable
private fun WebMapDestinationPreview() {
    WebMapDestination(
        routeState = WebPreviewData.mapRoute,
        preferences = WebPreviewData.preferences,
        favoritePlaces = WebPreviewData.favoritePlaces,
        savedCamera = null,
        launchSiteRepository = WebPreviewData.launchSiteRepository,
        onMapLayerSelected = {},
        onLocationConfirmed = {},
        onCameraChanged = {},
        onAddFavorite = {},
        onFavoritesClick = {},
        onSettingsClick = {},
        places = WebPreviewData.mapPlaces,
    )
}
