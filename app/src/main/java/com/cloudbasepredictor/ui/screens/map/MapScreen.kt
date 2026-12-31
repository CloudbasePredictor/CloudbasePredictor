package com.cloudbasepredictor.ui.screens.map

import androidx.compose.ui.semantics.clearAndSetSemantics
import com.cloudbasepredictor.ui.places.MapPlacesSheet
import com.cloudbasepredictor.ui.places.MapSearchEffects
import com.cloudbasepredictor.data.search.PlaceSearch
import android.content.res.Resources
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Stable
import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.MapPlacesInputs
import com.cloudbasepredictor.ui.places.MapPlacesSheetsEffects
import com.cloudbasepredictor.ui.places.rememberMapPlacesSheetsState
import com.cloudbasepredictor.ui.places.LocationAccess
import com.cloudbasepredictor.ui.places.NearMeAction
import com.cloudbasepredictor.ui.places.NearMeEffects
import com.cloudbasepredictor.ui.places.NearMeState
import com.cloudbasepredictor.ui.places.NearMeStatus
import com.cloudbasepredictor.ui.places.rememberNearMeState
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.language.current
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudbasepredictor.BuildConfig
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapZoomLimits
import com.cloudbasepredictor.data.map.MapZoomSteps
import com.cloudbasepredictor.model.LaunchSiteSources
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.ForecastMapTimer
import com.cloudbasepredictor.ui.components.MapAttributionStrip
import com.cloudbasepredictor.ui.components.MapCrosshair
import com.cloudbasepredictor.ui.map.mapLayerAttributionDetailRes
import com.cloudbasepredictor.ui.map.mapLayerAttributionRes
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraState
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.compose.location.DesiredAccuracy
import org.maplibre.compose.location.LocationPuck
import org.maplibre.compose.location.rememberDefaultLocationProvider
import org.maplibre.compose.location.rememberNullLocationProvider
import org.maplibre.compose.location.rememberUserLocationState
import org.maplibre.spatialk.geojson.Position
import kotlin.math.log2
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val USER_LOCATION_LAYER_ID_PREFIX = "user-location"
private const val DEVICE_LOCATION_MIN_ZOOM = 12.0
private val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

@Composable
fun MapRoute(
    onOpenForecast: (PlaceLocation) -> Unit,
    onOpenSettings: () -> Unit,
    onFavoritesClick: () -> Unit,
    hasNavigationRail: Boolean = false,
    pane: MapPane? = null,
    /** The place of a forecast to go to and select, until [onPlaceShown]. */
    placeToShow: PlaceLocation? = null,
    onPlaceShown: () -> Unit = {},
    viewModel: MapViewModel = metroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentPlaces by viewModel.recentPlaces.collectAsStateWithLifecycle()
    val displayUnits by viewModel.displayUnits.collectAsStateWithLifecycle()
    val translationCatalog = rememberLaunchTextCatalog(viewModel, uiState.showLaunchSites)
    val translatedLaunchTexts by viewModel.launchTextTranslations.translated.collectAsStateWithLifecycle()

    // The panes beside the map change what opening a forecast means, while this keeps collecting.
    val openForecast by rememberUpdatedState(onOpenForecast)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            if (event is MapEvent.OpenForecast) openForecast(event.placeLocation)
        }
    }

    MapScreen(
        uiState = uiState,
        // In a pane a tap opens the forecast at once.
        onMapTapped = { latitude, longitude ->
            viewModel.selectPoint(latitude, longitude)
            if (pane != null) viewModel.openSelectedForecast()
        },
        onFavoriteTapped = { place ->
            viewModel.selectFavoritePlace(place)
            if (pane != null) viewModel.openSelectedForecast()
        },
        onLaunchSiteTapped = { site ->
            viewModel.selectLaunchSite(site)
            if (pane != null) viewModel.openSelectedForecast()
        },
        onOpenForecast = viewModel::openSelectedForecast,
        onOpenForecastAt = viewModel::openForecastAt,
        onDismissSelection = viewModel::clearSelection,
        onSaveCameraPosition = viewModel::saveCameraPosition,
        onFavoritesClick = onFavoritesClick,
        onOpenSettings = onOpenSettings,
        onMapLayerSelected = viewModel::selectMapLayer,
        onVisibleBoundsChanged = viewModel::loadLaunchSitesForVisibleBounds,
        hasNavigationRail = hasNavigationRail,
        pane = pane,
        lastCamera = viewModel.lastCamera,
        placeToShow = placeToShow,
        onPlaceShown = { place ->
            viewModel.selectForecastPlace(place)
            onPlaceShown()
        },
        places = MapPlacesState(
            recentPlaces = recentPlaces,
            altitudeUnit = displayUnits.altitude,
            loadLaunchSites = viewModel::sheetLaunchSites,
            onPlaceSelected = { row -> viewModel.selectSheetPlace(row, openForecast = pane != null) },
            onAddFavorite = viewModel::addFavorite,
            onClearRecent = viewModel::clearRecentPlaces,
            onDeviceLocationChanged = viewModel::updateDeviceLocation,
            placeSearch = viewModel.placeSearch,
            translatedLaunchTexts = translatedLaunchTexts,
            onLaunchTextsTranslated = viewModel.launchTextTranslations::choose,
            translationCatalog = translationCatalog,
        ),
    )
}

