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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import com.cloudbasepredictor.model.ForecastMapLocation
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.panes.ForecastMapLoads
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.map.MapLibreMap
import com.cloudbasepredictor.web.map.MapLibreMarker
import com.cloudbasepredictor.web.map.MapLibreSubscription
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.map.WebForecastMapPoint
import com.cloudbasepredictor.web.map.WebMapForecastFollower
import com.cloudbasepredictor.web.map.WebForecastPanelInterop
import com.cloudbasepredictor.web.map.WebResizeObserver
import com.cloudbasepredictor.web.map.applyTo
import com.cloudbasepredictor.web.map.rememberWebMapForecastFollower
import com.cloudbasepredictor.web.map.rememberWebRestingMapLoader
import com.cloudbasepredictor.web.map.rememberWebMapOverlay
import com.cloudbasepredictor.web.preview.WebPreviewData
import kotlin.coroutines.cancellation.CancellationException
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
    onHeightChanged: (Float) -> Unit,
    onLocationChanged: (PlaceLocation) -> Unit,
    loads: ForecastMapLoads,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val strings = LocalWebStrings.current
    val handleHeightPx = with(density) { MapPanelHandleHeight.toPx() }
    val panelHeight = remember { Animatable(0f) }
    val maxPanelPx = with(density) { maxMapHeight.toPx() }
    val currentMaxPanelPx by rememberUpdatedState(maxPanelPx)
    val currentOnHeightChanged = rememberUpdatedState(onHeightChanged)

    // An open map follows a resized or rotated window.
    LaunchedEffect(maxPanelPx) {
        if (panelHeight.value > 0f) panelHeight.snapTo(maxPanelPx)
    }
    LaunchedEffect(panelHeight, handleHeightPx) {
        snapshotFlow { panelHeight.value }.collect { height -> currentOnHeightChanged.value(height + handleHeightPx) }
    }

    // Also after an interrupted drag, as when the browser takes the touch over: the panel never rests half open.
    fun settlePanel() {
        scope.launch {
            val isOpen = panelHeight.value > currentMaxPanelPx * SNAP_THRESHOLD_FRACTION
            panelHeight.animateTo(if (isOpen) currentMaxPanelPx else 0f, tween(SNAP_ANIMATION_MILLIS))
        }
    }

    val follower = rememberWebMapForecastFollower(loads, rememberWebRestingMapLoader(loads, onLocationChanged))
    val binding = remember(follower) { ForecastMapPanelBinding(scope, follower) }

    // Recenter the map when the forecast location changes from outside the panel (e.g. a favorite jump), and when it is
    // opened again.
    LaunchedEffect(binding, currentLocation.latitude, currentLocation.longitude, loads.openings) {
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
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val next = (panelHeight.value - dragAmount.y).coerceIn(0f, currentMaxPanelPx)
                                    scope.launch { panelHeight.snapTo(next) }
                                },
                                onDragEnd = { settlePanel() },
                                onDragCancel = { settlePanel() },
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

private class ForecastMapPanelBinding(
    private val scope: CoroutineScope,
    private val follower: WebMapForecastFollower,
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
        follower.attach(host, onMessageShown = ::showStatus, onMessageCleared = { showStatus(null) })
        render(content)
        appliedLayer = content.layer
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
            createMap(module, canvas)
        }
    }

    private fun createMap(module: kotlin.js.JsAny, canvas: HTMLDivElement) {
        val current = requireNotNull(content)
        // Also a stop from before the panel closed, whose forecast still waits.
        val center = follower.waitingCenter
            ?: ForecastMapLocation(current.location.latitude, current.location.longitude)
        val camera = MapCameraPosition(center.latitude, center.longitude, PANEL_MAP_ZOOM)
        val created = WebForecastPanelInterop.createMap(module, canvas, camera, current.layer)
        mapModule = module
        map = created
        appliedLayer = current.layer
        subscriptions += follower.listenTo(created)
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

    fun recenter(location: PlaceLocation) = follower.follow(location, map)

    fun release(host: HTMLDivElement) {
        if (root !== host) return
        disposed = true
        follower.release(map)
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
        root = null
    }
}

private fun divElement(cssClass: String): HTMLDivElement =
    (document.createElement("div") as HTMLDivElement).apply { className = cssClass }

private val MapPanelHandleHeight = 24.dp
private val HandleBarWidth = 32.dp
private val HandleBarHeight = 4.dp
private val PanelCorner = 12.dp
private val PanelElevation = 4.dp
private const val HANDLE_ALPHA = 0.4f
private const val SNAP_THRESHOLD_FRACTION = 0.25f
private const val SNAP_ANIMATION_MILLIS = 200
private const val PANEL_MAP_ZOOM = 12.0

@Preview
@Composable
private fun WebForecastMapPanelPreview() {
    WebForecastMapPanel(
        currentLocation = WebPreviewData.brauneck,
        favoritePlaces = WebPreviewData.favoritePlaces,
        mapLayer = MapLayerPreference.OPENFREEMAP,
        maxMapHeight = 200.dp,
        onHeightChanged = {},
        onLocationChanged = {},
        loads = remember { ForecastMapLoads() },
        modifier = Modifier.fillMaxSize(),
    )
}
