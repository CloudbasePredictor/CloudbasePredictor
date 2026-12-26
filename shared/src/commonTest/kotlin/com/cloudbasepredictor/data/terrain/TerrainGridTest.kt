package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class TerrainGridTest {
    private val requests = mutableListOf<String>()
    private val requestsLock = Mutex()
    private var answer: MockRequestHandler = { respond(cellFile(46, 7)) }

    @Test
    fun samplePointsAreThePlaceAndThreeRingsClockwiseFromNorth() {
        val points = terrainSamplePoints(latitude = 60.0, longitude = 10.0)

        assertEquals(25, points.size)
        assertEquals(60.0, points.first().latitude)
        assertEquals(60.0 + 2 / 111.195, points[1].latitude, 1e-9)
        assertEquals(10.0, points[1].longitude, 1e-9)
        // At 60 degrees north a degree of longitude is half as long.
        assertEquals(10.0 + 2 * 5 / 111.195, points[9 + 2].longitude, 1e-9)
        assertEquals(60.0 - 10 / 111.195, points[17 + 4].latitude, 1e-9)
    }

    @Test
    fun aPlaceBelongsToTheCellOfItsSouthWestCorner() {
        assertEquals(TerrainCell(46, 11), TerrainCell.at(46.99, 11.0))
        assertEquals(TerrainCell(-17, -180), TerrainCell.at(-16.85, 180.0))
        assertEquals(TerrainCell(-17, 179), TerrainCell.at(-16.85, 179.99))
        assertEquals(TerrainCell(-17, 179), TerrainCell.at(-16.85, -180.01))
        assertEquals(TerrainCell(-1, -1), TerrainCell.at(-0.01, -0.01))
        assertEquals(TerrainCell(0, 0), TerrainCell.at(0.0, 0.0))
        assertEquals(TerrainCell(-90, -180), TerrainCell.at(-90.0, -180.00000000000003))
        listOf(90.0 to 0.0, 91.0 to 0.0, Double.NaN to 0.0, 0.0 to Double.NaN).forEach { (latitude, longitude) ->
            assertNull(TerrainCell.at(latitude, longitude))
            assertEquals(TerrainCoverage.UNKNOWN, terrainCoverage(latitude, longitude))
        }
    }

    @Test
    fun theIndexTellsFilesFlatLandAndUnknownCells() {
        assertEquals(TerrainCoverage.FILE, terrainCoverage(47.66, 11.52))
        assertEquals(TerrainCoverage.FLAT, terrainCoverage(52.4, 13.1))
        assertEquals(TerrainCoverage.FLAT, terrainCoverage(0.5, 0.5))
        assertEquals(TerrainCoverage.UNKNOWN, terrainCoverage(84.0, 20.0))
        assertEquals(TerrainCoverage.UNKNOWN, terrainCoverage(-60.1, 20.0))
    }

    @Test
    fun largeChangesTakeThreeCharacters() {
        // 0, 130 (the change that would be a backslash), 5000 above, back to 0; the row above is 10 higher.
        val heights = "O${long(13)}${long(487)}${long(-500)}PPPP"
        val grid = TerrainCellGrid.parse(file(rows = 2, columns = 4, heights = heights))

        assertEquals(listOf(0.0, 130.0, 5_000.0, 0.0), List(4) { grid.heightM(0.0, it.toDouble()) })
        assertEquals(listOf(10.0, 140.0, 5_010.0, 10.0), List(4) { grid.heightM(1.0, it.toDouble()) })
        assertEquals((0.0 + 130.0 + 10.0 + 140.0) / 4, grid.heightM(0.5, 0.5))
        assertNull(grid.heightM(1.01, 0.5))
        assertNull(grid.heightM(0.5, -0.01))
    }

    @Test
    fun aBrokenFileIsRefused() {
        val broken = listOf(
            "<html>",
            "{}",
            file(rows = 2, columns = 2, heights = "OOO"),
            file(rows = 2, columns = 2, heights = "OOOOO"),
            file(rows = 2, columns = 2, heights = "OOO~#"),
            file(rows = 1, columns = 4, heights = "OOOO"),
            file(rows = 50_000, columns = 50_000, heights = "OOOO"),
            file(rows = -2, columns = -2, heights = "OOOO"),
        )
        broken.forEach { text -> assertFailsWith<IllegalArgumentException>(text) { TerrainCellGrid.parse(text) } }
    }

    @Test
    fun placesInOneCellShareOneRequestAlsoAtTheSameTime() = runTest {
        val gate = CompletableDeferred<Unit>()
        answer = {
            gate.await()
            respond(cellFile(46, 7))
        }
        val grid = grid()

        val first = async { grid.heightsAround(46.5, 7.5) }
        val second = async { grid.heightsAround(46.6, 7.6) }
        runCurrent()
        gate.complete(Unit)

        assertEquals(25, assertNotNull(first.await()).size)
        assertNotNull(second.await())
        assertNotNull(grid.heightsAround(46.7, 7.7))
        assertEquals(listOf("/terrain-grid/v1/46/7.json"), requests)
    }

    @Test
    fun aFailureGivesNoHeightsAndTheNextCallAsksAgain() = runTest {
        val failures = listOf<MockRequestHandler>(
            { respond("Not found", HttpStatusCode.NotFound) },
            { respond("Slow down", HttpStatusCode.TooManyRequests) },
            { respond("", HttpStatusCode.BadGateway) },
            { respond("""{"south":46,"west":""") },
            { throw IllegalStateException("offline") },
        )
        val grid = grid()

        failures.forEach { failure ->
            requests.clear()
            answer = failure
            assertNull(grid.heightsAround(46.5, 7.5))
            assertEquals(1, requests.size)
        }

        answer = { respond(cellFile(46, 7)) }
        assertNotNull(grid.heightsAround(46.5, 7.5))
    }

    @Test
    fun flatAndUnknownCellsAreNeverAskedFor() = runTest {
        val grid = grid()

        assertNull(grid.heightsAround(52.4, 13.1))
        assertNull(grid.heightsAround(-70.0, 0.0))

        assertEquals(emptyList(), requests)
    }

    @Test
    fun theCellUsedLongestAgoLeavesTheMemory() = runTest {
        answer = { request -> respond(cellFileFor(request)) }
        val grid = grid()
        val wests = (5..5 + TerrainGrid.MAX_CELLS).toList()

        wests.dropLast(1).forEach { assertNotNull(grid.heightsAround(46.5, it + 0.5)) }
        // The first one is used again, so the second one goes when one more comes.
        grid.heightsAround(46.5, wests[0] + 0.5)
        grid.heightsAround(46.5, wests.last() + 0.5)
        requests.clear()
        grid.heightsAround(46.5, wests[0] + 0.5)
        assertEquals(emptyList(), requests)
        grid.heightsAround(46.5, wests[1] + 0.5)
        assertEquals(1, requests.size)
    }

    @Test
    fun afterManyRequestsAtOnceOnlyTheLastCellsStayInMemory() = runTest {
        val gate = CompletableDeferred<Unit>()
        answer = { request ->
            gate.await()
            respond(cellFileFor(request))
        }
        val grid = grid()
        // Twelve cells in a row with a file.
        val wests = (5..16).toList()

        val asked = wests.map { async { grid.heightsAround(46.5, it + 0.5) } }
        runCurrent()
        gate.complete(Unit)
        asked.forEach { assertNotNull(it.await()) }

        assertEquals(wests.size, requests.size)
        assertEquals(TerrainGrid.MAX_CELLS, grid.cellsInMemory)
    }

    private fun TestScope.grid(): TerrainGrid {
        val engine = MockEngine { request ->
            // The engine answers on several threads at once.
            requestsLock.withLock { requests += request.url.encodedPath }
            answer(request)
        }
        val client = createCloudbaseHttpClient(engine, Json { ignoreUnknownKeys = true })
        return TerrainGrid(KtorTerrainCellSource(client), backgroundScope)
    }

    private fun cellFileFor(request: HttpRequestData): String {
        val (south, west) = request.url.encodedPath.removeSuffix(".json").split("/").takeLast(2).map(String::toInt)
        return cellFile(south, west)
    }

    /** A cell at 100 m with its margin, on a coarse grid. */
    private fun cellFile(south: Int, west: Int) =
        file(rows = 15, columns = 15, heights = "Y" + "O".repeat(224), south - 0.2, west - 0.2, perDegree = 10)

    private fun file(
        rows: Int,
        columns: Int,
        heights: String,
        south: Double = 0.0,
        west: Double = 0.0,
        perDegree: Int = 1,
    ) = """{"south":$south,"west":$west,"rowsPerDegree":$perDegree,"columnsPerDegree":$perDegree,""" +
        """"rows":$rows,"columns":$columns,"stepM":10,"heights":"$heights"}"""

    private fun long(change: Int): String =
        "~" + (35 + (change + 2000) / 55).toChar() + (35 + (change + 2000) % 55).toChar()
}
