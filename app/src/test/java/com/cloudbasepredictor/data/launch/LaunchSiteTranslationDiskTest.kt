package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.model.LaunchTextTranslation
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LaunchSiteTranslationDiskTest {
    @get:Rule
    val cache = TemporaryFolder()

    private val translationRequests = mutableListOf<String>()
    private var offline = false
    private var areaUnavailable = false
    private var manifest = manifest()
    private var index = INDEX
    private var part = PART
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun downloadsOnlyWhenTheCardOpens_andUsesVerifiedDiskFilesAfterRestartOffline() = runBlocking {
        val online = repository(this)
        val site = online.getLaunchSites(BOUNDS).single()
        assertTrue(translationRequests.isEmpty())
        assertEquals("Original", site.texts.single().text)

        val expected = LaunchTextTranslation("From a person", isMachine = false)
        repeat(2) {
            assertEquals(expected, online.loadTranslatedSite(site, "de").texts.single().englishTranslation)
        }
        assertEquals(listOf(INDEX_PATH, PART_PATH), translationRequests)

        offline = true
        val restarted = repository(this)
        val cached = restarted.getLaunchSites(BOUNDS).single()
        assertEquals(expected, restarted.loadTranslatedSite(cached, "de").texts.single().englishTranslation)
        assertEquals(listOf(INDEX_PATH, PART_PATH), translationRequests)
    }

    @Test
    fun prunesAreaFilesWhenAnOpenedIndexDropsThem_andPrunesTheIndexWhenUnlisted() = runBlocking {
        val first = repository(this)
        first.loadTranslatedSite(first.getLaunchSites(BOUNDS).single(), "de")
        val stored = cache.root.resolve("translations/en/pge/area.json")
        val storedIndex = cache.root.resolve("translations/en/index.json")
        assertTrue(stored.isFile)
        assertTrue(storedIndex.isFile)

        index = """{"lang":"en","files":[]}"""
        manifest = manifest(index = index, date = "2026-02-02")
        val updated = repository(this)
        val site = updated.getLaunchSites(BOUNDS).single()
        assertEquals(site, updated.loadTranslatedSite(site, "de"))
        assertFalse(stored.exists())
        assertTrue(storedIndex.isFile)

        manifest = manifest(index = null, date = "2026-02-03")
        assertEquals(site, repository(this).getLaunchSites(BOUNDS).single())
        assertFalse(storedIndex.exists())
    }

    @Test
    fun aRenewedManifestKeepsOldTranslationsOfflineAndFetchesNewOnesWhenOnline() = runBlocking {
        val first = repository(this)
        val oldSite = first.getLaunchSites(BOUNDS).single()
        assertEquals("From a person", first.loadTranslatedSite(oldSite, "de").texts.single().englishTranslation?.text)
        renewPublication()
        repository(this).getLaunchSites(BOUNDS).single()
        assertEquals(listOf(INDEX_PATH, PART_PATH), translationRequests)

        offline = true
        val restarted = repository(this)
        val site = restarted.getLaunchSites(BOUNDS).single()
        assertEquals("From a person", restarted.loadTranslatedSite(site, "de").texts.single().englishTranslation?.text)
        assertEquals(listOf(INDEX_PATH, PART_PATH, INDEX_PATH, INDEX_PATH), translationRequests)

        offline = false
        val translated = restarted.loadTranslatedSite(site, "de")
        assertEquals("New English text", translated.texts.single().englishTranslation?.text)
    }

    @Test
    fun aNewIndexKeepsOldTranslationsWhenItsAreaFileIsUnavailable() = runBlocking {
        val first = repository(this)
        val oldSite = first.getLaunchSites(BOUNDS).single()
        assertEquals("From a person", first.loadTranslatedSite(oldSite, "de").texts.single().englishTranslation?.text)
        renewPublication()
        val updated = repository(this)
        val site = updated.getLaunchSites(BOUNDS).single()

        areaUnavailable = true
        assertEquals("From a person", updated.loadTranslatedSite(site, "de").texts.single().englishTranslation?.text)
        areaUnavailable = false
        assertEquals("New English text", updated.loadTranslatedSite(site, "de").texts.single().englishTranslation?.text)
    }

    private fun renewPublication() {
        part = PART.replace("From a person", "New English text")
        index = indexFor(part)
        manifest = manifest(index = index, date = "2026-02-02")
    }

    private fun repository(scope: CoroutineScope): StaticLaunchSiteRepository {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (path.startsWith("/v2/translations/")) translationRequests += path
            if (offline) respond("", HttpStatusCode.ServiceUnavailable) else when (path) {
                "/v2/combined/manifest.json" -> respond(manifest)
                "/v2/combined/manifest.json.sig" -> respond(ByteArray(64))
                "/v2/combined/launches/1/1.json" -> respond(TILE)
                INDEX_PATH -> respond(index)
                PART_PATH -> if (areaUnavailable) respond("", HttpStatusCode.ServiceUnavailable) else respond(part)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val download = LaunchSiteSnapshotDownload(
            httpClient = createCloudbaseHttpClient(engine, json),
            baseUrls = listOf("https://first.test/v2/combined/", "https://second.test/v2/combined/"),
            verifier = { _, _, _ -> true },
            sha256 = ::sha256,
        )
        return StaticLaunchSiteRepository(CachingLaunchSiteSnapshotSource(download, json, cache.root, { null }, scope))
    }

    private fun manifest(index: String? = INDEX, date: String = "2026-02-01"): String {
        val ref = index?.let {
            """[{"lang":"en","index":{"path":"../translations/en/index.json","sha256":"${hash(it)}"}}]"""
        }
        return """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"${date}T00:00:00Z",
            "translations":$ref,"sources":[{"key":"pge"}],"launches":{"tiles":[
            {"path":"launches/1/1.json","sha256":"${hash(TILE)}","area":"area",
             "north":2,"south":0,"east":2,"west":0}]}}"""
    }

    private companion object {
        const val INDEX_PATH = "/v2/translations/en/index.json"
        const val PART_PATH = "/v2/translations/en/pge/area.json"
        const val TILE = """{"launches":[{"id":"pge:1","name":"Launch","lat":1,"lon":1,
            "texts":{"description":[{"id":"text","lang":"fr","text":"Original"}]}}]}"""
        const val PART = """{"lang":"en","translations":{"text":"From a person"},
            "machineTranslations":{"text":"Machine"}}"""
        val INDEX = indexFor(PART)

        fun indexFor(part: String) = """{"lang":"en","files":[{"source":"pge","area":"area","path":"pge/area.json",
            "sha256":"${hash(part)}"}]}"""
        val BOUNDS = LaunchSiteBounds(north = 2.0, south = 0.0, west = 0.0, east = 2.0)

        fun hash(value: String) = sha256(value.encodeToByteArray())
    }
}
