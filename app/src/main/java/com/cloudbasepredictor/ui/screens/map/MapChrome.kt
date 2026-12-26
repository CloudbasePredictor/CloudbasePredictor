@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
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
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.ui.components.MapAttributionStrip
import com.cloudbasepredictor.ui.components.mapAttributionStripMinHeight
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.ReadableContentMaxWidth
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.min

private const val NORTH_BUTTON_VISIBILITY_THRESHOLD_DEGREES = 1.0
private val BUTTON_SIZE = 48.dp

/**
 * The least height of the card slot: the slot's top padding and message gap, the card's padding, its gap
 * and its row of buttons, plus [CARD_FLOOR_LINE] for the first line of the name, which grows with the font.
 */
private val CARD_FLOOR = 108.dp
private val CARD_FLOOR_LINE = 24.sp

/** Between two buttons, so a gloved finger does not hit the neighbour. */
private val BUTTON_GAP = 8.dp
private val EDGE_MARGIN = 12.dp

/**
 * The controls over the map: at the top the row of chips that lead to places, beside it settings,
 * where there is no navigation rail, and the close button of a map beside the forecast; the map's own
 * buttons at the bottom right, in thumb reach. Those stand above [card] where there is room and
 * beside it where the card leaves the edge free; the [attribution] spans the bottom edge.
 */
