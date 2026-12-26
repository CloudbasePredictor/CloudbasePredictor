package com.cloudbasepredictor.ui.screens.map

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.map.MapZoom
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.map.MapRasterBaseLayer
import com.cloudbasepredictor.ui.map.mapBaseStyle
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.maplibre.android.maps.MapView
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.CameraState
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.compose.expressions.dsl.const
import org.maplibre.compose.expressions.dsl.image
import org.maplibre.compose.expressions.value.SymbolAnchor
import org.maplibre.compose.layers.CircleLayer
import org.maplibre.compose.layers.SymbolLayer
import org.maplibre.compose.map.MapOptions
import org.maplibre.compose.map.MaplibreMap
import org.maplibre.compose.map.OrnamentOptions
import org.maplibre.compose.sources.GeoJsonData
import org.maplibre.compose.sources.rememberGeoJsonSource
import org.maplibre.compose.util.ClickResult
import org.maplibre.compose.util.MaplibreComposable
import org.maplibre.spatialk.geojson.Position
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.hypot

@Composable
internal fun MapContent(
    mapLayer: MapLayerPreference,
    showLaunchSites: Boolean,
    cameraState: CameraState,
    markerLayerData: MapMarkerLayerData,
    onMapLoadFailed: (String?) -> Unit,
    onMapLoadFinished: () -> Unit,
    onMapTapped: (Double, Double) -> Unit,
    onFavoriteTapped: (SavedPlace) -> Unit,
    onLaunchSiteTapped: (ParaglidingLaunchSite) -> Unit,
    modifier: Modifier = Modifier,
    /** The launch sites of the open Launch sites sheet with the numbers of their rows. */
    launchSiteNumbers: List<NumberedLaunchSite> = emptyList(),
    locationLayer: @Composable @MaplibreComposable () -> Unit = {},
) {
    val featureCollections = remember(showLaunchSites, markerLayerData) {
        buildMapFeatureCollections(
            showLaunchSites = showLaunchSites,
            markerLayerData = markerLayerData,
        )
    }
    val launchSitesForInteraction = if (showLaunchSites) {
        markerLayerData.launchSitesForInteraction
    } else {
        emptyList()
    }
    // MaplibreMap remembers click callbacks internally, so keep mutable click
    // inputs behind updated state instead of capturing the initial empty data.
    val currentMarkerLayerData by rememberUpdatedState(markerLayerData)
    val currentLaunchSitesForInteraction by rememberUpdatedState(launchSitesForInteraction)
    val currentOnMapTapped by rememberUpdatedState(onMapTapped)
    val currentOnFavoriteTapped by rememberUpdatedState(onFavoriteTapped)
    val currentOnLaunchSiteTapped by rememberUpdatedState(onLaunchSiteTapped)
    val suppressNextMapClick = remember { AtomicBoolean(false) }
    // MapLibre reports a tap only after the time for a double tap. The map may be gone by then, and a
    // query to its renderer would block the main thread for ever.
    val isRemoved = remember { AtomicBoolean(false) }
    DisposableEffect(Unit) { onDispose { isRemoved.set(true) } }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(MapTestTags.MAP_CONTENT),
    ) {
        MaplibreMap(
            modifier = Modifier.fillMaxSize(),
            baseStyle = mapBaseStyle(mapLayer),
            cameraState = cameraState,
            zoomRange = MapZoom.MIN.toFloat()..MapZoom.MAX.toFloat(),
            options = MapOptions(
                ornamentOptions = OrnamentOptions.AllDisabled,
            ),
            onMapLoadFailed = onMapLoadFailed,
            onMapLoadFinished = onMapLoadFinished,
            onMapClick = { position, offset ->
                if (isRemoved.get() || suppressNextMapClick.getAndSet(false)) {
                    return@MaplibreMap ClickResult.Consume
                }

                val projection = cameraState.projection
                val launchSiteFeatures = projection
                    ?.queryRenderedFeatures(
                        offset = offset,
                        layerIds = LAUNCH_SITE_LAYER_IDS,
                    )
                    .orEmpty()
                val favoriteFeatures = projection
                    ?.queryRenderedFeatures(
                        offset = offset,
                        layerIds = FAVORITE_POINT_LAYER_IDS,
                    )
                    .orEmpty()
                val favoritePlaceScreenOffsets = projection
                    ?.favoritePlaceScreenOffsets(currentMarkerLayerData.favoritePlacesForInteraction)
                    .orEmpty()
                val launchSiteScreenOffsets = projection
                    ?.launchSiteScreenOffsets(currentLaunchSitesForInteraction)
                    .orEmpty()

                when (
                    val clickTarget = resolveMapClickTarget(
                        position = position,
                        clickOffset = offset,
                        launchSiteFeatures = launchSiteFeatures,
                        favoriteFeatures = favoriteFeatures,
                        favoritePlaces = currentMarkerLayerData.favoritePlacesForInteraction,
                        launchSites = currentLaunchSitesForInteraction,
                        favoritePlaceScreenOffsets = favoritePlaceScreenOffsets,
                        launchSiteScreenOffsets = launchSiteScreenOffsets,
                    )
                ) {
                    is MapClickTarget.LaunchSite -> currentOnLaunchSiteTapped(clickTarget.launchSite)
                    is MapClickTarget.FavoritePlace -> currentOnFavoriteTapped(clickTarget.place)
                    is MapClickTarget.Coordinates -> currentOnMapTapped(
                        clickTarget.latitude,
                        clickTarget.longitude,
                    )
                }
                ClickResult.Consume
            },
        ) {
            MapRasterBaseLayer(mapLayer)
            MapMarkerLayers(
                featureCollections = featureCollections,
                favoriteLabelPlaces = markerLayerData.favoriteLabelPlaces,
                launchSiteNumbers = if (showLaunchSites) launchSiteNumbers else emptyList(),
            )
            locationLayer()
        }

        // Observe marker taps without consuming touch events, so drags that start
        // on marker icons continue into MapLibre's pan gesture.
        MapMarkerPassThroughTouchHandler(
            cameraState = cameraState,
            markerLayerData = markerLayerData,
            launchSitesForInteraction = launchSitesForInteraction,
            onFavoriteTapped = onFavoriteTapped,
            onLaunchSiteTapped = onLaunchSiteTapped,
            suppressNextMapClick = suppressNextMapClick,
        )

    }
}

