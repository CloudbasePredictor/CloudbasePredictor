@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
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
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.min

private const val NORTH_BUTTON_VISIBILITY_THRESHOLD_DEGREES = 1.0
private val BUTTON_SIZE = 48.dp

/** Between two buttons, so a gloved finger does not hit the neighbour. */
private val BUTTON_GAP = 8.dp
private val EDGE_MARGIN = 12.dp

/**
 * The buttons over the map: favorites and settings at the top, where there is no navigation rail, and
 * the map's own buttons at the bottom right, in thumb reach. Those stand above [card] where there is
 * room and beside it where the card leaves the edge free; the [attribution] spans the bottom edge.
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
    /** Without the navigation rail the map itself leads to the favorites and the settings. */
    showsNavigation: Boolean = true,
    /** Closes the map beside the forecast; null where it is the only pane. */
    onClose: (() -> Unit)? = null,
    /** The selected place, at most [ReadableContentMaxWidth] wide in the middle. */
    card: @Composable () -> Unit = {},
    attribution: @Composable () -> Unit = {},
    /** The height the [attribution] keeps whatever else needs room: one line of its text above the bar. */
    attributionMinHeight: Dp = mapAttributionStripMinHeight(),
) {
    val top = if (showsNavigation) 42.dp else EDGE_MARGIN
    val topEndButtons = (if (showsNavigation) 1 else 0) + (if (onClose != null) 1 else 0)
    // The map buttons stay below the top ones, also when a tall card pushes them up.
    val bottomGroupTop = if (topEndButtons > 0) {
        top + (BUTTON_SIZE + BUTTON_GAP) * topEndButtons
    } else {
        EDGE_MARGIN
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (showsNavigation) {
            MapChromeIconButton(
                onClick = onFavoritesClick,
                imageVector = Icons.Filled.Star,
                contentDescription = stringResource(R.string.cd_favorites),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = EDGE_MARGIN, top = top)
                    .testTag(MapTestTags.FAVORITES_BUTTON),
                contentColor = FavoriteStarColor,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(end = EDGE_MARGIN, top = top),
            verticalArrangement = Arrangement.spacedBy(BUTTON_GAP),
        ) {
            if (showsNavigation) {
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

        MapBottomLayout(
            groupTop = bottomGroupTop,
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
            attribution = attribution,
            attributionMinHeight = attributionMinHeight,
            // The attribution reaches the bottom edge and keeps its text clear of the navigation bar
            // itself; at the sides the bars and cutouts keep everything clear.
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars.union(
                        WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal),
                    ),
                ),
        )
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
 * the buttons climb over the top ones.
 */
@Composable
private fun MapBottomLayout(
    groupTop: Dp,
    buttons: @Composable () -> Unit,
    card: @Composable () -> Unit,
    attribution: @Composable () -> Unit,
    attributionMinHeight: Dp,
    modifier: Modifier = Modifier,
) {
    Layout(
        contents = listOf(buttons, card, attribution),
        modifier = modifier,
    ) { (buttonMeasurables, cardMeasurables, attributionMeasurables), constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val buttonPlaceables = buttonMeasurables.map { it.measure(loose) }
        val buttonsWidth = buttonPlaceables.maxOfOrNull { it.width } ?: 0
        val buttonsHeight = buttonPlaceables.sumOf { it.height }
        val minAttribution = attributionMinHeight.roundToPx()
        val cardPlaceables = cardMeasurables.map {
            it.measure(loose.copy(maxHeight = (height - minAttribution).coerceAtLeast(0)))
        }
        val cardHeight = cardPlaceables.maxOfOrNull { it.height } ?: 0
        // The card and the buttons come first; the attribution scrolls in what they leave.
        val attributionRoom = minOf(height - groupTop.roundToPx() - buttonsHeight, height - cardHeight)
            .coerceAtLeast(minAttribution)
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
        val hasCard = cardHeight >= BUTTON_SIZE.roundToPx()
        val buttonsY = when {
            isBesideCard -> lowest
            !hasCard -> aboveCard.coerceIn(minOf(groupTop.roundToPx(), lowest), lowest)
            aboveCard >= groupTop.roundToPx() -> minOf(aboveCard, lowest)
            else -> null
        }

        layout(width, height) {
            var y = buttonsY ?: 0
            if (buttonsY != null) {
                buttonPlaceables.forEach { placeable ->
                    placeable.place(width - placeable.width, y)
                    y += placeable.height
                }
            }
            cardPlaceables.forEach { it.place((width - it.width) / 2, aboveAttribution - it.height) }
            attributionPlaceables.forEach { it.place((width - it.width) / 2, height - it.height) }
        }
    }
}

/** The star of the favorites, gold on a dark surface and darker on a light one to keep 3:1 against it. */
private val FavoriteStarColor: Color
    @Composable get() = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        Color(0xFFFFD700)
    } else {
        Color(0xFFA87400)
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
