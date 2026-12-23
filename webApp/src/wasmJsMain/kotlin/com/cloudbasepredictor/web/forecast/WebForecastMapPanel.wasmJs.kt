@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.HtmlElementView
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS
import com.cloudbasepredictor.model.FORECAST_MAP_LOCATION_UPDATE_RATE_LIMIT_MS
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.ForecastMapLocationUpdateDecision
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastMapDistanceMeters
import com.cloudbasepredictor.model.forecastMapLocationUpdateDecision
import com.cloudbasepredictor.util.toFixedDecimalString
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.map.MapLibreMap
import com.cloudbasepredictor.web.map.MapLibreMarker
import com.cloudbasepredictor.web.map.MapLibreSubscription
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.map.WebForecastMapPoint
import com.cloudbasepredictor.web.map.WebForecastPanelInterop
import com.cloudbasepredictor.web.map.WebResizeObserver
import com.cloudbasepredictor.web.map.applyTo
import com.cloudbasepredictor.web.map.rememberWebMapOverlay
import com.cloudbasepredictor.web.preview.WebPreviewData
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement

@OptIn(ExperimentalComposeUiApi::class)
@Suppress("LongMethod", "LongParameterList")
@Composable
internal actual fun WebForecastMapPanel(
    currentLocation: PlaceLocation,
    favoritePlaces: List<SavedPlace>,
    mapLayer: MapLayerPreference,
    maxMapHeight: Dp,
    onMapHeightChanged: (Dp) -> Unit,
    onLocationChanged: (PlaceLocation) -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val strings = LocalWebStrings.current
    val currentStrings = rememberUpdatedState(strings)
    val handleHeightPx = with(density) { MapPanelHandleHeight.toPx() }
    val panelHeight = remember { Animatable(0f) }
    val maxPanelPx = with(density) { maxMapHeight.toPx() }
    val currentOnMapHeightChanged = rememberUpdatedState(onMapHeightChanged)

    // An open map follows a resized or rotated window.
    LaunchedEffect(maxPanelPx) {
        if (panelHeight.value > 0f) panelHeight.snapTo(maxPanelPx)
    }
    LaunchedEffect(panelHeight, density) {
        snapshotFlow { panelHeight.value }.collect { height ->
            currentOnMapHeightChanged.value(with(density) { height.toDp() })
        }
    }
    DisposableEffect(Unit) {
        onDispose { currentOnMapHeightChanged.value(0.dp) }
    }

    var lastUpdateMs by remember { mutableLongStateOf(0L) }
    var lastLocation by remember {
        mutableStateOf(ForecastMapLocation(currentLocation.latitude, currentLocation.longitude))
    }
    val currentOnLocationChanged = rememberUpdatedState(onLocationChanged)
    val binding = remember {
        ForecastMapPanelBinding(
            scope = scope,
            onCenterIdle = { latitude, longitude ->
                val candidate = ForecastMapLocation(latitude, longitude)
                val nowMs = panelNowMillis()
                val decision = forecastMapLocationUpdateDecision(
                    nowMs = nowMs,
                    lastUpdateTimeMs = lastUpdateMs,
                    lastLocation = lastLocation,
                    candidate = candidate,
                )
                if (decision == ForecastMapLocationUpdateDecision.UPDATE) {
                    lastUpdateMs = nowMs
                    lastLocation = candidate
                    currentOnLocationChanged.value(PlaceLocation(latitude = latitude, longitude = longitude))
                }
                forecastMapUpdateMessage(decision, currentStrings.value)
            },
        )
    }

    // Recenter the map when the forecast location changes from outside the panel (e.g. a favorite
    // jump), suppressing the resulting idle event so it does not echo back as an update.
    LaunchedEffect(currentLocation.latitude, currentLocation.longitude) {
        lastLocation = ForecastMapLocation(currentLocation.latitude, currentLocation.longitude)
        binding.recenter(currentLocation)
    }

    Box(
        modifier = modifier,
    ) {
        val totalPanelPx = (panelHeight.value + handleHeightPx)
            .coerceIn(handleHeightPx, maxPanelPx + handleHeightPx)
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .height(with(density) { totalPanelPx.toDp() }),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(topStart = PanelCorner, topEnd = PanelCorner),
            tonalElevation = PanelElevation,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MapPanelHandleHeight)
                        .pointerInput(maxPanelPx) {
                            detectDragGestures(
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val next = (panelHeight.value - dragAmount.y).coerceIn(0f, maxPanelPx)
                                    scope.launch { panelHeight.snapTo(next) }
                                },
                                onDragEnd = {
                                    scope.launch {
                                        val target =
                                            if (panelHeight.value > maxPanelPx * SNAP_THRESHOLD_FRACTION) {
                                                maxPanelPx
                                            } else {
                                                0f
                                            }
                                        panelHeight.animateTo(target, tween(SNAP_ANIMATION_MILLIS))
                                    }
                                },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(HandleBarWidth)
                            .height(HandleBarHeight)
                            .clip(RoundedCornerShape(HandleBarHeight))
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = HANDLE_ALPHA)),
                    )
                }

                if (panelHeight.value > 0f) {
                    ForecastPanelMapArea(
                        binding = binding,
                        content = ForecastPanelMapContent(currentLocation, favoritePlaces, mapLayer, strings),
                    )
                }
            }
        }
    }
}

