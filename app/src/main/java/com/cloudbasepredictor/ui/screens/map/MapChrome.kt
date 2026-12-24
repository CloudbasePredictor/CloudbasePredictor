package com.cloudbasepredictor.ui.screens.map

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.min

private const val NORTH_BUTTON_VISIBILITY_THRESHOLD_DEGREES = 1.0
private val BUTTON_SIZE = 40.dp
private val TOUCH_SIZE = 48.dp

/** What the touch area adds on each side of a button. */
private val TOUCH_MARGIN = (TOUCH_SIZE - BUTTON_SIZE) / 2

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
) {
    var showMapLayerMenu by rememberSaveable { mutableStateOf(false) }
    val normalizedCameraBearing = normalizedBearingDegrees(bearing)
    val top = (if (showsNavigation) 42.dp else 12.dp) - TOUCH_MARGIN

    Box(modifier = modifier.fillMaxSize()) {
        if (showsNavigation) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(start = 12.dp - TOUCH_MARGIN, top = top),
            ) {
                MapChromeIconButton(
                    onClick = onFavoritesClick,
                    imageVector = Icons.Filled.Star,
                    contentDescription = stringResource(R.string.cd_favorites),
                    modifier = Modifier.testTag(MapTestTags.FAVORITES_BUTTON),
                    contentColor = Color(0xFFFFD700),
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(end = 12.dp - TOUCH_MARGIN, top = top),
            horizontalAlignment = Alignment.End,
        ) {
            if (showsNavigation) {
                MapChromeIconButton(
                    onClick = onSettingsClick,
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = stringResource(R.string.cd_settings),
                    modifier = Modifier.testTag(MapTestTags.SETTINGS_BUTTON),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onClose != null) {
                MapChromeIconButton(
                    onClick = onClose,
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close_map),
                    modifier = Modifier.testTag(MapTestTags.CLOSE_BUTTON),
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            MapChromeIconButton(
                onClick = onCurrentLocationClick,
                imageVector = Icons.Outlined.MyLocation,
                contentDescription = stringResource(R.string.cd_current_location),
                modifier = Modifier.testTag(MapTestTags.CURRENT_LOCATION_BUTTON),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (shouldShowNorthButton(bearing)) {
                MapChromeIconButton(
                    onClick = onResetNorthClick,
                    imageVector = Icons.Outlined.Explore,
                    contentDescription = stringResource(R.string.cd_reset_north),
                    modifier = Modifier.testTag(MapTestTags.NORTH_BUTTON),
                    contentColor = MaterialTheme.colorScheme.primary,
                    iconModifier = Modifier.rotate(-normalizedCameraBearing.toFloat()),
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
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )

                // The menu opens at the visible button.
                Box(Modifier.matchParentSize().padding(TOUCH_MARGIN)) {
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
        }
    }
}

/** Takes touches on 48 dp and looks 40 dp large. Neighbors touch each other, so the looks stay 8 dp apart. */
@Composable
private fun MapChromeIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    iconModifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val elevation by animateDpAsState(if (isPressed) 6.dp else 2.dp)
    Box(
        modifier = modifier
            .size(TOUCH_SIZE)
            .clickable(interactionSource, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.size(BUTTON_SIZE),
            shape = FloatingActionButtonDefaults.shape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            contentColor = contentColor,
            shadowElevation = elevation,
        ) {
            Box(
                modifier = Modifier.indication(interactionSource, ripple()),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = imageVector,
                    contentDescription = contentDescription,
                    modifier = iconModifier,
                )
            }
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

@Preview(showBackground = true)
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
            modifier = Modifier.size(width = 320.dp, height = 220.dp),
        )
    }
}
