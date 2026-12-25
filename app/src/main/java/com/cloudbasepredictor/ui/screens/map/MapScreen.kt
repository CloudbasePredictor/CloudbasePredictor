package com.cloudbasepredictor.ui.screens.map

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.ui.places.PlaceSheetRow
import com.cloudbasepredictor.ui.places.launchSiteSheetRows
import com.cloudbasepredictor.ui.places.recentSheetRows
import androidx.activity.compose.LocalActivity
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
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudbasepredictor.BuildConfig
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapAttributionStrip
import com.cloudbasepredictor.ui.components.MapCrosshair
import com.cloudbasepredictor.ui.map.mapLayerAttributionDetailRes
import com.cloudbasepredictor.ui.map.mapLayerAttributionRes
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.metroViewModel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.compose.location.DesiredAccuracy
import org.maplibre.compose.location.LocationPuck
import org.maplibre.compose.location.rememberDefaultLocationProvider
import org.maplibre.compose.location.rememberNullLocationProvider
import org.maplibre.compose.location.rememberUserLocationState
import org.maplibre.spatialk.geojson.Position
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
    viewModel: MapViewModel = metroViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentPlaces by viewModel.recentPlaces.collectAsStateWithLifecycle()
    val sheetLaunchSites by viewModel.sheetLaunchSites.collectAsStateWithLifecycle()
    val displayUnits by viewModel.displayUnits.collectAsStateWithLifecycle()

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
        onDismissSelection = viewModel::clearSelection,
        onSaveCameraPosition = viewModel::saveCameraPosition,
        onFavoritesClick = onFavoritesClick,
        onOpenSettings = onOpenSettings,
        onMapLayerSelected = viewModel::selectMapLayer,
        onVisibleBoundsChanged = viewModel::loadLaunchSitesForVisibleBounds,
        hasNavigationRail = hasNavigationRail,
        pane = pane,
        lastCamera = viewModel.lastCamera,
        places = MapPlacesState(
            recentPlaces = recentPlaces,
            sheetLaunchSites = sheetLaunchSites,
            altitudeUnit = displayUnits.altitude,
            onLaunchSitesRequested = viewModel::loadSheetLaunchSites,
            onPlaceSelected = { row ->
                viewModel.selectSheetPlace(row.location, row.launchSite, row.favorite)
                if (pane != null) viewModel.openSelectedForecast()
            },
            onAddFavorite = viewModel::addFavorite,
            onClearRecent = viewModel::clearRecentPlaces,
            onDeviceLocationChanged = viewModel::updateDeviceLocation,
        ),
    )
}

/** What the Recent and Launch sites sheets show and do. */
class MapPlacesState(
    val recentPlaces: List<RecentPlace> = emptyList(),
    val sheetLaunchSites: List<ParaglidingLaunchSite> = emptyList(),
    val altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
    /** Loads the launch sites of the sheet around this place. */
    val onLaunchSitesRequested: (PlaceLocation) -> Unit = {},
    val onPlaceSelected: (PlaceSheetRow) -> Unit = {},
    val onAddFavorite: (PlaceLocation) -> Unit = {},
    val onClearRecent: () -> Unit = {},
    val onDeviceLocationChanged: (PlaceLocation?) -> Unit = {},
)

