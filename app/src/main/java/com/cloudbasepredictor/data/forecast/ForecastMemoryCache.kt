package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastSnapshot
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

/**
 * The latest forecasts in memory. Every move of the forecast map panel adds a place, so the oldest
 * ones are evicted, except those that somebody observes.
 */
internal class ForecastMemoryCache {
    private val forecasts = MutableStateFlow<Map<String, ForecastSnapshot>>(emptyMap())
    private val observers = ConcurrentHashMap<String, Int>()

    fun observe(key: String): Flow<ForecastSnapshot?> = forecasts
        .map { it[key] }
        .distinctUntilChanged()
        .onStart { observers.merge(key, 1, Int::plus) }
        .onCompletion { observers.computeIfPresent(key) { _, count -> (count - 1).takeIf { it > 0 } } }

    operator fun get(key: String): ForecastSnapshot? = forecasts.value[key]

    fun put(key: String, snapshot: ForecastSnapshot) {
        forecasts.update { current ->
            val updated = LinkedHashMap(current)
            // Insert again so that the map stays ordered by the last use.
            updated.remove(key)
            updated[key] = snapshot
            val evictable = updated.keys.filter { it != key && !observers.containsKey(it) }
            evictable.take((updated.size - MAX_FORECASTS_IN_MEMORY).coerceAtLeast(0)).forEach(updated::remove)
            updated
        }
    }

    fun clear() {
        forecasts.value = emptyMap()
    }
}

internal const val MAX_FORECASTS_IN_MEMORY = 10