@Composable
private fun MapMarkerPassThroughTouchHandler(
    cameraState: CameraState,
    markerLayerData: MapMarkerLayerData,
    launchSitesForInteraction: List<ParaglidingLaunchSite>,
    onFavoriteTapped: (SavedPlace) -> Unit,
    onLaunchSiteTapped: (ParaglidingLaunchSite) -> Unit,
    suppressNextMapClick: AtomicBoolean,
) {
    if (LocalInspectionMode.current) return

    val rootView = LocalView.current
    val density = LocalDensity.current
    val currentMarkerLayerData by rememberUpdatedState(markerLayerData)
    val currentLaunchSitesForInteraction by rememberUpdatedState(launchSitesForInteraction)
    val currentOnFavoriteTapped by rememberUpdatedState(onFavoriteTapped)
    val currentOnLaunchSiteTapped by rememberUpdatedState(onLaunchSiteTapped)

    DisposableEffect(rootView, cameraState, density) {
        var installedMapView: MapView? = null
        var downX = 0f
        var downY = 0f
        var movedPastSlop = false

        fun handleTapUp(
            x: Float,
            y: Float,
        ) {
            val projection = cameraState.projection ?: return
            val offset = with(density) {
                DpOffset(x = x.toDp(), y = y.toDp())
            }
            val position = runCatching {
                projection.positionFromScreenLocation(offset)
            }.getOrNull() ?: return
            val clickTarget = resolveMapClickTarget(
                position = position,
                clickOffset = offset,
                launchSiteFeatures = projection.queryRenderedFeatures(
                    offset = offset,
                    layerIds = LAUNCH_SITE_LAYER_IDS,
                ),
                favoriteFeatures = projection.queryRenderedFeatures(
                    offset = offset,
                    layerIds = FAVORITE_POINT_LAYER_IDS,
                ),
                favoritePlaces = currentMarkerLayerData.favoritePlacesForInteraction,
                launchSites = currentLaunchSitesForInteraction,
                favoritePlaceScreenOffsets = projection.favoritePlaceScreenOffsets(
                    currentMarkerLayerData.favoritePlacesForInteraction,
                ),
                launchSiteScreenOffsets = projection.launchSiteScreenOffsets(
                    currentLaunchSitesForInteraction,
                ),
            )

            when (clickTarget) {
                is MapClickTarget.FavoritePlace -> {
                    suppressNextMapClick.set(true)
                    currentOnFavoriteTapped(clickTarget.place)
                }
                is MapClickTarget.LaunchSite -> {
                    suppressNextMapClick.set(true)
                    currentOnLaunchSiteTapped(clickTarget.launchSite)
                }
                is MapClickTarget.Coordinates -> Unit
            }
        }

        val installTouchListener = object : Runnable {
            override fun run() {
                val mapView = rootView.findMapView()
                if (mapView == null) {
                    rootView.postDelayed(this, MAP_VIEW_TOUCH_LISTENER_RETRY_DELAY_MILLIS)
                    return
                }

                installedMapView = mapView
                val touchSlop = ViewConfiguration.get(mapView.context).scaledTouchSlop
                mapView.setOnTouchListener { _, event ->
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            movedPastSlop = false
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (hypot(event.x - downX, event.y - downY) > touchSlop) {
                                movedPastSlop = true
                            }
                        }
                        MotionEvent.ACTION_UP -> {
                            if (!movedPastSlop) {
                                handleTapUp(event.x, event.y)
                            }
                        }
                        MotionEvent.ACTION_CANCEL -> {
                            movedPastSlop = false
                        }
                    }

                    // Return false so MapLibre still receives the complete gesture stream.
                    false
                }
            }
        }

        rootView.post(installTouchListener)

        onDispose {
            rootView.removeCallbacks(installTouchListener)
            installedMapView?.setOnTouchListener(null)
        }
    }
}

