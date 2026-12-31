package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotFile
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSection
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
import com.cloudbasepredictor.data.launch.PUBLISHED_LAUNCH_SITES_URLS
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertSame

class KtorLaunchSiteSnapshotSourceTest {
    private lateinit var manifest: String
    private var nowMillis = 0L
    private var manifestFailure = false
    private var tile = TILE
    private var otherNames = OTHER_NAMES
    private var otherNamesFailure: Error? = null
    private val requests = mutableListOf<String>()
    private val engine = MockEngine { request ->
        requests += request.url.encodedPath
        if (request.url.encodedPath.endsWith("/other-names.tsv")) otherNamesFailure?.let { throw it }
        when (request.url.encodedPath) {
            "/v2/manifest.json" -> if (manifestFailure) respond("", HttpStatusCode.ServiceUnavailable) else respond(
                manifest,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
            "/v2/manifest.json.sig" -> respond(ByteArray(ED25519_SIGNATURE_BYTES))
            "/v2/launches/1/1.json" -> respond(tile)
            "/v2/launches/names.tsv", "/v2/launches/other-names.tsv" -> respond(
                if ("other" in request.url.encodedPath) otherNames else NAMES,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "text/tab-separated-values"),
            )
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val source = KtorLaunchSiteSnapshotSource(
        download = LaunchSiteSnapshotDownload(
            httpClient = createCloudbaseHttpClient(engine, json),
            baseUrls = listOf("https://site.test/v2"),
            verifier = { _, _, _ -> true },
            sha256 = ::browserLaunchSiteSha256,
            nowMillis = { nowMillis },
        ),
        json = json,
    )

    @Test
    fun theNameIndexIsFetchedOnlyWhenAsked() = runTest {
        manifest = manifestJson()
        val repository = StaticLaunchSiteRepository(source)
        assertEquals(emptyList(), requests, "nothing is fetched before a search")

        val index = repository.getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name }, "UTF-8 text")
        assertEquals(
            listOf(
                "/v2/manifest.json", "/v2/manifest.json.sig", "/v2/launches/names.tsv", "/v2/launches/other-names.tsv",
            ),
            requests,
        )
    }

