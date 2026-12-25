package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastSnapshot

/**
 * The latest forecasts in memory, so that a place opened again shows its forecast at once. Every move
 * of the forecast map panel adds a place, so the oldest ones are evicted; the shown forecast stays with
 * its load controller anyway.
 */
internal class ForecastMemoryCache {
    private val forecasts = LinkedHashMap<String, ForecastSnapshot>()

    @Synchronized
    operator fun get(key: String): ForecastSnapshot? = forecasts[key]

    @Synchronized
    fun put(key: String, snapshot: ForecastSnapshot) {
        // Insert again so that the map stays ordered by the last use.
        forecasts.remove(key)
        forecasts[key] = snapshot
        while (forecasts.size > MAX_FORECASTS_IN_MEMORY) forecasts.remove(forecasts.keys.first())
    }

    @Synchronized
    fun clear() {
        forecasts.clear()
    }
}

internal const val MAX_FORECASTS_IN_MEMORY = 10
