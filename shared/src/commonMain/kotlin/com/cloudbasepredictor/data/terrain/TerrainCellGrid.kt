package com.cloudbasepredictor.data.terrain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The heights of one [TerrainCell] and 10 km around it, decoded from its file. The format is described in
 * https://github.com/CloudbasePredictor/terrain-grid#readme.
 */
class TerrainCellGrid private constructor(
    file: TerrainCellFile,
    /** Rows go north, columns go east. */
    private val steps: ShortArray,
) {
    // The text of the file is not kept beside the decoded heights.
    private val south = file.south
    private val west = file.west
    private val rowsPerDegree = file.rowsPerDegree
    private val columnsPerDegree = file.columnsPerDegree
    private val rows = file.rows
    private val columns = file.columns
    private val stepM = file.stepM

    /**
     * The height between the four nearest heights, metres; null outside the file. A longitude beyond the date line
     * goes on counting: 180.04 for a place at 179.95.
     */
    fun heightM(latitude: Double, longitude: Double): Double? {
        val y = (latitude - south) * rowsPerDegree
        val x = (longitude - west) * columnsPerDegree
        val isInside = y >= 0 && y <= rows - 1 && x >= 0 && x <= columns - 1
        if (!isInside) return null
        val row = y.toInt().coerceAtMost(rows - 2)
        val column = x.toInt().coerceAtMost(columns - 2)
        val north = y - row
        val east = x - column
        val at = row * columns + column
        val southern = steps[at] * (1 - east) + steps[at + 1] * east
        val northern = steps[at + columns] * (1 - east) + steps[at + columns + 1] * east
        return (southern * (1 - north) + northern * north) * stepM
    }

    companion object {
        /** Throws [IllegalArgumentException] for a text that is not a file of the grid. */
        fun parse(text: String): TerrainCellGrid {
            val file = FORMAT.decodeFromString(TerrainCellFile.serializer(), text)
            // Every height has at least one character, so a broken size cannot ask for more memory than the text.
            require(file.rows in 2..file.heights.length && file.columns in 2..file.heights.length / file.rows) {
                "Terrain file with ${file.rows} x ${file.columns} heights in ${file.heights.length} characters."
            }
            return TerrainCellGrid(file, decode(file))
        }

        /** Each height is stored as its change against the one below it, in the first row the one to the left. */
        private fun decode(file: TerrainCellFile): ShortArray {
            val steps = ShortArray(file.rows * file.columns)
            val changes = Changes(file.heights)
            for (i in steps.indices) {
                val neighbour = when {
                    i >= file.columns -> steps[i - file.columns].toInt()
                    i > 0 -> steps[i - 1].toInt()
                    else -> 0
                }
                steps[i] = (neighbour + changes.next()).toShort()
            }
            require(changes.isAtEnd) { "Terrain file with more heights than its size says." }
            return steps
        }

        private val FORMAT = Json { ignoreUnknownKeys = true }
    }

    /** One character is a change; a large one is [LONG] and two characters more. */
    private class Changes(private val text: String) {
        private var at = 0
        val isAtEnd: Boolean get() = at == text.length

        fun next(): Int {
            val code = code()
            return if (code == LONG) {
                (code() - LONG_FIRST) * LONG_BASE + code() - LONG_FIRST - LONG_SHIFT
            } else {
                code - NO_CHANGE
            }
        }

        private fun code(): Int {
            require(at < text.length) { "Terrain file with fewer heights than its size says." }
            return text[at++].code
        }
    }
}

@Serializable
internal class TerrainCellFile(
    val south: Double,
    val west: Double,
    val rowsPerDegree: Int,
    val columnsPerDegree: Int,
    val rows: Int,
    val columns: Int,
    val stepM: Int,
    val heights: String,
)

private const val NO_CHANGE = 79
private const val LONG = '~'.code
private const val LONG_FIRST = 35
private const val LONG_BASE = 55
private const val LONG_SHIFT = 2000