    @Test
    fun aBrokenOtherNamesFileDoesNotHideThePrimaryNames() = runTest {
        manifest = manifestJson()
        otherNames = "Not an index"
        val index = StaticLaunchSiteRepository(source).getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name })
    }

    @Test
    fun aFailedBrowserFetchOfOtherNamesLeavesThePrimaryNames() = runTest {
        manifest = manifestJson()
        otherNamesFailure = Error("Fail to fetch")
        val index = StaticLaunchSiteRepository(source).getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name })
    }

    @Test
    fun aPathOutsideTheSnapshotIsRefused() = runTest {
        assertFailsWith<IllegalArgumentException> {
            source.loadNameIndex(
                LaunchSiteSnapshotManifest(
                    launches = LaunchSiteSnapshotSection(names = LaunchSiteSnapshotFile(path = "../secrets.tsv")),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> { source.loadTile(LaunchSiteSnapshotTile(path = "../1/1.json")) }
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aManifestOfAnotherFormatIsRefused() = runTest {
        manifest = manifestJson()
        manifest = manifest.replace("\"schemaVersion\":2", "\"schemaVersion\":1")

        assertFailsWith<IllegalArgumentException> { source.loadManifest() }
    }

    @Test
    fun aChangedTileIsNotShownAndTheNextViewportChecksForTheNewManifest() = runTest {
        manifest = manifestJson()
        val repository = StaticLaunchSiteRepository(source)
        val bounds = LaunchSiteBounds(north = 48.0, south = 46.0, west = 8.0, east = 10.0)
        tile = TILE.replace("Säntis", "Alp")

        val first = repository.loadLaunchSites(bounds)
        assertFalse(first.isComplete)
        assertEquals(emptyList(), first.sites)

        nowMillis += REFRESH_MILLIS
        manifest = manifestJson(tile = tile, date = "2026-12-30")
        val second = repository.loadLaunchSites(bounds)
        assertTrue(second.isComplete)
        assertEquals(listOf("Alp"), second.sites.map { it.name })
        assertEquals(2, requests.count { it == "/v2/manifest.json" })
    }

    @Test
    fun aFalseWebCryptoSignatureIsNotTreatedAsUnsupported() = runTest {
        val result = verifyBrowserEd25519("manifest".encodeToByteArray(), ByteArray(ED25519_SIGNATURE_BYTES))
        assertEquals(BrowserEd25519Result.INVALID, result)
    }

    @Test
    fun aFailedRefreshAndAnUnchangedManifestKeepTheVerifiedInstance() = runTest {
        manifest = manifestJson()
        val previous = source.loadManifest()
        tile = TILE.replace("Säntis", "Alp")
        assertFailsWith<IllegalArgumentException> { source.loadTile(previous.launches.tiles.single()) }

        nowMillis += REFRESH_MILLIS
        manifestFailure = true
        assertSame(previous, source.loadManifest())

        nowMillis += REFRESH_MILLIS
        manifestFailure = false
        val requestsBefore = requests.size
        assertSame(previous, source.loadManifest())
        assertEquals(listOf("/v2/manifest.json", "/v2/manifest.json.sig"), requests.drop(requestsBefore))
    }

    @Test
    fun nativeWebCryptoVerifiesThePublishersIndexAndRejectsOneChangedByte() = runTest {
        val index = Base64.decode(SIGNED_INDEX)
        val signature = Base64.decode(INDEX_SIGNATURE)
        assertEquals(BrowserEd25519Result.VALID, verifyBrowserEd25519(index, signature))
        index[0] = (index[0].toInt() xor 1).toByte()
        assertEquals(BrowserEd25519Result.INVALID, verifyBrowserEd25519(index, signature))
    }

    @Test
    fun unsignedCompatibilityRequiresThePrimaryAddressAndItsOwnOrigin() {
        val (primary, mirror) = PUBLISHED_LAUNCH_SITES_URLS
        val primaryOrigin = "https://cloudbasepredictor.github.io"
        val otherOrigin = "https://openlaunches.org"
        assertTrue(allowsUnsignedLaunchSiteManifest(primary, primaryOrigin))
        assertFalse(allowsUnsignedLaunchSiteManifest(primary, otherOrigin))
        assertFalse(allowsUnsignedLaunchSiteManifest(mirror, primaryOrigin))
        assertFalse(allowsUnsignedLaunchSiteManifest(mirror, otherOrigin))
    }

    private suspend fun manifestJson(tile: String = TILE, date: String = "2026-12-29"): String {
        val namesHash = browserLaunchSiteSha256(NAMES.encodeToByteArray())
        val otherHash = browserLaunchSiteSha256(OTHER_NAMES.encodeToByteArray())
        val tileHash = browserLaunchSiteSha256(tile.encodeToByteArray())
        return """
            {"schemaVersion":2,"set":"combined-by-sa","generatedAt":"${date}T00:00:00.000Z",
             "launches":{"names":{"path":"launches/names.tsv","sha256":"$namesHash"},
                         "otherNames":{"path":"launches/other-names.tsv","sha256":"$otherHash"},
                         "tiles":[{"path":"launches/1/1.json","sha256":"$tileHash",
                                   "south":46,"west":8,"north":48,"east":10}]}}
        """.trimIndent()
    }

    private companion object {
        const val REFRESH_MILLIS = 300_000L
        const val ED25519_SIGNATURE_BYTES = 64
        const val TILE = """{"launches":[{"id":"pge:5","name":"Säntis","lat":47.25,"lon":9.34}]}"""
        const val OTHER_NAMES = "id\tname\n5\tAlp\n"
        val NAMES = "#${LaunchSiteNameIndex.FORMAT}\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
            "5\t47.25\t9.34\tch\tSäntis\n"
    }
}