private fun View.findMapView(): MapView? {
    if (this is MapView) return this
    if (this !is ViewGroup) return null

    for (index in 0 until childCount) {
        val childMapView = getChildAt(index).findMapView()
        if (childMapView != null) return childMapView
    }

    return null
}

@Composable
@MaplibreComposable
private fun MapMarkerLayers(
    featureCollections: MapFeatureCollections,
    favoriteLabelPlaces: List<SavedPlace>,
    launchSiteNumbers: List<NumberedLaunchSite>,
) {
    val launchSitesSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.launchSites),
    )
    val launchSiteIconPainter = rememberVectorPainter(Icons.Filled.Flag)
    SymbolLayer(
        id = LAUNCH_SITES_LAYER_ID,
        source = launchSitesSource,
        iconImage = image(
            value = launchSiteIconPainter,
            size = DpSize(LAUNCH_SITE_ICON_SIZE, LAUNCH_SITE_ICON_SIZE),
            drawAsSdf = true,
        ),
        iconColor = const(LAUNCH_SITE_MARKER_COLOR),
        iconHaloColor = const(Color.White),
        iconHaloWidth = const(1.dp),
        iconAnchor = const(SymbolAnchor.Bottom),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    val favoriteLaunchSitesSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.favoriteLaunchSites),
    )
    SymbolLayer(
        id = FAVORITE_LAUNCH_SITES_LAYER_ID,
        source = favoriteLaunchSitesSource,
        iconImage = image(
            value = launchSiteIconPainter,
            size = DpSize(LAUNCH_SITE_ICON_SIZE, LAUNCH_SITE_ICON_SIZE),
            drawAsSdf = true,
        ),
        iconColor = const(FAVORITE_MARKER_COLOR),
        iconHaloColor = const(Color.White),
        iconHaloWidth = const(1.5.dp),
        iconAnchor = const(SymbolAnchor.Bottom),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    val favoritesSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.favorites),
    )
    val favoriteIconPainter = rememberVectorPainter(Icons.Filled.Star)
    SymbolLayer(
        id = FAVORITE_POINTS_LAYER_ID,
        source = favoritesSource,
        iconImage = image(
            value = favoriteIconPainter,
            size = DpSize(FAVORITE_ICON_SIZE, FAVORITE_ICON_SIZE),
            drawAsSdf = true,
        ),
        iconColor = const(FAVORITE_MARKER_COLOR),
        iconHaloColor = const(Color.White),
        iconHaloWidth = const(1.5.dp),
        iconAnchor = const(SymbolAnchor.Center),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    val selectedLaunchSiteSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.selectedLaunchSite),
    )
    SymbolLayer(
        id = SELECTED_LAUNCH_SITE_LAYER_ID,
        source = selectedLaunchSiteSource,
        iconImage = image(
            value = launchSiteIconPainter,
            size = DpSize(SELECTED_LAUNCH_SITE_ICON_SIZE, SELECTED_LAUNCH_SITE_ICON_SIZE),
            drawAsSdf = true,
        ),
        iconColor = const(SELECTED_MARKER_COLOR),
        iconHaloColor = const(Color.White),
        iconHaloWidth = const(2.dp),
        iconAnchor = const(SymbolAnchor.Bottom),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    val selectedFavoriteLaunchSiteSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.selectedFavoriteLaunchSite),
    )
    SymbolLayer(
        id = SELECTED_FAVORITE_LAUNCH_SITE_LAYER_ID,
        source = selectedFavoriteLaunchSiteSource,
        iconImage = image(
            value = launchSiteIconPainter,
            size = DpSize(SELECTED_LAUNCH_SITE_ICON_SIZE, SELECTED_LAUNCH_SITE_ICON_SIZE),
            drawAsSdf = true,
        ),
        iconColor = const(FAVORITE_MARKER_COLOR),
        iconHaloColor = const(Color.White),
        iconHaloWidth = const(2.dp),
        iconAnchor = const(SymbolAnchor.Bottom),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    val selectedFavoriteSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.selectedFavorite),
    )
    SymbolLayer(
        id = SELECTED_FAVORITE_POINT_LAYER_ID,
        source = selectedFavoriteSource,
        iconImage = image(
            value = favoriteIconPainter,
            size = DpSize(SELECTED_FAVORITE_ICON_SIZE, SELECTED_FAVORITE_ICON_SIZE),
            drawAsSdf = true,
        ),
        iconColor = const(SELECTED_MARKER_COLOR),
        iconHaloColor = const(Color.White),
        iconHaloWidth = const(2.dp),
        iconAnchor = const(SymbolAnchor.Center),
        iconAllowOverlap = const(true),
        iconIgnorePlacement = const(true),
    )

    LaunchSiteNumbersLayer(launchSiteNumbers)

    val markerSource = rememberGeoJsonSource(
        data = GeoJsonData.JsonString(featureCollections.selectedCoordinate),
    )
    CircleLayer(
        id = SELECTED_POINT_LAYER_ID,
        source = markerSource,
        color = const(SELECTED_MARKER_COLOR),
        radius = const(9.dp),
        strokeColor = const(Color.White),
        strokeWidth = const(3.dp),
    )

    // Favorite name labels are rendered as native symbol layers (see
    // FavoriteLabelsLayer) so they pan/zoom in perfect sync with the map instead
    // of lagging behind like a Compose overlay would.
    FavoriteLabelsLayer(
        places = favoriteLabelPlaces,
        markerRadius = FAVORITE_ICON_SIZE / 2,
        idPrefix = FAVORITE_LABELS_LAYER_ID,
    )
}

