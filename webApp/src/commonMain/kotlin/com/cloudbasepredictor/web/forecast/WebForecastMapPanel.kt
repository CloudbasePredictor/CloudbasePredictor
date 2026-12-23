@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.forecast

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace

/**
 * Draggable bottom map panel for the forecast screen (mirrors Android's `ForecastMapPanel`). Drag the
 * handle up to reveal a live map of up to [maxMapHeight] with a center crosshair; panning it updates
 * the forecast location in place, rate-limited via the shared
 * [com.cloudbasepredictor.model.forecastMapLocationUpdateDecision]. A move that the limits ignore is
 * explained on the map. The height with the handle goes in pixels to [onHeightChanged] so the chart can shrink.
 * MapLibre lazy-loads only when the panel is first expanded so it stays out of the initial bundle.
 */
@Suppress("LongParameterList")
@Composable
internal expect fun WebForecastMapPanel(
    currentLocation: PlaceLocation,
    favoritePlaces: List<SavedPlace>,
    mapLayer: MapLayerPreference,
    maxMapHeight: Dp,
    onHeightChanged: (Float) -> Unit,
    onLocationChanged: (PlaceLocation) -> Unit,
    modifier: Modifier,
)
