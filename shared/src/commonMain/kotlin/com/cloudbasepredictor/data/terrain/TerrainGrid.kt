package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.remote.sendRequest
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/** The terrain heights of the project. The files below this address never change. */
const val TERRAIN_GRID_URL = "https://cloudbasepredictor.github.io/terrain-grid/v1/"

/** Where the files of the terrain grid come from. */
fun interface TerrainCellSource {
    /** The heights of a cell that has a file; throws when they cannot be loaded or read. */
    suspend fun load(cell: TerrainCell): TerrainCellGrid
}

/** The published files. A failed request is not repeated here. */
class KtorTerrainCellSource(private val httpClient: HttpClient) : TerrainCellSource {
    override suspend fun load(cell: TerrainCell): TerrainCellGrid = TerrainCellGrid.parse(loadText(cell))

    suspend fun loadText(cell: TerrainCell): String =
        sendRequest(maxRetries = 0) { httpClient.get(TERRAIN_GRID_URL + cell.path) }.bodyAsText()
}

/**
 * The heights around places from the terrain grid. Places in one cell share one request, also at the same time, and
 * the last [MAX_CELLS] cells stay in memory.
 */
class TerrainGrid(
    private val source: TerrainCellSource,
    /** Outlives the callers: they wait for the same file. */
    private val scope: CoroutineScope,
) {
    /** Loaded and on their way, the last used one at the end. A failed one is taken out before anyone hears of it. */
    private val cells = LinkedHashMap<TerrainCell, Deferred<TerrainCellGrid?>>()
    private val mutex = Mutex()

    internal val cellsInMemory: Int get() = cells.size

    /** The heights at the [terrainSamplePoints] of a place, metres; null when its cell has no file or it failed. */
    suspend fun heightsAround(latitude: Double, longitude: Double): List<Double>? {
        val cell = TerrainCell.at(latitude, longitude)?.takeIf { it.coverage == TerrainCoverage.FILE }
        val grid = cell?.let { cellGrid(it).await() } ?: return null
        return terrainSamplePoints(latitude, longitudeInGrid(longitude))
            .mapNotNull { grid.heightM(it.latitude, it.longitude) }
            // Kept as text for each place; the grid itself has steps of 10 m.
            .map { (it * TENTHS).roundToInt() / TENTHS }
            .takeIf { it.size == ThermalTerrain.HEIGHT_COUNT }
    }

    private suspend fun cellGrid(cell: TerrainCell): Deferred<TerrainCellGrid?> = mutex.withLock {
        val grid = cells.remove(cell) ?: scope.async { load(cell) }
        cells[cell] = grid
        forgetExcessCells()
        grid
    }

    /** Cells on their way stay, or a place asking for one now would ask again. */
    private fun forgetExcessCells() {
        val excess = (cells.size - MAX_CELLS).coerceAtLeast(0)
        cells.filterValues { it.isCompleted }.keys.take(excess).forEach { cells.remove(it) }
    }

    /** Null after any failure: the forecast does without the terrain then, and the next one asks again. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun load(cell: TerrainCell): TerrainCellGrid? {
        val grid = try {
            source.load(cell)
        } catch (_: CancellationException) {
            // The client gave the request up, unless this scope ended.
            currentCoroutineContext().ensureActive()
            null
        } catch (failure: Throwable) {
            // Browsers report a lost connection as a plain error.
            if (failure.isFatalRuntimeError()) {
                mutex.withLock { cells.remove(cell) }
                throw failure
            }
            null
        }
        mutex.withLock {
            if (grid == null) cells.remove(cell)
            // After many requests at once, cells that finished meanwhile are still there.
            forgetExcessCells()
        }
        return grid
    }

    companion object {
        /** Up to 91 kB each. */
        const val MAX_CELLS = 8
        private const val TENTHS = 10.0
    }
}