@Composable
private fun rememberLaunchTextCatalog(viewModel: MapViewModel, showLaunchSites: Boolean): LaunchTextCatalog? {
    val languageTag = AppLanguage.current().languageTag
        ?: Resources.getSystem().configuration.locales[0].toLanguageTag()
    val translationFlow = remember(viewModel, languageTag, showLaunchSites) {
        if (showLaunchSites) viewModel.translations(languageTag) else emptyFlow()
    }
    val translationCatalog by translationFlow.collectAsStateWithLifecycle(initialValue = null)
    return translationCatalog?.takeIf { showLaunchSites && it.language == languageTag }
}

/** What the Recent and Launch sites sheets and the card of a launch site show and do. */
class MapPlacesState(
    val recentPlaces: List<RecentPlace> = emptyList(),
    val altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
    /** The launch sites of the sheet within these bounds. */
    val loadLaunchSites: suspend (LaunchSiteBounds) -> List<ParaglidingLaunchSite> = { emptyList() },
    val onPlaceSelected: (PlaceSheetRow) -> Unit = {},
    val onAddFavorite: (PlaceLocation) -> Unit = {},
    val onClearRecent: () -> Unit = {},
    val onDeviceLocationChanged: (PlaceLocation?) -> Unit = {},
    /** The search by name; null leaves the bar of the search out. */
    val placeSearch: PlaceSearch? = null,
    /** The languages whose translation the card of a launch site shows. */
    val translatedLaunchTexts: Set<LaunchTextLanguages> = emptySet(),
    /** Shows the translations, or the originals, of texts in these languages from now on. */
    val onLaunchTextsTranslated: (Set<LaunchTextLanguages>, Boolean) -> Unit = { _, _ -> },
    val translationCatalog: LaunchTextCatalog? = null,
)

