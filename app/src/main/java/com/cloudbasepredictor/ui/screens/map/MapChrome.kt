@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.ui.components.MapAttributionStrip
import com.cloudbasepredictor.ui.components.mapAttributionStripMinHeight
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.ReadableContentMaxWidth
import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.min

private const val NORTH_BUTTON_VISIBILITY_THRESHOLD_DEGREES = 1.0
internal val BUTTON_SIZE = 48.dp

/** Between two buttons, so a gloved finger does not hit the neighbour. */
internal val BUTTON_GAP = 8.dp
internal val EDGE_MARGIN = 12.dp

/** In a map pane lower than this the map buttons stand level with the chips. */
private val LOW_PANE_MAX_HEIGHT = 264.dp

/** Material's alpha for the content of a control that is off. */
private const val DISABLED_CONTENT_ALPHA = 0.38f

/**
 * The controls over the map: at the top the search bar, beside it settings, where there is no navigation
 * rail, and the close button of a map beside the forecast, and under them the row of chips that lead to
 * places; the map's own buttons at the bottom right, in thumb reach: north while the map is turned, the
 * layers, + and − and lowest Near me. Those stand above [card] where there is room and
 * beside it where the card leaves the edge free; the [attribution] spans the bottom edge.
 */
@Composable
internal fun MapChrome(
    mapLayer: MapLayerPreference,
    bearing: Double,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    /** Near me: the map goes to the device and shows the "My location" card. */
    onNearMeClick: () -> Unit,
    onResetNorthClick: () -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    modifier: Modifier = Modifier,
    /** The + and − between the layers and Near me. */
    zoom: MapZoomControls = MapZoomControls.Inert,
    onRecentClick: () -> Unit = {},
    /** The bar of the search at the start of the top row; null leaves it out and the chips take its place. */
    searchBar: (@Composable (Modifier) -> Unit)? = null,
    /** Opens the launch sites around the map; null while the map shows none. */
    onLaunchSitesClick: (() -> Unit)? = null,
    /** Without the navigation rail the map itself leads to the settings. */
    showsNavigation: Boolean = true,
    /** Closes the map beside the forecast; null where it is the only pane. */
    onClose: (() -> Unit)? = null,
    /** The selected place, at most [ReadableContentMaxWidth] wide in the middle. */
    card: @Composable () -> Unit = {},
    /** Tells when the forecast beside the map loads; it stands at the bottom left, above [card]. */
    timer: @Composable () -> Unit = {},
    attribution: @Composable () -> Unit = {},
    /** The height the [attribution] keeps whatever else needs room: one line of its text above the bar. */
    attributionMinHeight: Dp = mapAttributionStripMinHeight(),
) {
    // The status bar at the top, side bars and cutouts at the sides keep the controls clear.
    val safeArea = WindowInsets.statusBars.union(
        WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isLowPane = onClose != null && maxHeight < LOW_PANE_MAX_HEIGHT
        val buttonsInRow = if (shouldShowNorthButton(bearing)) 3 else 2
        MapTopBar(
            searchBar = searchBar,
            onFavoritesClick = onFavoritesClick,
            onRecentClick = onRecentClick,
            onLaunchSitesClick = onLaunchSitesClick,
            onSettingsClick = onSettingsClick.takeIf { showsNavigation },
            onClose = onClose,
            chipsEnd = if (isLowPane) (BUTTON_SIZE + BUTTON_GAP) * buttonsInRow else 0.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(safeArea)
                .padding(start = EDGE_MARGIN, top = EDGE_MARGIN, end = EDGE_MARGIN),
        )

        MapBottomLayout(
            // The map buttons stay below the rows at the top, also when a tall card pushes them up.
            groupTop = EDGE_MARGIN + (BUTTON_SIZE + BUTTON_GAP) * (if (searchBar != null) 2 else 1),
            closeBottom = (EDGE_MARGIN + BUTTON_SIZE + BUTTON_GAP).takeIf { onClose != null },
            upperButtons = {
                MapUpperButtons(
                    mapLayer = mapLayer,
                    bearing = bearing,
                    onResetNorthClick = onResetNorthClick,
                    onMapLayerSelected = onMapLayerSelected,
                )
            },
            zoomButtons = { MapZoomButtons(zoom) },
            lowerButtons = {
                MapChromeIconButton(
                    onClick = onNearMeClick,
                    imageVector = Icons.Outlined.MyLocation,
                    contentDescription = stringResource(R.string.cd_near_me),
                    modifier = Modifier.testTag(MapTestTags.NEAR_ME_BUTTON),
                    contentColor = MaterialTheme.colorScheme.primary,
                )
            },
            card = card,
            timer = timer,
            attribution = attribution,
            attributionMinHeight = attributionMinHeight,
            // The attribution reaches the bottom edge and keeps its text clear of the navigation bar
            // itself.
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(safeArea),
        )
    }
}

