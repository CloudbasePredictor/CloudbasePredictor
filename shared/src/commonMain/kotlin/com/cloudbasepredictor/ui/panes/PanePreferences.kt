package com.cloudbasepredictor.ui.panes

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.data.storage.KeyValueStorage

/**
 * What the user chose for the panes, kept between starts. A phone on its side has little room, so
 * there the map is closed at first and is remembered apart from large windows.
 */
class PanePreferences(private val storage: KeyValueStorage) {
    private var forecastState by mutableStateOf(storage.getBoolean(FORECAST_OPEN_KEY) ?: true)
    private var mapOpen by mutableStateOf(storage.getBoolean(MAP_OPEN_KEY) ?: true)
    private var mapOpenInShortWindow by mutableStateOf(storage.getBoolean(MAP_OPEN_SHORT_KEY) ?: false)
    private val shares = mutableStateMapOf<PaneArrangement, Float>().apply {
        PaneArrangement.entries.forEach { arrangement ->
            storage.getFloat(arrangement.shareKey)?.takeIf { it in 0f..1f }?.let { put(arrangement, it) }
        }
    }

    /** Whether the forecast is on the screen when the app starts in a window with room for both panes. */
    var isForecastOpen: Boolean
        get() = forecastState
        set(value) {
            if (value == forecastState) return
            forecastState = value
            storage.putBoolean(FORECAST_OPEN_KEY, value)
        }

    fun isMapOpen(layout: WindowLayout): Boolean = if (layout.isShort) mapOpenInShortWindow else mapOpen

    fun setMapOpen(layout: WindowLayout, isOpen: Boolean) {
        if (isOpen == isMapOpen(layout)) return
        if (layout.isShort) mapOpenInShortWindow = isOpen else mapOpen = isOpen
        storage.putBoolean(if (layout.isShort) MAP_OPEN_SHORT_KEY else MAP_OPEN_KEY, isOpen)
    }

    /** The user asked for the map; returns whether the forecast stays on the screen beside it. */
    fun showMap(layout: WindowLayout, isForecastShown: Boolean = isForecastOpen): Boolean {
        val isBeside = layout.arrangement != null && isForecastShown
        if (isBeside) setMapOpen(layout, true)
        return isBeside
    }

    /** The user asked for the forecast. A map on the screen stays where there is room for both. */
    fun showForecast(layout: WindowLayout, isMapShown: Boolean) {
        if (layout.arrangement == null) return
        isForecastOpen = true
        if (isMapShown) setMapOpen(layout, true)
    }

    /** The part of the room that the forecast gets. */
    fun share(arrangement: PaneArrangement): Float = shares[arrangement] ?: arrangement.defaultShare

    fun setShare(arrangement: PaneArrangement, share: Float) {
        shares[arrangement] = share
        storage.putFloat(arrangement.shareKey, share)
    }

    private val PaneArrangement.shareKey: String get() = "pane_share_${name.lowercase()}"

    private companion object {
        const val FORECAST_OPEN_KEY = "pane_forecast_open"
        const val MAP_OPEN_KEY = "pane_map_open"
        const val MAP_OPEN_SHORT_KEY = "pane_map_open_short"
    }
}