@SuppressLint("MissingPermission")
@Composable
fun MapScreen(
    uiState: MapUiState,
    onMapTapped: (Double, Double) -> Unit,
    onFavoriteTapped: (SavedPlace) -> Unit,
    onLaunchSiteTapped: (ParaglidingLaunchSite) -> Unit,
    onOpenForecast: () -> Unit,
    onDismissSelection: () -> Unit = {},
    onSaveCameraPosition: (Double, Double, Double) -> Unit,
    onFavoritesClick: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onMapLayerSelected: (MapLayerPreference) -> Unit = {},
    onVisibleBoundsChanged: (north: Double, south: Double, west: Double, east: Double, zoom: Double) -> Unit = { _, _, _, _, _ -> },
    hasNavigationRail: Boolean = false,
    pane: MapPane? = null,
    /** Where a map that comes back to the screen was. */
    lastCamera: MapCameraData? = null,
    places: MapPlacesState = MapPlacesState(),
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val unavailableMessage = stringResource(R.string.map_unavailable_message)
    val waitingForLocationMessage = stringResource(R.string.map_waiting_for_location)
    val locationPermissionDeniedMessage = stringResource(R.string.map_location_permission_denied)
    val openSettingsLabel = stringResource(R.string.action_open_settings)
    val activity = LocalActivity.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var mapRetryKey by rememberSaveable { mutableIntStateOf(0) }
    var mapLoadError by rememberSaveable { mutableStateOf<String?>(null) }
    var hasLocationPermission by remember { mutableStateOf(context.hasAnyLocationPermission()) }
    var centerOnNextLocation by rememberSaveable { mutableStateOf(false) }
    var isInAppSettings by rememberSaveable { mutableStateOf(false) }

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
    LaunchedEffect(deviceLocation) { places.onDeviceLocationChanged(deviceLocation) }

    /** Now, or as soon as the location is known. */
    fun centerMapOnDeviceLocation() {
        val location = userLocationState.location
        centerOnNextLocation = location == null
        if (location == null) {
            Toast.makeText(context.applicationContext, waitingForLocationMessage, Toast.LENGTH_SHORT).show()
        } else {
            scope.launch {
                cameraState.animateTo(cameraPositionForDeviceLocation(cameraState.position, location.position))
            }
        }
    }

    fun offerAppSettings() {
        snackbarHostState.currentSnackbarData?.dismiss()
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = locationPermissionDeniedMessage,
                actionLabel = openSettingsLabel,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                isInAppSettings = true
                context.startActivity(context.appSettingsIntent())
            }
        }
    }

    // The permission may have changed in the settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasLocationPermission = context.hasAnyLocationPermission()
        if (isInAppSettings && hasLocationPermission) centerMapOnDeviceLocation()
        isInAppSettings = false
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

        if (permissionGranted) {
            centerMapOnDeviceLocation()
        } else {
            centerOnNextLocation = false
            if (activity?.canAskForLocationAgain() == true) {
                Toast.makeText(
                    context.applicationContext,
                    locationPermissionDeniedMessage,
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                offerAppSettings()
            }
        }
    }

    LaunchedEffect(centerOnNextLocation, userLocationState.location) {
        if (!centerOnNextLocation) return@LaunchedEffect

        val location = userLocationState.location ?: return@LaunchedEffect
        centerOnNextLocation = false
        cameraState.animateTo(cameraPositionForDeviceLocation(cameraState.position, location.position))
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

    if (pane != null) FollowForecastPlace(cameraState, pane)
    val selection = if (pane == null) uiState else pane.selectionIn(uiState)
    val markerLayerData = buildMapMarkerLayerData(selection)

    val baseMapAttributionText = stringResource(mapLayerAttributionRes(uiState.mapLayer))
    val mapAttributionText = if (uiState.showLaunchSites) {
        val launchSiteAttributionText = stringResource(R.string.map_attribution_paraglidingearth_compact)
        stringResource(
            R.string.map_attribution_combined_format,
            baseMapAttributionText,
            launchSiteAttributionText,
        )
    } else {
        baseMapAttributionText
    }
    val baseMapAttributionDetailText = mapLayerAttributionDetailRes(uiState.mapLayer)?.let { detailRes ->
        stringResource(detailRes)
    }
    val mapAttributionDetailText = if (uiState.showLaunchSites) {
        val launchSiteAttributionDetailText = stringResource(R.string.map_attribution_paraglidingearth_full)
        listOfNotNull(
            baseMapAttributionDetailText,
            launchSiteAttributionDetailText,
        ).joinToString("\n")
    } else {
        baseMapAttributionDetailText
    }

    LaunchedEffect(uiState.mapLayer) {
        mapLoadError = null
    }

    val sheets = rememberMapSheetsState()
    val sheetStrings = rememberPlacesSheetStrings()
    val timeFormat = rememberLocalTimeFormat()
    val launchSiteRows = remember(
        places.sheetLaunchSites,
        sheets.launchSitesReference,
        uiState.favoritePlaces,
        places.altitudeUnit,
        sheetStrings,
    ) {
        sheets.launchSitesReference?.let { reference ->
            launchSiteSheetRows(
                sites = places.sheetLaunchSites,
                reference = reference,
                favorites = uiState.favoritePlaces,
                altitudeUnit = places.altitudeUnit,
                texts = sheetStrings.rows,
            )
        }.orEmpty()
    }
    val cameraTarget = {
        cameraState.position.target.let { PlaceLocation(latitude = it.latitude, longitude = it.longitude) }
    }

    fun openLaunchSites(nearMe: Boolean) {
        val reference = deviceLocation?.takeIf { nearMe } ?: cameraTarget()
        sheets.launchSitesNearMe = nearMe && deviceLocation != null
        sheets.launchSitesReference = reference
        places.onLaunchSitesRequested(reference)
        scope.launch { sheets.launchSitesList.scrollToItem(0) }
        sheets.open = MapSheet.LAUNCH_SITES
    }

    fun showSheetPlace(sheet: MapSheet, row: PlaceSheetRow) {
        sheets.open = null
        sheets.behindCard = sheet
        places.onPlaceSelected(row)
        scope.launch {
            cameraState.animateTo(
                cameraState.position.copy(
                    target = Position(longitude = row.location.longitude, latitude = row.location.latitude),
                    zoom = cameraState.position.zoom.coerceAtLeast(SHEET_PLACE_MIN_ZOOM),
                ),
            )
        }
    }

    // A recreated activity has lost where the sheet looked; it looks there again.
    LaunchedEffect(sheets.open) {
        if (sheets.open == MapSheet.LAUNCH_SITES && sheets.launchSitesReference == null) {
            val reference = deviceLocation?.takeIf { sheets.launchSitesNearMe } ?: cameraTarget()
            sheets.launchSitesReference = reference
            places.onLaunchSitesRequested(reference)
        }
    }

    val hasSelection = uiState.selectedPlace != null || uiState.selectedLaunchSite != null
    LaunchedEffect(hasSelection) { if (!hasSelection) sheets.behindCard = null }
    // Back from the card of a place of a sheet goes back to the sheet, at the same row.
    BackHandler(enabled = sheets.open == null && sheets.behindCard != null && hasSelection) {
        onDismissSelection()
        sheets.open = sheets.behindCard
        sheets.behindCard = null
    }
    val numberedLaunchSites = if (MapSheet.LAUNCH_SITES in setOf(sheets.open, sheets.behindCard)) {
        val shownIds = uiState.launchSites.mapTo(mutableSetOf()) { it.id }
        launchSiteRows.mapNotNull { row ->
            val site = row.launchSite ?: return@mapNotNull null
            NumberedLaunchSite(site, row.number ?: return@mapNotNull null).takeIf { site.id in shownIds }
        }
    } else {
        emptyList()
    }

    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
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
                    onMapTapped = onMapTapped,
                    onFavoriteTapped = onFavoriteTapped,
                    onLaunchSiteTapped = onLaunchSiteTapped,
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

        if (mapLoadError != null) {
            MapUnavailableCard(
                onRetry = {
                    mapLoadError = null
                    mapRetryKey++
                },
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
            )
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
            mapLayer = uiState.mapLayer,
            bearing = cameraState.position.bearing,
            onFavoritesClick = onFavoritesClick,
            onRecentClick = {
                scope.launch { sheets.recentList.scrollToItem(0) }
                sheets.open = MapSheet.RECENT
            },
            onLaunchSitesClick = { openLaunchSites(sheets.launchSitesNearMe) }.takeIf { uiState.showLaunchSites },
            onSettingsClick = onOpenSettings,
            onCurrentLocationClick = {
                val permissionGranted = context.hasAnyLocationPermission()
                hasLocationPermission = permissionGranted

                if (!permissionGranted) {
                    locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
                } else {
                    centerMapOnDeviceLocation()
                }
            },
            onResetNorthClick = {
                scope.launch {
                    cameraState.animateTo(cameraState.position.copy(bearing = 0.0))
                }
            },
            onMapLayerSelected = onMapLayerSelected,
            showsNavigation = !hasNavigationRail,
            onClose = pane?.onClose,
            card = {
                MapSelectionCards(
                    selectedPlace = uiState.selectedPlace.takeIf { pane == null },
                    selectedLaunchSite = selection.selectedLaunchSite,
                    // In a pane the place of the forecast is always selected; only a tap shows its launch site.
                    selectedFavoriteLaunchSite = markerLayerData.selectedFavoriteLaunchSite.takeIf {
                        pane == null || pane.isAtForecast(uiState.selectedPlace) || selection.selectedLaunchSite != null
                    },
                    onOpenForecast = onOpenForecast.takeIf { pane == null },
                    onDismissSelection = onDismissSelection,
                    message = {
                        SnackbarHost(snackbarHostState, Modifier.align(Alignment.CenterHorizontally)) { data ->
                            Snackbar(data, actionColor = MaterialTheme.colorScheme.primaryContainer)
                        }
                    },
                )
            },
            attribution = {
                MapAttributionStrip(
                    text = mapAttributionText,
                    detailText = mapAttributionDetailText,
                )
            },
        )
    }

    val openSheet = sheets.open
    if (openSheet != null) {
        MapPlacesSheet(
            sheet = openSheet,
            rows = when (openSheet) {
                MapSheet.LAUNCH_SITES -> launchSiteRows
                MapSheet.RECENT -> recentSheetRows(
                    recent = places.recentPlaces,
                    favorites = uiState.favoritePlaces,
                    nowMillis = System.currentTimeMillis(),
                    timeFormat = timeFormat,
                    texts = sheetStrings.rows,
                )
            },
            listState = when (openSheet) {
                MapSheet.LAUNCH_SITES -> sheets.launchSitesList
                MapSheet.RECENT -> sheets.recentList
            },
            nearMe = sheets.launchSitesNearMe.takeIf { deviceLocation != null },
            onNearMeChange = ::openLaunchSites,
            onRowClick = { row -> showSheetPlace(openSheet, row) },
            onStarClick = { row -> places.onAddFavorite(row.location) },
            onClearRecent = places.onClearRecent,
            onDismiss = { sheets.open = null },
        )
    }
}

