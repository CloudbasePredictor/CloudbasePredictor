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

    /** 0 when [cell] can be asked for. */
    fun waitMillis(cell: TerrainCell): Long = cells.value[cell]?.wait?.remainingMillis ?: 0

    /**
     * Another failure of [cell]. During the wait it changes nothing: the user asked, or another place of the cell,
     * which shares the download.
     */
    fun add(cell: TerrainCell) {
        if (waitMillis(cell) > 0) return
        val count = (cells.value[cell]?.count ?: 0) + 1
        val wait = RetryWait(ForecastRefreshScheduler.retryDelayMillis(count), nowMillis, timeSource)
        mutableCells.update { it + (cell to Failure(count, wait)) }
    }

    fun remove(cell: TerrainCell) = mutableCells.update { it - cell }

    class Failure(val count: Int, val wait: RetryWait)
}