@SuppressLint("MissingPermission")
@Composable
fun MapScreen(
    uiState: MapUiState,
    onMapTapped: (Double, Double) -> Unit,
    onFavoriteTapped: (SavedPlace) -> Unit,
    onLaunchSiteTapped: (ParaglidingLaunchSite) -> Unit,
    onOpenForecast: () -> Unit,
    /** The forecast of the place of the device, from the "My location" card. */
    onOpenForecastAt: (PlaceLocation) -> Unit = {},
    onDismissSelection: () -> Unit = {},
    onSaveCameraPosition: (Double, Double, Double) -> Unit,
    onFavoritesClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onMapLayerSelected: (MapLayerPreference) -> Unit = {},
    onVisibleBoundsChanged: (north: Double, south: Double, west: Double, east: Double, zoom: Double) -> Unit = { _, _, _, _, _ -> },
    hasNavigationRail: Boolean = false,
    pane: MapPane? = null,
    /** The place of a forecast to go to, until [onPlaceShown], which selects it. */
    placeToShow: PlaceLocation? = null,
    onPlaceShown: (PlaceLocation) -> Unit = {},
    /** Where a map that comes back to the screen was. */
    lastCamera: MapCameraData? = null,
    places: MapPlacesState = MapPlacesState(),
    modifier: Modifier = Modifier,
    nearMe: NearMeState = rememberNearMeState(),
    /** Why the map could not be loaded; null while it loads and once it shows. */
    mapLoadErrorState: MutableState<String?> = rememberSaveable { mutableStateOf(null) },
) {
    val context = LocalContext.current
    val unavailableMessage = stringResource(R.string.map_unavailable_message)
    val scope = rememberCoroutineScope()
    var mapRetryKey by rememberSaveable { mutableIntStateOf(0) }
    var mapLoadError by mapLoadErrorState
    var hasLocationPermission by remember { mutableStateOf(context.hasAnyLocationPermission()) }

    LaunchedEffect(mapLoadError) {
        val error = mapLoadError ?: return@LaunchedEffect
        if (BuildConfig.DEBUG) {
            Toast.makeText(
                context.applicationContext,
                error,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    val initialCamera = uiState.initialCamera
    val cameraState = rememberCameraState(
        firstPosition = CameraPosition(
            target = if (initialCamera != null) {
                Position(longitude = initialCamera.longitude, latitude = initialCamera.latitude)
            } else {
                Position(longitude = 13.4050, latitude = 52.5200)
            },
            zoom = initialCamera?.zoom ?: 5.5,
        )
    )
    // The state saved with the page can be older than the last map on the screen, and must not win.
    LaunchedEffect(Unit) {
        if (lastCamera != null) {
            cameraState.position = cameraState.position.copy(
                target = Position(longitude = lastCamera.longitude, latitude = lastCamera.latitude),
                zoom = lastCamera.zoom,
            )
        }
    }
    val locationProvider = if (hasLocationPermission) {
        rememberDefaultLocationProvider(
            updateInterval = 5.seconds,
            desiredAccuracy = DesiredAccuracy.Balanced,
            minDistanceMeters = 5.0,
        )
    } else {
        rememberNullLocationProvider()
    }
    val userLocationState = rememberUserLocationState(locationProvider)
    val deviceLocation = userLocationState.location?.position
        ?.takeIf { hasLocationPermission }
        ?.let { PlaceLocation(latitude = it.latitude, longitude = it.longitude) }
    LaunchedEffect(deviceLocation) {
        places.onDeviceLocationChanged(deviceLocation)
        nearMe.locationChanged(deviceLocation)
    }
    // The system always answers its question, however long the user reads it; the card waits for that answer.
    NearMeEffects(nearMe, timesQuestion = false)

    // The permission may have changed in the settings, however the user went there, or the system may have taken
    // it while the app was away: the card says so. A preview shows the status that it was given.
    val isPreview = LocalInspectionMode.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasLocationPermission = context.hasAnyLocationPermission()
        val status = nearMe.status
        when {
            isPreview -> Unit
            hasLocationPermission && status == NearMeStatus.Denied -> nearMe.allowed(deviceLocation)
            !hasLocationPermission && (status == NearMeStatus.Waiting || status == NearMeStatus.TimedOut) ->
                nearMe.denied()
        }
    }

    fun requestLaunchSitesForVisibleBounds() {
        if (!uiState.showLaunchSites) return

        val bounds = cameraState.projection?.queryVisibleBoundingBox() ?: return
        onVisibleBoundsChanged(
            bounds.north,
            bounds.south,
            bounds.west,
            bounds.east,
            cameraState.position.zoom,
        )
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissionResults ->
        val permissionGranted = permissionResults.hasAnyLocationPermissionGrant()
        hasLocationPermission = permissionGranted
        // Refused for good, the system answers at once without asking; the card leads to the settings either way.
        if (permissionGranted) nearMe.allowed(deviceLocation) else nearMe.denied()
    }

    // The device was found: the map goes there.
    LaunchedEffect(nearMe.flyTarget) {
        val target = nearMe.flyTarget ?: return@LaunchedEffect
        val position = Position(longitude = target.location.longitude, latitude = target.location.latitude)
        cameraState.animateTo(cameraPositionForDeviceLocation(cameraState.position, position))
    }

    LaunchedEffect(uiState.showLaunchSites) {
        if (uiState.showLaunchSites) {
            requestLaunchSitesForVisibleBounds()
        }
    }

    LaunchedEffect(cameraState) {
        snapshotFlow { cameraState.isCameraMoving }
            .drop(1)
            .collectLatest { isMoving ->
                if (!isMoving) {
                    requestLaunchSitesForVisibleBounds()
                }
            }
    }

    DisposableEffect(Unit) {
        onDispose {
            val pos = cameraState.position
            onSaveCameraPosition(
                pos.target.latitude,
                pos.target.longitude,
                pos.zoom,
            )
        }
    }

    if (pane != null) MapFollowedByForecast(cameraState, pane)
    val selection = if (pane == null) uiState else pane.selectionIn(uiState)
    val markerLayerData = buildMapMarkerLayerData(selection)

    val baseMapAttributionText = stringResource(mapLayerAttributionRes(uiState.mapLayer))
    val mapAttributionText = if (uiState.showLaunchSites) {
        stringResource(
            R.string.map_attribution_combined_format,
            baseMapAttributionText,
            LaunchSiteSources.shortCredit(uiState.launchSites),
        )
    } else {
        baseMapAttributionText
    }
    val baseMapAttributionDetailText = mapLayerAttributionDetailRes(uiState.mapLayer)?.let { detailRes ->
        stringResource(detailRes)
    }
    val mapAttributionDetailText = if (uiState.showLaunchSites) {
        listOfNotNull(
            baseMapAttributionDetailText,
            stringResource(R.string.map_attribution_launch_sites, LaunchSiteSources.fullCredit(uiState.launchSites)),
        ).joinToString("\n")
    } else {
        baseMapAttributionDetailText
    }

    LaunchedEffect(uiState.mapLayer) {
        mapLoadError = null
    }

    val sheets = rememberMapPlacesSheetsState()
    val nearMeTexts = rememberNearMeTexts()
    val sheetStrings = rememberPlacesSheetStrings()
    val timeFormat = rememberLocalTimeFormat()
    sheets.deviceLocation = deviceLocation
    val favorites = uiState.favoritePlaces
    sheets.inputs = remember(favorites, places.recentPlaces, places.altitudeUnit, sheetStrings, timeFormat) {
        MapPlacesInputs(
            favorites = favorites,
            recent = places.recentPlaces,
            altitudeUnit = places.altitudeUnit,
            texts = sheetStrings.rows,
            timeFormat = timeFormat,
            nowMillis = System::currentTimeMillis,
        )
    }
    val cameraTarget = {
        cameraState.position.target.let { PlaceLocation(latitude = it.latitude, longitude = it.longitude) }
    }
    MapPlacesSheetsEffects(
        state = sheets,
        showLaunchSites = uiState.showLaunchSites,
        mapCenter = cameraTarget,
        loadLaunchSites = places.loadLaunchSites,
    )
    places.placeSearch?.let { search -> MapSearchEffects(state = sheets, placeSearch = search, origin = cameraTarget) }
    // A row closed its sheet; the map flies to the place.
    LaunchedEffect(sheets.flyTarget) {
        val target = sheets.flyTarget ?: return@LaunchedEffect
        cameraState.animateTo(cameraState.position.atPlace(target.location))
    }

    val windowSize = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    LaunchedEffect(placeToShow) {
        val place = placeToShow ?: return@LaunchedEffect
        val isSelected = uiState.isSelected(place)
        if (!isSelected) sheets.forgetBehindCard()
        // The map is new on the screen, so it starts there without a flight.
        if (!isSelected || !cameraState.position.shows(place, windowSize)) {
            cameraState.position = cameraState.position.atPlace(place)
        }
        onPlaceShown(place)
    }

    /** The one entry point of Near me: today the location button, later maybe a chip. */
    fun showNearMe() {
        sheets.forgetBehindCard()
        onDismissSelection()
        val permissionGranted = context.hasAnyLocationPermission()
        hasLocationPermission = permissionGranted
        if (permissionGranted) {
            nearMe.start(LocationAccess.ALLOWED, deviceLocation)
        } else {
            nearMe.start(LocationAccess.ASK, null)
            locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    fun onNearMeAction(action: NearMeAction) {
        when (action) {
            NearMeAction.SHOW_FORECAST -> (nearMe.status as? NearMeStatus.Found)?.let {
                // The forecast takes over; beside the map its place is the selection now.
                nearMe.dismiss()
                onOpenForecastAt(it.location)
            }
            NearMeAction.RETRY -> showNearMe()
            NearMeAction.OPEN_SETTINGS -> context.startActivity(context.appSettingsIntent())
        }
    }

    val hasSelection = uiState.selectedPlace != null || uiState.selectedLaunchSite != null
    LaunchedEffect(hasSelection) { if (!hasSelection) sheets.forgetBehindCard() }
    // A new selection, from any source, takes the place of the "My location" card. Near me clears the selection
    // when it starts, so any selection after that is a new one.
    LaunchedEffect(uiState.selectedPlace, uiState.selectedLaunchSite) { if (hasSelection) nearMe.dismiss() }
    // Back closes the results of the search, then empties its field.
    BackHandler(enabled = sheets.openSheet == MapPlacesSheet.SEARCH, onBack = sheets::dismiss)
    BackHandler(enabled = sheets.openSheet == null && !hasSelection && sheets.search.text.isNotEmpty()) {
        sheets.search.text = ""
    }
    // Back from the card of a place of a sheet goes back to the sheet, at the same row.
    BackHandler(enabled = sheets.reopensOnBack && hasSelection) {
        onDismissSelection()
        sheets.reopenBehindCard()
    }
    // Back closes the "My location" card.
    BackHandler(enabled = nearMe.isShown) { nearMe.dismiss() }
    val numberedLaunchSites = sheets.numbers.let { numbers ->
        uiState.launchSites.mapNotNull { site -> numbers[site.id]?.let { NumberedLaunchSite(site, it) } }
    }

    // The height of the map sets its least zoom.
    var mapHeight by remember { mutableIntStateOf(0) }
    val zoomLimits = mapZoomLimits(with(LocalDensity.current) { mapHeight.toDp() })
    // The open search covers the map: what is behind it leaves the tree of screen readers.
    val behindSearch = if (sheets.openSheet == MapPlacesSheet.SEARCH) Modifier.clearAndSetSemantics {} else Modifier
    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize().onSizeChanged { mapHeight = it.height }.then(behindSearch)) {
            key(mapRetryKey, uiState.mapLayer) {
                MapContent(
                    mapLayer = uiState.mapLayer,
                    showLaunchSites = uiState.showLaunchSites,
                    cameraState = cameraState,
                    markerLayerData = markerLayerData,
                    onMapLoadFailed = { reason ->
                        mapLoadError = reason?.takeIf { it.isNotBlank() } ?: unavailableMessage
                    },
                    onMapLoadFinished = {
                        mapLoadError = null
                        requestLaunchSitesForVisibleBounds()
                    },
                    // Another place on the map: Back no longer reopens the sheet, as in the browser.
                    onMapTapped = { latitude, longitude ->
                        sheets.forgetBehindCard()
                        onMapTapped(latitude, longitude)
                    },
                    onFavoriteTapped = { place ->
                        sheets.forgetBehindCard()
                        onFavoriteTapped(place)
                    },
                    onLaunchSiteTapped = { site ->
                        sheets.forgetBehindCard()
                        onLaunchSiteTapped(site)
                    },
                    launchSiteNumbers = numberedLaunchSites,
                    locationLayer = {
                        if (hasLocationPermission && userLocationState.location != null) {
                            LocationPuck(
                                idPrefix = USER_LOCATION_LAYER_ID_PREFIX,
                                locationState = userLocationState,
                                cameraState = cameraState,
                            )
                        }
                    },
                )
            }
        }

        if (pane?.isFollowedByForecast == true) MapCrosshair(modifier = Modifier.align(Alignment.Center))

        // System bars draw theme-coloured icons over the map; the scrims keep them visible.
        if (pane?.isBelowForecast != true) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = SYSTEM_BAR_SCRIM_ALPHA)),
            )
        }
        // At the bottom the attribution strip stands behind the navigation bar instead of a scrim.

        MapChrome(
            modifier = behindSearch,
            mapLayer = uiState.mapLayer,
            bearing = cameraState.position.bearing,
            onFavoritesClick = onFavoritesClick,
            onRecentClick = sheets::openRecent,
            onLaunchSitesClick = { sheets.openLaunchSites(cameraTarget()) }.takeIf { uiState.showLaunchSites },
            onSettingsClick = onOpenSettings,
            onNearMeClick = ::showNearMe,
            searchBar = places.placeSearch?.let {
                { barModifier ->
                    MapSearchBar(
                        text = sheets.search.text,
                        strings = sheetStrings.search,
                        onClick = sheets::openSearch,
                        onClear = { sheets.search.text = "" },
                        modifier = barModifier,
                    )
                }
            },
            onResetNorthClick = {
                scope.launch {
                    cameraState.animateTo(cameraState.position.copy(bearing = 0.0))
                }
            },
            onMapLayerSelected = onMapLayerSelected,
            zoom = rememberMapZoomControls(cameraState, zoomLimits),
            showsNavigation = !hasNavigationRail,
            onClose = pane?.onClose,
            timer = { if (pane != null) ForecastMapTimer(pane.loader.timer, pane.loader.loads.nowMillis) },
            card = {
                val nearMeCard = nearMe.card(nearMeTexts)
                val shownPlace = uiState.selectedPlace.takeIf { pane == null }
                // In a pane the place of the forecast is always selected; only a tap shows its launch site.
                val shownFavoriteLaunchSite = markerLayerData.selectedFavoriteLaunchSite.takeIf {
                    pane == null || pane.isAtForecast(uiState.selectedPlace) || selection.selectedLaunchSite != null
                }
                val card = @Composable {
                    if (nearMeCard != null) {
                        MapNearMeCard(card = nearMeCard, onAction = ::onNearMeAction, onDismiss = nearMe::dismiss)
                    } else {
                        MapSelectionCards(
                            selectedPlace = shownPlace,
                            selectedLaunchSite = selection.selectedLaunchSite,
                            selectedFavoriteLaunchSite = shownFavoriteLaunchSite,
                            onOpenForecast = onOpenForecast.takeIf { pane == null },
                            onDismissSelection = onDismissSelection,
                            altitudeUnit = places.altitudeUnit,
                            translatedTexts = places.translatedLaunchTexts,
                            onTextsTranslated = places.onLaunchTextsTranslated,
                            translationCatalog = places.translationCatalog,
                        )
                    }
                }
                if (mapLoadError == null) {
                    card()
                } else {
                    MapUnavailableCards(
                        onRetry = {
                            mapLoadError = null
                            mapRetryKey++
                        },
                        // In a pane the card of a selection only describes the place of the open forecast.
                        isCardFirst = nearMeCard != null || pane == null,
                        card = card.takeIf {
                            nearMeCard != null || shownPlace != null || selection.selectedLaunchSite != null ||
                                shownFavoriteLaunchSite != null
                        },
                    )
                }
            },
            attribution = {
                MapAttributionStrip(
                    text = mapAttributionText,
                    detailText = mapAttributionDetailText,
                )
            },
        )
        if (sheets.openSheet == MapPlacesSheet.SEARCH && pane == null) {
            MapSearchPanel(
                state = sheets,
                strings = sheetStrings,
                onRowClick = places.onPlaceSelected,
                onStarClick = { row -> places.onAddFavorite(row.location) },
            )
        }
    }

    if (sheets.openSheet == MapPlacesSheet.SEARCH && pane != null) {
        MapSearchWindow(
            state = sheets,
            strings = sheetStrings,
            onRowClick = places.onPlaceSelected,
            onStarClick = { row -> places.onAddFavorite(row.location) },
        )
    }
    val openSheet = sheets.openSheet?.takeIf { it != MapPlacesSheet.SEARCH }
    if (openSheet != null) {
        MapPlacesSheet(
            state = sheets,
            sheet = openSheet,
            strings = sheetStrings,
            onRowClick = places.onPlaceSelected,
            onStarClick = { row -> places.onAddFavorite(row.location) },
            onClearRecent = places.onClearRecent,
        )
    }
}