/**
 * The search bar, then settings and the close button of a map pane at the right end; under them the chips
 * that lead to places, scrolling sideways where they do not fit. Without the search the chips take its place.
 */
@Composable
private fun MapTopBar(
    searchBar: (@Composable (Modifier) -> Unit)?,
    onFavoritesClick: () -> Unit,
    onRecentClick: () -> Unit,
    onLaunchSitesClick: (() -> Unit)?,
    onSettingsClick: (() -> Unit)?,
    onClose: (() -> Unit)?,
    /** What the chips under the search leave free at the right for the map buttons. */
    chipsEnd: Dp,
    modifier: Modifier = Modifier,
) {
    val chips = @Composable { chipsModifier: Modifier ->
        MapChipRow(
            onFavoritesClick = onFavoritesClick,
            onRecentClick = onRecentClick,
            onLaunchSitesClick = onLaunchSitesClick,
            modifier = chipsModifier,
        )
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(BUTTON_GAP)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP),
        ) {
            if (searchBar != null) {
                searchBar(Modifier.weight(1f))
            } else {
                chips(Modifier.weight(1f))
            }
            if (onSettingsClick != null) {
                MapChromeIconButton(
                    onClick = onSettingsClick,
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    modifier = Modifier.testTag(MapTestTags.SETTINGS_BUTTON),
                )
            }
            if (onClose != null) {
                MapChromeIconButton(
                    onClick = onClose,
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close_map),
                    modifier = Modifier.testTag(MapTestTags.CLOSE_BUTTON),
                )
            }
        }
        if (searchBar != null) chips(Modifier.fillMaxWidth().padding(end = chipsEnd))
    }
}

/** North while the map is turned and the layers, two buttons for [MapBottomLayout] to place. */
@Composable
private fun MapUpperButtons(
    mapLayer: MapLayerPreference,
    bearing: Double,
    onResetNorthClick: () -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
) {
    var showMapLayerMenu by rememberSaveable { mutableStateOf(false) }
    if (shouldShowNorthButton(bearing)) {
        MapChromeIconButton(
            onClick = onResetNorthClick,
            imageVector = Icons.Outlined.Explore,
            contentDescription = stringResource(R.string.cd_reset_north),
            modifier = Modifier.testTag(MapTestTags.NORTH_BUTTON),
            contentColor = MaterialTheme.colorScheme.primary,
            iconModifier = Modifier.rotate(-normalizedBearingDegrees(bearing).toFloat()),
        )
    }

    Box {
        MapChromeIconButton(
            onClick = { showMapLayerMenu = true },
            imageVector = Icons.Outlined.Layers,
            contentDescription = stringResource(R.string.cd_map_layer),
            modifier = Modifier.testTag(MapTestTags.LAYER_BUTTON),
            contentColor = if (mapLayer != MapLayerPreference.OPENFREEMAP) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        DropdownMenu(
            expanded = showMapLayerMenu,
            onDismissRequest = { showMapLayerMenu = false },
        ) {
            MapLayerPreference.entries.forEach { layer ->
                DropdownMenuItem(
                    text = { Text(text = stringResource(layer.labelRes())) },
                    leadingIcon = {
                        RadioButton(
                            selected = layer == mapLayer,
                            onClick = null,
                        )
                    },
                    onClick = {
                        onMapLayerSelected(layer)
                        showMapLayerMenu = false
                    },
                )
            }
        }
    }
}

/**
 * The + and − of the map, each off at its limit. An off button still takes its touches, so that a tap
 * beside the limit does not choose the place under it.
 */
@Composable
private fun MapZoomButtons(zoom: MapZoomControls) {
    Column(verticalArrangement = Arrangement.spacedBy(BUTTON_GAP)) {
        MapChromeIconButton(
            onClick = zoom.onZoomIn,
            imageVector = Icons.Outlined.Add,
            contentDescription = stringResource(R.string.cd_zoom_in),
            modifier = Modifier.testTag(MapTestTags.ZOOM_IN_BUTTON),
            enabled = zoom.canZoomIn,
        )
        MapChromeIconButton(
            onClick = zoom.onZoomOut,
            imageVector = Icons.Outlined.Remove,
            contentDescription = stringResource(R.string.cd_zoom_out),
            modifier = Modifier.testTag(MapTestTags.ZOOM_OUT_BUTTON),
            enabled = zoom.canZoomOut,
        )
    }
}

/** What the + and − buttons do and whether the map can go further in or out. */
internal data class MapZoomControls(
    val canZoomIn: Boolean,
    val canZoomOut: Boolean,
    val onZoomIn: () -> Unit,
    val onZoomOut: () -> Unit,
) {
    companion object {
        /** For previews and tests of the other controls: both buttons on, doing nothing. */
        val Inert = MapZoomControls(canZoomIn = true, canZoomOut = true, onZoomIn = {}, onZoomOut = {})
    }
}

/** A round 48 dp button that takes touches on all of itself. */
@Composable
private fun MapChromeIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    iconModifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val elevation by animateDpAsState(if (isPressed) 6.dp else 2.dp)
    Surface(
        onClick = onClick,
        // Off, it still takes its touches rather than let the map under it choose a place.
        modifier = modifier
            .size(BUTTON_SIZE)
            .then(if (enabled) Modifier else Modifier.pointerInput(Unit) {}),
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        contentColor = if (enabled) contentColor else contentColor.copy(alpha = DISABLED_CONTENT_ALPHA),
        shadowElevation = elevation,
        interactionSource = interactionSource,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                modifier = iconModifier,
            )
        }
    }
}

