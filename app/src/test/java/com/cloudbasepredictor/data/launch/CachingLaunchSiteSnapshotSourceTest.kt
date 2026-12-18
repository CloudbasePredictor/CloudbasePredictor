package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.security.MessageDigest

class CachingLaunchSiteSnapshotSourceTest {
    @get:Rule
    val cacheFolder = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }
    private val server = FakeSnapshotServer()

    @Test
    fun offlineAfterBrowsing_reusesStoredManifestAndTiles() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")))
        val online = source()
        online.loadTile(online.loadManifest().tiles.single())

        server.offline = true
        val offline = source()
        val manifest = offline.loadManifest()

        assertEquals("v1", manifest.datasetId)
        assertEquals("Beatenberg", offline.loadTile(manifest.tiles.single()).siteNames().single())
    }

    @Test
    fun changedManifest_refetchesOnlyChangedTiles() = runBlocking {
        val berlin = BERLIN to tileJson("Teufelsberg")
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg"), berlin))
        val first = source()
        first.loadManifest().tiles.forEach { first.loadTile(it) }

        server.publish(dataset = "v2", tiles = mapOf(ALPS to tileJson("Niederhorn"), berlin))
        val second = source()
        val manifest = second.loadManifest()
        val alps = second.loadTile(manifest.tiles.first { it.path == ALPS })
        second.loadTile(manifest.tiles.first { it.path == BERLIN })

        assertEquals("\"v1\"", server.lastIfNoneMatch)
        assertEquals("v2", manifest.datasetId)
        assertEquals(listOf("Niederhorn"), alps.siteNames())
        assertEquals(2, server.tileRequests.count { it == ALPS })
        assertEquals(1, server.tileRequests.count { it == BERLIN })
    }

    @Test
    fun tileFromAnotherDataset_servesTheRequestButIsNotStored() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")))
        val manifest = source().loadManifest()
        server.publish(dataset = "v2", tiles = mapOf(ALPS to tileJson("Niederhorn")))

        val first = source().loadTile(manifest.tiles.single())
        source().loadTile(manifest.tiles.single())

        assertEquals(listOf("Niederhorn"), first.siteNames())
        assertEquals(2, server.tileRequests.count { it == ALPS })
    }

    @Test
    fun firstLaunchOffline_usesBundledSnapshot() = runBlocking {
        server.offline = true
        val tile = tileJson("Beatenberg")
        val bundled = mapOf(
            "manifest.json" to manifestJson("bundled", mapOf(ALPS to tile)).encodeToByteArray(),
            ALPS to tile.encodeToByteArray(),
        )
        val source = source(BundledLaunchSiteSnapshot { bundled[it] })

        val manifest = source.loadManifest()

        assertEquals("bundled", manifest.datasetId)
        assertEquals(listOf("Beatenberg"), source.loadTile(manifest.tiles.single()).siteNames())
    }

    private fun source(bundled: BundledLaunchSiteSnapshot = BundledLaunchSiteSnapshot { null }) =
        CachingLaunchSiteSnapshotSource(
            httpClient = createCloudbaseHttpClient(server.engine, json),
            json = json,
            baseUrl = BASE_URL,
            cacheDir = cacheFolder.root,
            bundled = bundled,
        )

    private fun com.cloudbasepredictor.data.remote.ParaglidingEarthFeatureCollection.siteNames() =
        features.mapNotNull { it.properties?.name }

    private class FakeSnapshotServer {
        var offline = false
        var lastIfNoneMatch: String? = null
        val tileRequests = mutableListOf<String>()
        private var dataset = ""
        private var manifest = ""
        private var tiles = emptyMap<String, String>()

        fun publish(dataset: String, tiles: Map<String, String>) {
            this.dataset = dataset
            this.tiles = tiles
            manifest = manifestJson(dataset, tiles)
        }

        val engine = MockEngine { request ->
            if (offline) throw IOException("offline")
            val path = request.url.encodedPath.removePrefix(BASE_PATH)
            if (path == "manifest.json") {
                lastIfNoneMatch = request.headers[HttpHeaders.IfNoneMatch]
                respond(manifest, HttpStatusCode.OK, headersOf(HttpHeaders.ETag, "\"$dataset\""))
            } else {
                tileRequests += path
                tiles[path]?.let { respond(it, HttpStatusCode.OK) } ?: respond("", HttpStatusCode.NotFound)
            }
        }
    }

    private companion object {
        const val BASE_PATH = "/data/launch-sites/"
        const val BASE_URL = "https://snapshot.test$BASE_PATH"
        const val ALPS = "tiles/68/93.json"
        const val BERLIN = "tiles/71/96.json"

        fun tileJson(name: String): String =
            """{"features":[{"id":"$name","geometry":{"coordinates":[7.8,46.7]},""" +
                """"properties":{"pge_site_id":"$name","name":"$name"}}]}"""

        fun manifestJson(dataset: String, tiles: Map<String, String>): String {
            val entries = tiles.entries.joinToString(",") { (path, body) ->
                """{"path":"$path","sha256":"${sha256(body)}","south":46,"west":6,"north":48,"east":8}"""
            }
            return """{"schemaVersion":1,"datasetId":"$dataset","generatedAt":"$dataset","tiles":[$entries]}"""
        }

        fun sha256(body: String): String = MessageDigest.getInstance("SHA-256")
            .digest(body.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
