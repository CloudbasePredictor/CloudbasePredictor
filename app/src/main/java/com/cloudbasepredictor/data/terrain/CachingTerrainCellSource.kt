package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.storage.readOrNull
import com.cloudbasepredictor.data.storage.writeAtomically
import java.io.File

/**
 * Android [TerrainCellSource]: keeps the published files on the device. They never change, so a kept one is used
 * without a request; above [maxBytes] the ones used longest ago go.
 *
 * Callers run this on an IO dispatcher.
 */
class CachingTerrainCellSource(
    private val published: KtorTerrainCellSource,
    private val directory: File,
    private val maxBytes: Long = MAX_BYTES,
) : TerrainCellSource {
    override suspend fun load(cell: TerrainCell): TerrainCellGrid {
        val file = File(directory, cell.path)
        return readOrNull(file)?.let(::parseOrNull)?.also { file.setLastModified(System.currentTimeMillis()) }
            ?: download(cell, file)
    }

    private suspend fun download(cell: TerrainCell, file: File): TerrainCellGrid {
        val text = published.loadText(cell)
        val grid = TerrainCellGrid.parse(text)
        if (writeAtomically(file, text.encodeToByteArray())) deleteOldest()
        return grid
    }

    private fun parseOrNull(bytes: ByteArray): TerrainCellGrid? = try {
        TerrainCellGrid.parse(bytes.decodeToString())
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun deleteOldest() {
        val files = directory.walk().filter(File::isFile).sortedByDescending(File::lastModified).toList()
        var bytes = 0L
        files.forEach { file ->
            bytes += file.length()
            if (bytes > maxBytes) file.delete()
        }
    }

    companion object {
        const val DIRECTORY = "terrain-grid/v1"

        /** About 500 cells, more than the whole Alps and Himalaya. */
        const val MAX_BYTES = 20L * 1024 * 1024
    }
}