/** Which sheet is open, which one Back brings back over the card, and where their lists stand. */
@Stable
private class MapSheetsState(
    open: MapSheet?,
    behindCard: MapSheet?,
    launchSitesNearMe: Boolean,
    val recentList: LazyListState,
    val launchSitesList: LazyListState,
) {
    var open by mutableStateOf(open)
    var behindCard by mutableStateOf(behindCard)
    var launchSitesNearMe by mutableStateOf(launchSitesNearMe)

    /** Where the launch sites of the sheet were looked for; lost when the activity is recreated. */
    var launchSitesReference by mutableStateOf<PlaceLocation?>(null)
}

@Composable
private fun rememberMapSheetsState(): MapSheetsState = rememberSaveable(saver = MapSheetsStateSaver) {
    MapSheetsState(
        open = null,
        behindCard = null,
        launchSitesNearMe = false,
        recentList = LazyListState(),
        launchSitesList = LazyListState(),
    )
}

/** Turning the device keeps the open sheet, the card that Back leaves and the positions of the lists. */
private val MapSheetsStateSaver = listSaver<MapSheetsState, Any?>(
    save = { state ->
        listOf(
            state.open?.name,
            state.behindCard?.name,
            state.launchSitesNearMe,
            with(LazyListState.Saver) { save(state.recentList) },
            with(LazyListState.Saver) { save(state.launchSitesList) },
        )
    },
    restore = { saved ->
        MapSheetsState(
            open = (saved[0] as String?)?.let(MapSheet::valueOf),
            behindCard = (saved[1] as String?)?.let(MapSheet::valueOf),
            launchSitesNearMe = saved[2] as Boolean,
            recentList = saved[3]?.let(::restoreListState) ?: LazyListState(),
            launchSitesList = saved[4]?.let(::restoreListState) ?: LazyListState(),
        )
    },
)

@Suppress("UNCHECKED_CAST")
private fun restoreListState(saved: Any): LazyListState? =
    (LazyListState.Saver as Saver<LazyListState, Any>).restore(saved)

private const val SHEET_PLACE_MIN_ZOOM = 12.0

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

/** False once the system answers for the user, who then has to go to the settings. */
private fun Activity.canAskForLocationAgain(): Boolean =
    LOCATION_PERMISSIONS.any { permission -> ActivityCompat.shouldShowRequestPermissionRationale(this, permission) }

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