/**
 * The zoom range of maplibre-compose's map, which [MapContent] keeps: the buttons turn off where pinches stop.
 * MapGesturesTest zooms to both ends with the buttons, so a change of the library's range shows there.
 */
internal val MAP_ZOOM_LIMITS = MapZoomLimits(min = 0.0, max = 20.0)

/**
 * The zoom limits that a map of [height] really has: MapLibre does not zoom out further than where the
 * world, 512 dp high at zoom 0, is as high as the map.
 */
internal fun mapZoomLimits(height: Dp): MapZoomLimits {
    val worldFloor = if (height.value > 0f) log2(height.value / MAP_WORLD_HEIGHT_AT_ZOOM_0_DP) else 0.0
    return MAP_ZOOM_LIMITS.copy(min = maxOf(MAP_ZOOM_LIMITS.min, worldFloor))
}

internal const val MAP_WORLD_HEIGHT_AT_ZOOM_0_DP = 512.0

/**
 * The + and − of the map: a step to the next whole level around the middle of the map, each button off at
 * its limit. Reads the zoom only to turn the buttons on and off, so the screen does not recompose for each
 * frame of a pinch.
 */
@Composable
private fun rememberMapZoomControls(cameraState: CameraState, limits: MapZoomLimits): MapZoomControls {
    val scope = rememberCoroutineScope()
    val steps = remember { MapZoomSteps() }
    var step by remember { mutableStateOf<Job?>(null) }
    val canZoomIn by remember(cameraState, limits) { derivedStateOf { limits.canZoomIn(cameraState.position.zoom) } }
    val canZoomOut by remember(cameraState, limits) { derivedStateOf { limits.canZoomOut(cameraState.position.zoom) } }
    fun zoom(zoomIn: Boolean) {
        val position = cameraState.position
        val target = steps.next(limits, position.zoom, isAnimating = step?.isActive == true, zoomIn = zoomIn)
        step = scope.launch {
            cameraState.animateTo(position.copy(zoom = target), duration = MapZoomLimits.STEP_MILLIS.milliseconds)
        }
    }
    return MapZoomControls(
        canZoomIn = canZoomIn,
        canZoomOut = canZoomOut,
        onZoomIn = { zoom(zoomIn = true) },
        onZoomOut = { zoom(zoomIn = false) },
    )
}

private const val SYSTEM_BAR_SCRIM_ALPHA = 0.7f

private fun cameraPositionForDeviceLocation(
    currentPosition: CameraPosition,
    devicePosition: Position,
): CameraPosition {
    return currentPosition.copy(
        target = devicePosition,
        zoom = currentPosition.zoom.coerceAtLeast(DEVICE_LOCATION_MIN_ZOOM),
    )
}

private fun Context.hasAnyLocationPermission(): Boolean {
    return LOCATION_PERMISSIONS.any { permission ->
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
}

private fun Context.appSettingsIntent() =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

private fun Map<String, Boolean>.hasAnyLocationPermissionGrant(): Boolean {
    return LOCATION_PERMISSIONS.any { permission -> this[permission] == true }
}

@Preview(showBackground = true)
@Composable
private fun MapScreenPreview() {
    CloudbasePredictorTheme {
        MapScreen(
            uiState = PreviewData.mapUiState,
            onMapTapped = { _, _ -> },
            onFavoriteTapped = {},
            onLaunchSiteTapped = {},
            onOpenForecast = {},
            onSaveCameraPosition = { _, _, _ -> },
        )
    }
}