/**
 * A labelled pill that leads to a list of places: 40 dp high and 48 dp of touch, which the line of
 * its text fills up to font scale 2, so the top row stays 48 dp high. Its text names it, so the icon
 * has no description of its own.
 */
private fun MapLayerPreference.labelRes(): Int {
    return when (this) {
        MapLayerPreference.OPENFREEMAP -> R.string.map_layer_openfreemap
        MapLayerPreference.OPENTOPOMAP -> R.string.map_layer_opentopomap
        MapLayerPreference.NASA_GIBS -> R.string.map_layer_nasa_gibs
        MapLayerPreference.ESRI_WORLD_IMAGERY -> R.string.map_layer_esri_world_imagery
    }
}

internal fun normalizedBearingDegrees(bearing: Double): Double {
    val normalized = bearing % 360.0
    return if (normalized < 0.0) normalized + 360.0 else normalized
}

internal fun shouldShowNorthButton(
    bearing: Double,
    thresholdDegrees: Double = NORTH_BUTTON_VISIBILITY_THRESHOLD_DEGREES,
): Boolean {
    val normalizedBearing = normalizedBearingDegrees(bearing)
    val distanceToNorth = min(normalizedBearing, 360.0 - normalizedBearing)
    return distanceToNorth >= thresholdDegrees
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun MapChromePreview() {
    CloudbasePredictorTheme {
        MapChrome(
            mapLayer = MapLayerPreference.ESRI_WORLD_IMAGERY,
            bearing = 32.0,
            onFavoritesClick = {},
            onSettingsClick = {},
            onNearMeClick = {},
            onResetNorthClick = {},
            onMapLayerSelected = {},
            onLaunchSitesClick = {},
            searchBar = { barModifier ->
                MapSearchBar(
                    text = "",
                    strings = PlacesSheetPreviewData.strings.search,
                    onClick = {},
                    onClear = {},
                    modifier = barModifier,
                )
            },
            card = {
                MapSelectionCards(
                    selectedPlace = PreviewData.savedPlace,
                    selectedLaunchSite = null,
                    selectedFavoriteLaunchSite = null,
                    onOpenForecast = {},
                    onDismissSelection = {},
                )
            },
            attribution = { MapAttributionStrip(text = PreviewData.mapAttributionText) },
        )
    }
}

/** The map beside the forecast of a phone on its side: the rail holds settings, the map has its close button. */
@Preview(showBackground = true, widthDp = 264, heightDp = 320)
@Composable
private fun MapChromeBesideForecastPreview() {
    CloudbasePredictorTheme {
        MapChrome(
            mapLayer = MapLayerPreference.OPENFREEMAP,
            bearing = 0.0,
            onFavoritesClick = {},
            onSettingsClick = {},
            onNearMeClick = {},
            onResetNorthClick = {},
            onMapLayerSelected = {},
            showsNavigation = false,
            onClose = {},
            attribution = { MapAttributionStrip(text = PreviewData.mapAttributionText) },
        )
    }
}

/**
 * A phone on its side with the map turned and as close as it goes: the column with north does not fit, so
 * + and − stand beside it, + off.
 */
@Preview(showBackground = true, widthDp = 720, heightDp = 336)
@Composable
private fun MapChromeZoomBesidePreview() {
    CloudbasePredictorTheme {
        MapChrome(
            mapLayer = MapLayerPreference.OPENTOPOMAP,
            bearing = 40.0,
            onFavoritesClick = {},
            onSettingsClick = {},
            onNearMeClick = {},
            onResetNorthClick = {},
            onMapLayerSelected = {},
            zoom = PreviewData.mapZoomAtClosest,
            showsNavigation = false,
            attribution = { MapAttributionStrip(text = PreviewData.mapAttributionText) },
        )
    }
}