private data class ForecastPanelMapContent(
    val location: PlaceLocation,
    val favoritePlaces: List<SavedPlace>,
    val layer: MapLayerPreference,
    val strings: WebStrings,
)

/**
 * The map with its crosshair, attribution and messages. All of them are HTML: anything Compose draws
 * here would be hidden behind the map.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ForecastPanelMapArea(binding: ForecastMapPanelBinding, content: ForecastPanelMapContent) {
    val overlay = rememberWebMapOverlay()
    HtmlElementView(
        modifier = Modifier.fillMaxSize().then(overlay.modifier),
        factory = {
            divElement("cloudbase-forecast-map").also { host -> binding.attach(host, content) }
        },
        update = { host ->
            binding.update(host, content)
            overlay.applyTo(host)
        },
        onRelease = { host -> binding.release(host) },
        onReset = null,
    )
}

/** [onCenterIdle] gets the new center and returns the message to show, if any. */
private class ForecastMapPanelBinding(
    private val scope: CoroutineScope,
    private val onCenterIdle: (Double, Double) -> String?,
) {
    private var disposed = false
    private var loadJob: Job? = null
    private var map: MapLibreMap? = null
    private var mapModule: kotlin.js.JsAny? = null
    private var resizeObserver: WebResizeObserver? = null
    private val subscriptions = mutableListOf<MapLibreSubscription>()
    private var root: HTMLDivElement? = null
    private var attributionButton: HTMLButtonElement? = null
    private var attributionDetail: HTMLDivElement? = null
    private var status: HTMLDivElement? = null
    private var content: ForecastPanelMapContent? = null
    private var appliedLayer: MapLayerPreference? = null
    private var points = emptyList<MapLibreMarker>()
    private var lastIdleCenter: ForecastMapLocation? = null
    private var programmaticTarget: ForecastMapLocation? = null

    fun attach(host: HTMLDivElement, content: ForecastPanelMapContent) {
        root = host
        disposed = false
        val canvas = divElement("cloudbase-map-canvas")
        host.appendChild(canvas)
        host.appendChild(divElement("cloudbase-panel-crosshair").apply { setAttribute("aria-hidden", "true") })
        buildAttribution(host)
        status = divElement("cloudbase-map-status").apply {
            setAttribute("role", "status")
            style.display = "none"
        }.also { host.appendChild(it) }
        render(content)
        appliedLayer = content.layer
        val camera = MapCameraPosition(content.location.latitude, content.location.longitude, PANEL_MAP_ZOOM)
        lastIdleCenter = content.location.toMapLocation()
        loadJob = scope.launch {
            val module = try {
                WebForecastPanelInterop.loadBundle().await<kotlin.js.JsAny>()
            } catch (error: CancellationException) {
                throw error
            } catch (@Suppress("TooGenericExceptionCaught") _: Throwable) {
                if (root === host) showStatus(this@ForecastMapPanelBinding.content?.strings?.mapLoadError)
                return@launch
            }
            if (disposed || root !== host) return@launch
            createMap(module, canvas, camera)
        }
    }

    private fun createMap(module: kotlin.js.JsAny, canvas: HTMLDivElement, camera: MapCameraPosition) {
        val current = requireNotNull(content)
        val created = WebForecastPanelInterop.createMap(module, canvas, camera, current.layer)
        mapModule = module
        map = created
        appliedLayer = current.layer
        subscriptions += created.on("moveend") { handleIdle(created) }
        subscriptions += created.on("dragstart") { showStatus(null) }
        subscriptions += created.on("zoomstart") { showStatus(null) }
        resizeObserver = WebForecastPanelInterop.observeResize(canvas) { created.resize() }
        renderPoints(current)
        recenter(current.location)
    }

    fun update(host: HTMLDivElement, content: ForecastPanelMapContent) {
        if (root !== host || disposed || this.content == content) return
        render(content)
        val currentMap = map ?: return
        if (appliedLayer != content.layer) {
            WebForecastPanelInterop.applyStyle(currentMap, content.layer)
            appliedLayer = content.layer
        }
        renderPoints(content)
    }

    private fun render(content: ForecastPanelMapContent) {
        this.content = content
        root?.setAttribute("aria-label", content.strings.mapAriaLabel)
        attributionButton?.textContent = content.layer.attributionCompact
        attributionDetail?.textContent = content.layer.attributionFull
    }

    private fun renderPoints(content: ForecastPanelMapContent) {
        val currentMap = map ?: return
        val module = mapModule ?: return
        points.forEach { it.remove() }
        val selected = content.location.copy(name = null)
        points = content.favoritePlaces.map { place ->
            WebForecastPanelInterop.addPoint(
                module,
                currentMap,
                WebForecastMapPoint.FAVORITE,
                PlaceLocation(latitude = place.latitude, longitude = place.longitude, name = place.name),
            )
        } + WebForecastPanelInterop.addPoint(module, currentMap, WebForecastMapPoint.SELECTED, selected)
    }

    private fun buildAttribution(host: HTMLDivElement) {
        val detail = divElement("cloudbase-map-attribution-detail").apply { style.display = "none" }
        val button = (document.createElement("button") as HTMLButtonElement).apply {
            type = "button"
            className = "cloudbase-map-attribution-button"
            setAttribute("aria-expanded", "false")
            addEventListener("click", {
                val expand = detail.style.display == "none"
                detail.style.display = if (expand) "block" else "none"
                setAttribute("aria-expanded", expand.toString())
            })
        }
        attributionButton = button
        attributionDetail = detail
        host.appendChild(
            divElement("cloudbase-map-attribution").apply {
                appendChild(button)
                appendChild(detail)
            },
        )
    }

    private fun showStatus(message: String?) {
        status?.apply {
            textContent = message.orEmpty()
            style.display = if (message == null) "none" else "block"
        }
    }

    fun recenter(location: PlaceLocation) {
        val currentMap = map ?: return
        val center = currentMap.getCenter()
        val target = location.toMapLocation()
        val distance = forecastMapDistanceMeters(ForecastMapLocation(center.lat, center.lng), target)
        if (distance > RECENTER_EPSILON_METERS) {
            programmaticTarget = target
            showStatus(null)
            WebForecastPanelInterop.flyTo(currentMap, location.longitude, location.latitude)
        }
    }

    fun release(host: HTMLDivElement) {
        if (root !== host) return
        disposed = true
        loadJob?.cancel()
        loadJob = null
        resizeObserver?.disconnect()
        resizeObserver = null
        subscriptions.forEach(MapLibreSubscription::unsubscribe)
        subscriptions.clear()
        points.forEach { it.remove() }
        points = emptyList()
        map?.remove()
        map = null
        mapModule = null
        attributionButton = null
        attributionDetail = null
        status = null
        content = null
        programmaticTarget = null
        root = null
    }

    private fun handleIdle(currentMap: MapLibreMap) {
        val center = currentMap.getCenter().let { ForecastMapLocation(it.lat, it.lng) }
        // Resizing the map also ends with "moveend", but nobody moved it.
        val isUnmoved = lastIdleCenter?.let { forecastMapDistanceMeters(it, center) < UNMOVED_EPSILON_METERS } == true
        val isProgrammatic = programmaticTarget
            ?.let { forecastMapDistanceMeters(it, center) <= RECENTER_EPSILON_METERS } == true
        lastIdleCenter = center
        if (isUnmoved) return
        programmaticTarget = null
        if (!isProgrammatic) showStatus(onCenterIdle(center.latitude, center.longitude))
    }
}

