package com.cloudbasepredictor.data.terrain

import kotlin.math.floor

/** The heights of a place on flat land or sea: known without a file, and nothing around the place to measure. */
val FLAT_TERRAIN_HEIGHTS: List<Double> = emptyList()

/** What the index of the terrain grid says about a cell. */
enum class TerrainCoverage {
    /** The cell has a file. */
    FILE,

    /** Flat land or sea without a file. */
    FLAT,

    /** Not in the grid: Antarctica and the far north. */
    UNKNOWN,
}

/** A cell of the terrain grid: one degree, named after its south-west corner. */
data class TerrainCell(val south: Int, val west: Int) {
    /** The path of its file below the folder of the version. */
    val path: String get() = "$south/$west.json"

    val coverage: TerrainCoverage
        get() = when (TERRAIN_GRID_CELLS[(south + QUARTER_TURN) * FULL_TURN + west + HALF_TURN]) {
            '#' -> TerrainCoverage.FILE
            '.' -> TerrainCoverage.FLAT
            else -> TerrainCoverage.UNKNOWN
        }

    companion object {
        /** The cell of a place; null for latitude 90 and for a position that is none. */
        fun at(latitude: Double, longitude: Double): TerrainCell? =
            if (latitude >= -QUARTER_TURN && latitude < QUARTER_TURN && longitude.isFinite()) {
                TerrainCell(floor(latitude).toInt(), floor(longitudeInGrid(longitude)).toInt())
            } else {
                null
            }
    }
}

/** What the grid knows about the terrain around a place. */
internal fun terrainCoverage(latitude: Double, longitude: Double): TerrainCoverage =
    TerrainCell.at(latitude, longitude)?.coverage ?: TerrainCoverage.UNKNOWN

/** The longitude of a place from -180 to just below 180, as the cells count it: 180 becomes -180. */
internal fun longitudeInGrid(longitude: Double): Double {
    if (longitude >= -HALF_TURN && longitude < HALF_TURN) return longitude
    val wrapped = (longitude + HALF_TURN).mod(FULL_TURN.toDouble()) - HALF_TURN
    // A hair west of -180 is rounded up to 180.
    return if (wrapped < HALF_TURN) wrapped else -HALF_TURN.toDouble()
}

private const val QUARTER_TURN = 90
private const val HALF_TURN = 180
private const val FULL_TURN = 360
