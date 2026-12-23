package com.cloudbasepredictor.web.forecast

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/** Height of the drag handle; it stays visible while the map is closed. */
internal val MapPanelHandleHeight = 24.dp

/** Space the forecast leaves free below its content for the closed panel. */
private val MapPanelPeek = 28.dp

/** What the map panel takes from the forecast screen of [contentHeight] while its map is [mapHeight] tall. */
data class WebForecastMapPanelSpace(
    val mapHeight: Dp = 0.dp,
    private val contentHeight: Dp = Dp.Unspecified,
    private val isPhoneLandscape: Boolean = false,
) {
    val isMapOpen: Boolean = mapHeight > 0.dp
    val height: Dp = MapPanelPeek + mapHeight

    /**
     * On short screens the model selector gives its row to the chart while the map is open. In phone
     * landscape it stands beside the chart and takes nothing from it.
     */
    val hidesModelPill: Boolean = isMapOpen && isShortScreen(contentHeight) && !isPhoneLandscape
}

/**
 * The open map takes a third of the space it shares with the chart, as on Android, so the chart
 * shrinks but stays complete; in phone landscape it takes a quarter. [contentHeight] is the forecast
 * screen between the app bars.
 */
internal fun maxForecastMapHeight(contentHeight: Dp, isPhoneLandscape: Boolean = false): Dp {
    val headerHeight = when {
        isPhoneLandscape -> LandscapeHeaderHeight
        isShortScreen(contentHeight) -> HeaderHeight - ModelPillHeight
        else -> HeaderHeight
    }
    val share = if (isPhoneLandscape) LANDSCAPE_MAP_SHARE else MAP_SHARE
    return ((contentHeight - headerHeight) / share).coerceAtLeast(MinMapHeight)
}

private fun isShortScreen(contentHeight: Dp): Boolean = contentHeight < ShortScreenHeight

// Everything on the forecast screen that is neither chart nor map: title, view and model selectors,
// day chips, attribution line, map handle and the gaps between them.
private val HeaderHeight = 288.dp

// In phone landscape the controls stand beside the chart: only the map handle and the gaps are left.
private val LandscapeHeaderHeight = 36.dp
private val ModelPillHeight = 56.dp
private val MinMapHeight = 72.dp
private val ShortScreenHeight = 560.dp
private const val MAP_SHARE = 3

// The Stüve diagram also needs its hour slider, so a third would leave too little of it.
private const val LANDSCAPE_MAP_SHARE = 4