/** Tells the user why the forecast did not follow the map; the limits are the same as on Android. */
private fun forecastMapUpdateMessage(decision: ForecastMapLocationUpdateDecision, strings: WebStrings): String? =
    when (decision) {
        ForecastMapLocationUpdateDecision.UPDATE -> null
        ForecastMapLocationUpdateDecision.TOO_SOON -> strings.mapUpdateTooSoon.replace(
            "%s",
            (FORECAST_MAP_LOCATION_UPDATE_RATE_LIMIT_MS / MILLIS_PER_SECOND).toFixedDecimalString(1),
        )
        ForecastMapLocationUpdateDecision.TOO_CLOSE -> strings.mapUpdateTooClose.replace(
            "%s",
            FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS.roundToInt().toString(),
        )
    }

private fun divElement(cssClass: String): HTMLDivElement =
    (document.createElement("div") as HTMLDivElement).apply { className = cssClass }

private fun PlaceLocation.toMapLocation() = ForecastMapLocation(latitude, longitude)

private fun panelNowMillis(): Long = panelNowMillisAsDouble().toLong()

private fun panelNowMillisAsDouble(): Double = js("Date.now()")

private val HandleBarWidth = 32.dp
private val HandleBarHeight = 4.dp
private val PanelCorner = 12.dp
private val PanelElevation = 4.dp
private const val HANDLE_ALPHA = 0.4f
private const val SNAP_THRESHOLD_FRACTION = 0.25f
private const val SNAP_ANIMATION_MILLIS = 200
private const val PANEL_MAP_ZOOM = 12.0
private const val RECENTER_EPSILON_METERS = 5.0
private const val UNMOVED_EPSILON_METERS = 1.0
private const val MILLIS_PER_SECOND = 1_000.0

@Preview
@Composable
private fun WebForecastMapPanelPreview() {
    WebForecastMapPanel(
        currentLocation = WebPreviewData.brauneck,
        favoritePlaces = WebPreviewData.favoritePlaces,
        mapLayer = MapLayerPreference.OPENFREEMAP,
        maxMapHeight = 200.dp,
        onMapHeightChanged = {},
        onLocationChanged = {},
        modifier = Modifier.fillMaxSize(),
    )
}