@Composable
internal fun MapChrome(
    mapLayer: MapLayerPreference,
    bearing: Double,
    onFavoritesClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onCurrentLocationClick: () -> Unit,
    onResetNorthClick: () -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    modifier: Modifier = Modifier,
    onRecentClick: () -> Unit = {},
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

    Box(modifier = modifier.fillMaxSize()) {
        MapTopBar(
            onFavoritesClick = onFavoritesClick,
            onRecentClick = onRecentClick,
            onLaunchSitesClick = onLaunchSitesClick,
            onSettingsClick = onSettingsClick.takeIf { showsNavigation },
            onClose = onClose,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(safeArea)
                .padding(start = EDGE_MARGIN, top = EDGE_MARGIN, end = EDGE_MARGIN),
        )

        MapBottomLayout(
            // The map buttons stay below the top row, also when a tall card pushes them up.
            groupTop = EDGE_MARGIN + BUTTON_SIZE + BUTTON_GAP,
            buttons = {
                MapButtonGroup(
                    mapLayer = mapLayer,
                    bearing = bearing,
                    onCurrentLocationClick = onCurrentLocationClick,
                    onResetNorthClick = onResetNorthClick,
                    onMapLayerSelected = onMapLayerSelected,
                    modifier = Modifier.padding(end = EDGE_MARGIN, bottom = BUTTON_GAP),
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
 * The chips that lead to places, scrolling sideways where they do not fit, then settings and the
 * close button of a map pane at the right end.
 */
@Composable
private fun MapTopBar(
    onFavoritesClick: () -> Unit,
    onRecentClick: () -> Unit,
    onLaunchSitesClick: (() -> Unit)?,
    onSettingsClick: (() -> Unit)?,
    onClose: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(BUTTON_GAP),
    ) {
        MapChipRow(
            onFavoritesClick = onFavoritesClick,
            onRecentClick = onRecentClick,
            onLaunchSitesClick = onLaunchSitesClick,
            modifier = Modifier.weight(1f),
        )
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
}

/** Nearest to the thumb the current location, above it the layers and, while the map is turned, north. */
@Composable
private fun MapButtonGroup(
    mapLayer: MapLayerPreference,
    bearing: Double,
    onCurrentLocationClick: () -> Unit,
    onResetNorthClick: () -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMapLayerMenu by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(BUTTON_GAP),
    ) {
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

        MapChromeIconButton(
            onClick = onCurrentLocationClick,
            imageVector = Icons.Outlined.MyLocation,
            contentDescription = stringResource(R.string.cd_current_location),
            modifier = Modifier.testTag(MapTestTags.CURRENT_LOCATION_BUTTON),
            contentColor = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Stacks the attribution at the bottom, the card above it and the buttons above the card. Where the
 * card leaves room at the right edge, the buttons stay at the bottom beside it. Where the buttons do
 * not fit whole between [groupTop] and the card, they are not placed until the card goes away: a
 * button that the card covers only in part would keep a sliver that still takes taps.
 *
 * The height goes, in this order, to the buttons at the top (above [groupTop]), to
 * [attributionMinHeight] of the attribution (one line of the credits, which must stay readable), to the
 * card, to these buttons and last to the rest of the attribution, which scrolls in what is left: in a
 * narrow pane at a large font scale its text would otherwise wrap so high that the buttons climb over
 * the ones at the top and the card has no room left. Only where not even its least height is left do
 * the buttons climb over the top ones. The timer takes no touches, so it needs no room of its own.
 */
@Composable
private fun MapBottomLayout(
    groupTop: Dp,
    buttons: @Composable () -> Unit,
    card: @Composable () -> Unit,
    timer: @Composable () -> Unit,
    attribution: @Composable () -> Unit,
    attributionMinHeight: Dp,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf(buttons, card, attribution, { Box { timer() } }),
        modifier = modifier,
    ) { measurables, constraints ->
        val (buttonMeasurables, cardMeasurables, attributionMeasurables) = measurables
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val buttonPlaceables = buttonMeasurables.map { it.measure(loose) }
        val buttonsWidth = buttonPlaceables.maxOfOrNull { it.width } ?: 0
        val buttonsHeight = buttonPlaceables.sumOf { it.height }
        val minAttribution = attributionMinHeight.roundToPx()
        // The card scrolls below the buttons at the top rather than draw over them, as in the short pane
        // beside the forecast. Where even its buttons and the first line of its name do not fit there, as in
        // the short pane under the forecast, it keeps that much and draws over the buttons at the top.
        val belowTopRoom = height - groupTop.roundToPx() - minAttribution
        val cardFloor = CARD_FLOOR.roundToPx() + CARD_FLOOR_LINE.roundToPx()
        val cardRoom = if (belowTopRoom >= cardFloor) belowTopRoom else minOf(cardFloor, height - minAttribution)
        val cardPlaceables = cardMeasurables.map { it.measure(loose.copy(maxHeight = cardRoom.coerceAtLeast(0))) }
        val cardHeight = cardPlaceables.maxOfOrNull { it.height } ?: 0
        // The card and the buttons come first; the attribution scrolls in what they leave.
        val belowTop = height - groupTop.roundToPx()
        val attributionRoom = minOf(belowTop - buttonsHeight, belowTop - cardHeight).coerceAtLeast(minAttribution)
        val attributionPlaceables = attributionMeasurables.map {
            it.measure(loose.copy(maxHeight = minOf(loose.maxHeight, attributionRoom)))
        }
        val attributionHeight = attributionPlaceables.maxOfOrNull { it.height } ?: 0
        val aboveAttribution = (height - attributionHeight).coerceAtLeast(0)

        val cardWidth = minOf(width, ReadableContentMaxWidth.roundToPx())
        val isBesideCard = (width - cardWidth) / 2 >= buttonsWidth
        val lowest = aboveAttribution - buttonsHeight
        val aboveCard = aboveAttribution - cardHeight - buttonsHeight
        // Without a selection the card slot keeps only its padding, which takes no taps.
        val shownCardHeight = heightOfCard(cardHeight, leastHeight = BUTTON_SIZE.roundToPx())
        val hasCard = shownCardHeight > 0
        val buttonsY = when {
            isBesideCard -> lowest
            !hasCard -> aboveCard.coerceIn(minOf(groupTop.roundToPx(), lowest), lowest)
            aboveCard >= groupTop.roundToPx() -> minOf(aboveCard, lowest)
            else -> null
        }

        val timerPlaceable = measurables.last().first().measure(loose)
        val timerBottom = aboveAttribution - shownCardHeight - BUTTON_GAP.roundToPx()
        // Over the top of a card that leaves no room above it, but never over the buttons at the top.
        val timerY = maxOf(timerBottom - timerPlaceable.height, groupTop.roundToPx())

        layout(width, height) {
            var y = buttonsY ?: 0
            if (buttonsY != null) {
                buttonPlaceables.forEach { placeable ->
                    placeable.place(width - placeable.width, y)
                    y += placeable.height
                }
            }
            cardPlaceables.forEach { it.place((width - it.width) / 2, aboveAttribution - it.height) }
            timerPlaceable.place(EDGE_MARGIN.roundToPx(), timerY)
            attributionPlaceables.forEach { it.place((width - it.width) / 2, height - it.height) }
        }
    }
}

/** 0 for a slot lower than any card. */
private fun heightOfCard(slotHeight: Int, leastHeight: Int): Int = if (slotHeight >= leastHeight) slotHeight else 0

/** A round 48 dp button that takes touches on all of itself. */
@Composable
private fun MapChromeIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    iconModifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val elevation by animateDpAsState(if (isPressed) 6.dp else 2.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.size(BUTTON_SIZE),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        contentColor = contentColor,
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
            onCurrentLocationClick = {},
            onResetNorthClick = {},
            onMapLayerSelected = {},
            onLaunchSitesClick = {},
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
            onCurrentLocationClick = {},
            onResetNorthClick = {},
            onMapLayerSelected = {},
            showsNavigation = false,
            onClose = {},
            attribution = { MapAttributionStrip(text = PreviewData.mapAttributionText) },
        )
    }
}