private data class MapFeatureCollections(
    val selectedCoordinate: String,
    val favorites: String,
    val selectedFavorite: String,
    val launchSites: String,
    val favoriteLaunchSites: String,
    val selectedLaunchSite: String,
    val selectedFavoriteLaunchSite: String,
)

private fun buildMapFeatureCollections(
    showLaunchSites: Boolean,
    markerLayerData: MapMarkerLayerData,
): MapFeatureCollections {
    return MapFeatureCollections(
        selectedCoordinate = markerLayerData.selectedCoordinatePlace
            ?.let(::buildMarkerFeatureCollection)
            ?: emptyFeatureCollection(),
        favorites = buildFavoritesFeatureCollection(markerLayerData.unselectedFavoritePlaces),
        selectedFavorite = markerLayerData.selectedFavoritePlace
            ?.let { buildFavoritesFeatureCollection(listOf(it)) }
            ?: emptyFeatureCollection(),
        launchSites = if (showLaunchSites) {
            buildLaunchSitesFeatureCollection(markerLayerData.unselectedLaunchSites)
        } else {
            emptyFeatureCollection()
        },
        favoriteLaunchSites = if (showLaunchSites) {
            buildLaunchSitesFeatureCollection(
                markerLayerData.unselectedFavoriteLaunchSites.map { it.launchSite },
            )
        } else {
            emptyFeatureCollection()
        },
        selectedLaunchSite = if (showLaunchSites && markerLayerData.selectedLaunchSite != null) {
            buildLaunchSitesFeatureCollection(listOf(markerLayerData.selectedLaunchSite))
        } else {
            emptyFeatureCollection()
        },
        selectedFavoriteLaunchSite = if (
            showLaunchSites &&
            markerLayerData.selectedFavoriteLaunchSite != null
        ) {
            buildLaunchSitesFeatureCollection(listOf(markerLayerData.selectedFavoriteLaunchSite.launchSite))
        } else {
            emptyFeatureCollection()
        },
    )
}

