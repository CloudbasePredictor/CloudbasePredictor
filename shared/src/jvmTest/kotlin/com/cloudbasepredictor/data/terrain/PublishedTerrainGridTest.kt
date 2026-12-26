package com.cloudbasepredictor.data.terrain

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The published index and published files, as they were read from the terrain grid on 2026-12-26. */
class PublishedTerrainGridTest {
    @Test
    fun theIndexIsThePublishedOne() {
        val file = File("terrain-grid/index.json")

        // The files of a version never change, so this index belongs to every cell below TERRAIN_GRID_URL.
        val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals("58e624a9d4048c8c46749a0b838a951b32e87be1f1a8a2fbadbd373e04330c55", hash)
        val cells = Json.parseToJsonElement(file.readText()).jsonObject.getValue("cells").jsonPrimitive.content
        assertEquals(cells, TERRAIN_GRID_CELLS)
        assertEquals(10_668, cells.count { it == '#' })
    }

    /**
     * expected.json was calculated outside of the app, with the `decode` function of the README of the grid: at 80
     * degrees north, on both sides of the date line south of the equator, and across the equator.
     */
    @Test
    fun heightsAroundAPlaceAreThoseOfTheReadme() = runTest {
        val places = Json.decodeFromString<List<ExpectedPlace>>(resource("expected.json").readBytes().decodeToString())
        assertEquals(4, places.size)

        places.forEach { place ->
            val asked = mutableListOf<TerrainCell>()
            val grid = TerrainGrid(
                source = { cell ->
                    asked += cell
                    val name = cell.path.replace('/', '_')
                    TerrainCellGrid.parse(GZIPInputStream(resource("$name.gz")).readBytes().decodeToString())
                },
                scope = backgroundScope,
            )

            val heights = assertNotNull(grid.heightsAround(place.latitude, place.longitude), place.cell)

            assertEquals("${place.cell}.json", asked.single().path)
            assertEquals(place.heightsM.size, heights.size)
            place.heightsM.zip(heights).forEachIndexed { index, (expected, height) ->
                assertEquals(expected, height, 0.056, "${place.cell}, point $index")
            }
        }
    }

    private fun resource(name: String) =
        requireNotNull(javaClass.getResourceAsStream("/terrain-grid/$name")) { "No test file $name." }

    @Serializable
    private class ExpectedPlace(
        val cell: String,
        val latitude: Double,
        val longitude: Double,
        val heightsM: List<Double>,
    )
}
