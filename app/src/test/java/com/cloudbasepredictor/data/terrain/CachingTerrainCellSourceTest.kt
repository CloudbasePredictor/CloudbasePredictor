package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CachingTerrainCellSourceTest {
    @get:Rule
    val cacheFolder = TemporaryFolder()

    private val requests = mutableListOf<String>()
    private var status = HttpStatusCode.OK
    private var body = FILE

    @Test
    fun aKeptFileIsUsedWithoutARequestAlsoAfterARestart() = runBlocking {
        source().load(ALPS)
        status = HttpStatusCode.BadGateway

        assertEquals(100.0, requireNotNull(source().load(ALPS).heightM(0.5, 0.5)), 0.0)

        assertEquals(listOf("/terrain-grid/v1/46/7.json"), requests)
        assertEquals(FILE, File(cacheFolder.root, "46/7.json").readText())
    }

    @Test
    fun failuresAndBrokenAnswersAreNotKept() = runBlocking {
        status = HttpStatusCode.NotFound
        assertThrows(RemoteApiException::class.java) { runBlocking { source().load(ALPS) } }
        status = HttpStatusCode.OK
        body = "<html>"
        assertThrows(IllegalArgumentException::class.java) { runBlocking { source().load(ALPS) } }
        assertEquals(emptyList<File>(), keptFiles())

        body = FILE
        source().load(ALPS)
        assertEquals(3, requests.size)
    }

    @Test
    fun anUnreadableKeptFileIsLoadedAgain() = runBlocking {
        source().load(ALPS)
        File(cacheFolder.root, "46/7.json").writeText(FILE.dropLast(10))

        source().load(ALPS)

        assertEquals(2, requests.size)
        assertEquals(FILE, File(cacheFolder.root, "46/7.json").readText())
    }

    @Test
    fun aFullStoreDropsTheFilesUsedLongestAgo() = runBlocking {
        val source = source(maxBytes = 2L * FILE.length)
        val cells = List(3) { TerrainCell(46, 5 + it) }
        source.load(cells[0])
        source.load(cells[1])
        File(cacheFolder.root, cells[0].path).setLastModified(1_000)
        File(cacheFolder.root, cells[1].path).setLastModified(2_000)
        // Used again, so the other one is older now.
        source.load(cells[0])

        source.load(cells[2])

        assertEquals(setOf("5.json", "7.json"), keptFiles().map(File::getName).toSet())
    }

    @Test
    fun withoutRoomOnTheDeviceTheAnswerIsStillUsed() = runBlocking {
        // A file where the folder should be: nothing can be written below it.
        val blocked = cacheFolder.newFile("blocked")

        assertEquals(100.0, requireNotNull(source(directory = blocked).load(ALPS).heightM(0.5, 0.5)), 0.0)
    }

    private fun keptFiles() = cacheFolder.root.walk().filter(File::isFile).toList()

    private fun source(maxBytes: Long = CachingTerrainCellSource.MAX_BYTES, directory: File = cacheFolder.root) =
        CachingTerrainCellSource(
            published = KtorTerrainCellSource(
                createCloudbaseHttpClient(
                    MockEngine { request ->
                        requests += request.url.encodedPath
                        respond(body, status)
                    },
                    Json,
                ),
            ),
            directory = directory,
            maxBytes = maxBytes,
        )

    private companion object {
        val ALPS = TerrainCell(46, 7)

        /** Four heights of 100 m. */
        const val FILE = """{"south":0,"west":0,"rowsPerDegree":1,"columnsPerDegree":1,"rows":2,"columns":2,""" +
            """"stepM":10,"heights":"YOOO"}"""
    }
}
