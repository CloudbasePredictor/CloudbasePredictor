package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.model.LaunchTextTranslation
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebLaunchSiteTranslationsTest {
    private val translationRequests = mutableListOf<Pair<String, String>>()
    private var now = 0L
    private val responses = mutableMapOf<Pair<String, String>, String>()

    @Test
    fun loadsTranslationsForTheMapThroughTheFallbackAddressAndReusesThem() = browserTest {
        val repository = repository()
        val sites = repository.loadLaunchSites(BOUNDS).sites
        val french = sites.single { it.name == "French launch" }
        val english = sites.single { it.name == "English launch" }
        assertTrue(translationRequests.isEmpty())

        responses[PRIMARY to INDEX_PATH] = "Damaged index"
        repeat(2) {
            val catalog = repository.translations("de").first()
            assertEquals(english, catalog.applyTo(english))
            val text = catalog.applyTo(french).texts.single()
            assertEquals("Original", text.text)
            assertEquals(LaunchTextTranslation("From a person", isMachine = false), text.translation)
        }
        assertEquals(listOf(PRIMARY to INDEX_PATH, MIRROR to INDEX_PATH, MIRROR to PART_PATH), translationRequests)
    }

    @Test
    fun refusesAWrongHashAndRetriesAfterFiveMinutesOnTheNextMapLoad() = browserTest {
        val repository = repository()
        val site = repository.loadLaunchSites(BOUNDS).sites.first { it.name == "French launch" }
        val wrongPart = PART.replace("From a person", "Not the published text")
        responses[PRIMARY to PART_PATH] = wrongPart
        responses[MIRROR to PART_PATH] = wrongPart

        assertNull(repository.translations("de").first().applyTo(site).texts.single().translation)
        assertEquals(listOf(PRIMARY to INDEX_PATH, PRIMARY to PART_PATH, MIRROR to PART_PATH), translationRequests)
        val beforeRetry = translationRequests.toList()
        responses.remove(MIRROR to PART_PATH)
        repository.loadLaunchSites(BOUNDS)
        assertNull(repository.translations("de").first().applyTo(site).texts.single().translation)
        assertEquals(beforeRetry, translationRequests)

        now += RECHECK_MILLIS
        repository.loadLaunchSites(BOUNDS)
        val catalog = repository.translations("de").first()
        assertEquals("From a person", catalog.applyTo(site).texts.single().translation?.text)
        assertEquals(listOf(PRIMARY to PART_PATH, MIRROR to PART_PATH), translationRequests.drop(beforeRetry.size))
    }

    // The mirror timeout and browser callbacks must run on the same clock.
    private fun browserTest(block: suspend () -> Unit) = runTest { withContext(Dispatchers.Default) { block() } }

    private suspend fun repository(): StaticLaunchSiteRepository {
        val index = """{"lang":"en","files":[{"source":"pge","path":"pge/sample.json",
            "sha256":"${hash(PART)}"}]}"""
        val manifest = """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-02-01T00:00:00Z",
            "translations":[{"lang":"en","index":{"path":"../translations/en/index.json","sha256":"${hash(index)}"}}],
            "sources":[{"key":"pge"}],"launches":{"tiles":[{"path":"launches/1/1.json","sha256":"${hash(TILE)}",
            "north":2,"south":0,"east":2,"west":0}]}}"""
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            val key = request.url.host to path
            if (path.startsWith("/v2/translations/")) translationRequests += key
            when (path) {
                "/v2/combined/manifest.json" -> respond(manifest)
                "/v2/combined/manifest.json.sig" -> respond(ByteArray(64))
                "/v2/combined/launches/1/1.json" -> respond(TILE)
                INDEX_PATH -> respond(responses[key] ?: index)
                PART_PATH -> respond(responses[key] ?: PART)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val json = Json { ignoreUnknownKeys = true }
        val download = LaunchSiteSnapshotDownload(
            httpClient = createCloudbaseHttpClient(engine, json),
            baseUrls = listOf("https://$PRIMARY/v2/combined/", "https://$MIRROR/v2/combined/"),
            verifier = { _, _, _ -> true },
            sha256 = ::browserLaunchSiteSha256,
        )
        return StaticLaunchSiteRepository(KtorLaunchSiteSnapshotSource(download, json), translationClock = { now })
    }

    private companion object {
        const val RECHECK_MILLIS = 300_000L
        const val PRIMARY = "first.test"
        const val MIRROR = "second.test"
        const val INDEX_PATH = "/v2/translations/en/index.json"
        const val PART_PATH = "/v2/translations/en/pge/sample.json"
        const val TILE = """{"launches":[{"id":"pge:1","name":"French launch","lat":1,"lon":1,
            "texts":{"description":[{"id":"text","lang":"fr","text":"Original"}]}},
            {"id":"pge:2","name":"English launch","lat":1,"lon":1,
            "texts":{"description":[{"id":"text","lang":"en-GB","text":"Already English"}]}}]}"""
        const val PART = """{"lang":"en","translations":{"text":"From a person"},
            "machineTranslations":{"text":"Machine"}}"""
        val BOUNDS = LaunchSiteBounds(north = 2.0, south = 0.0, west = 0.0, east = 2.0)

        suspend fun hash(value: String) = browserLaunchSiteSha256(value.encodeToByteArray())
    }
}