private const val FAVORITE_POINTS_LAYER_ID = "favorite-points"
private const val SELECTED_FAVORITE_POINT_LAYER_ID = "selected-favorite-point"
private const val LAUNCH_SITES_LAYER_ID = "paragliding-launch-sites"
private const val SELECTED_LAUNCH_SITE_LAYER_ID = "selected-paragliding-launch-site"
private const val FAVORITE_LAUNCH_SITES_LAYER_ID = "favorite-paragliding-launch-sites"
private const val SELECTED_FAVORITE_LAUNCH_SITE_LAYER_ID = "selected-favorite-paragliding-launch-site"
private const val SELECTED_POINT_LAYER_ID = "selected-point"
private const val MAP_VIEW_TOUCH_LISTENER_RETRY_DELAY_MILLIS = 16L
private val LAUNCH_SITE_LAYER_IDS = setOf(
    LAUNCH_SITES_LAYER_ID,
    SELECTED_LAUNCH_SITE_LAYER_ID,
    FAVORITE_LAUNCH_SITES_LAYER_ID,
    SELECTED_FAVORITE_LAUNCH_SITE_LAYER_ID,
)
private val FAVORITE_POINT_LAYER_IDS = setOf(FAVORITE_POINTS_LAYER_ID, SELECTED_FAVORITE_POINT_LAYER_ID)
private val FAVORITE_MARKER_COLOR = Color(0xFFFFC107)
private val SELECTED_MARKER_COLOR = Color(0xFFE64A5B)
private val LAUNCH_SITE_MARKER_COLOR = Color(0xFF00796B)
private val SELECTED_LAUNCH_SITE_ICON_SIZE = 30.dp
private val FAVORITE_ICON_SIZE = 20.dp
private val SELECTED_FAVORITE_ICON_SIZE = 30.dp
private const val FAVORITE_LABELS_LAYER_ID = "favorite-label"

@Preview(showBackground = true)
@Composable
private fun MapContentPreview() {
    CloudbasePredictorTheme {
        val cameraState = rememberCameraState(
            firstPosition = CameraPosition(
                target = Position(longitude = 5.88806, latitude = 45.3069),
                zoom = 12.0,
            ),
        )
        MapContent(
            mapLayer = MapLayerPreference.OPENFREEMAP,
            showLaunchSites = true,
            cameraState = cameraState,
            markerLayerData = buildMapMarkerLayerData(
                PreviewData.mapUiState.copy(
                    selectedLaunchSite = PreviewData.paraglidingLaunchSite,
                    launchSites = listOf(PreviewData.paraglidingLaunchSite),
                ),
            ),
            onMapLoadFailed = {},
            onMapLoadFinished = {},
            onMapTapped = { _, _ -> },
            onFavoriteTapped = {},
            onLaunchSiteTapped = {},
            modifier = Modifier.size(width = 320.dp, height = 420.dp),
        )
    }
}
