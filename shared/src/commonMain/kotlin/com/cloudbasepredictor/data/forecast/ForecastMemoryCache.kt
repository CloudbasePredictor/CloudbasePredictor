package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.model.ForecastSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The latest forecasts of one data source in memory, so that a place opened again shows its forecast at once.
 * Every move of the forecast map panel adds a place, so the oldest ones are evicted; the shown forecast stays
 * with its load controller anyway. The source and its forecasts are one value: any thread may read them.
 */
internal class ForecastMemoryCache {
    private val content = MutableStateFlow(Content())

    fun get(source: DataSourcePreference, key: String): ForecastSnapshot? =
        content.value.takeIf { it.source == source }?.forecasts?.get(key)

    /** Forgets the forecasts of another source than [source]; true when it was another one. */
    fun switchTo(source: DataSourcePreference): Boolean {
        val isOther = content.value.source != source
        if (isOther) content.value = Content(source)
        return isOther
    }

    fun put(key: String, snapshot: ForecastSnapshot) = content.update { current ->
        // Insert again so that the map stays ordered by the last use.
        val forecasts = current.forecasts - key + (key to snapshot)
        val excess = (forecasts.size - MAX_FORECASTS_IN_MEMORY).coerceAtLeast(0)
        current.copy(forecasts = forecasts - forecasts.keys.take(excess).toSet())
    }

    fun clear() = content.update { it.copy(forecasts = emptyMap()) }

    private data class Content(
        val source: DataSourcePreference? = null,
        val forecasts: Map<String, ForecastSnapshot> = emptyMap(),
    )
}

internal const val MAX_FORECASTS_IN_MEMORY = 10
