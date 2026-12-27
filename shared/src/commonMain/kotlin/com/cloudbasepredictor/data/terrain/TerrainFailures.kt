package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.forecast.ForecastRefreshScheduler
import com.cloudbasepredictor.data.forecast.RetryWait
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.TimeSource

/** The cells whose last download failed, and how long each waits before the next one. */
internal class TerrainFailures(private val nowMillis: () -> Long, private val timeSource: TimeSource) {
    private val mutableCells = MutableStateFlow<Map<TerrainCell, Failure>>(emptyMap())
    val cells: StateFlow<Map<TerrainCell, Failure>> = mutableCells.asStateFlow()

    fun count(cell: TerrainCell): Int = cells.value[cell]?.count ?: 0

    /** 0 when [cell] can be asked for. */
    fun waitMillis(cell: TerrainCell): Long = cells.value[cell]?.wait?.remainingMillis ?: 0

    /** The [count]th failure of [cell] in a row. */
    fun add(cell: TerrainCell, count: Int) {
        val wait = RetryWait(ForecastRefreshScheduler.retryDelayMillis(count), nowMillis, timeSource)
        mutableCells.update { it + (cell to Failure(count, wait)) }
    }

    fun remove(cell: TerrainCell) = mutableCells.update { it - cell }

    class Failure(val count: Int, val wait: RetryWait)
}
