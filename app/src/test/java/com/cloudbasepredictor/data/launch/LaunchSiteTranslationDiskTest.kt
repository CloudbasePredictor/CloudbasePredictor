package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LaunchSiteTranslationDiskTest {
    @get:Rule val cache = TemporaryFolder()

    private val translationRequests = mutableListOf<String>()
    private var offline = false
    private var partUnavailable = false
    private var part = PART
    private var index = indexFor(PART)
    private var manifest = manifest(index)
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun aFreshInstallHasEnglishOfflineAndAnUnchangedBundleNeedsNoTranslationRequests() = runBlocking {
        offline = true
        assertEquals("Old English", repository(this, BUNDLE).english())
        offline = false
        assertEquals("Old English", repository(this, BUNDLE).english())
        assertEquals(emptyList<String>(), translationRequests)
    }

    @Test
    fun aNewIndexDownloadsOnlyTheChangedFileAndReadsItFromCacheAfterRestart() = runBlocking {
        renew()
        assertEquals("New English", repository(this, BUNDLE).english())
        assertEquals(listOf(INDEX_PATH, PART_PATH), translationRequests)

        offline = true
        assertEquals("New English", repository(this, BUNDLE).english())
        assertEquals(listOf(INDEX_PATH, PART_PATH), translationRequests)
    }

    @Test
    fun aFailedNewIndexOrFileKeepsTheOlderStoredText() = runBlocking {
        assertEquals("Old English", repository(this).english())
        renew()
        repository(this).loadLaunchSites(BOUNDS)
        offline = true
        assertEquals("Old English", repository(this).english())
        offline = false
        partUnavailable = true
        assertEquals("Old English", repository(this).english())
    }

    @Test
    fun removesFilesAndLanguagesThatAreNoLongerUsed() = runBlocking {
        val unused = cache.root.resolve("translations/it/index.json")
        unused.parentFile.mkdirs()
        unused.writeText("{}")
        assertEquals("Old English", repository(this).english())
        assertFalse(unused.exists())
        val folder = cache.root.resolve("translations/en")
        assertTrue(folder.resolve("pge/first.json").isFile)
        index = """{"lang":"en","files":[]}"""
        manifest = manifest(index, "2026-02-02")
        assertEquals(null, repository(this).english())
        assertFalse(folder.resolve("pge/first.json").exists())
        manifest = manifest(null, "2026-02-03")
        assertEquals(null, repository(this).english())
        assertFalse(folder.exists())
    }

    private fun renew() {
        part = PART.replace("Old English", "New English")
        index = indexFor(part)
        manifest = manifest(index, "2026-02-02")
    }

    private suspend fun StaticLaunchSiteRepository.english(): String? {
        val site = loadLaunchSites(BOUNDS).sites.single()
        return translations("de").first().applyTo(site).texts.single().translation?.text
    }

    private fun repository(
        scope: CoroutineScope, assets: Map<String, String> = emptyMap(),
    ): StaticLaunchSiteRepository {
        val engine = MockEngine { request ->
            val path = request.url.encodedPath
            if (path.startsWith("/v2/translations/")) translationRequests += path
            if (offline) respond("", HttpStatusCode.ServiceUnavailable) else when (path) {
                "/v2/combined/manifest.json" -> respond(manifest)
                "/v2/combined/manifest.json.sig" -> respond(ByteArray(64))
                "/v2/combined/launches/1/1.json" -> respond(TILE)
                INDEX_PATH -> respond(index)
                PART_PATH -> if (partUnavailable) respond("", HttpStatusCode.ServiceUnavailable) else respond(part)
                "/v2/translations/en/pge/second.json" -> respond(OTHER)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        val download = LaunchSiteSnapshotDownload(
            createCloudbaseHttpClient(engine, json), listOf("https://first.test/v2/combined/"),
            { _, _, _ -> true }, ::sha256,
        )
        val bundled = BundledLaunchSiteSnapshot { assets[it]?.encodeToByteArray() }
        return StaticLaunchSiteRepository(CachingLaunchSiteSnapshotSource(download, json, cache.root, bundled, scope))
    }

    private companion object {
        const val INDEX_PATH = "/v2/translations/en/index.json"
        const val PART_PATH = "/v2/translations/en/pge/first.json"
        const val TILE = """{"launches":[{"id":"pge:1","name":"Launch","lat":1,"lon":1,
            "texts":{"description":[{"id":"text","lang":"fr","text":"Original"}]}}]}"""
        const val PART = """{"lang":"en","translations":{"text":"Old English"}}"""
        const val OTHER = """{"lang":"en","translations":{"another-id":"Other English"}}"""
        val BOUNDS = LaunchSiteBounds(north = 2.0, south = 0.0, west = 0.0, east = 2.0)
        val BUNDLE = mapOf(
            "manifest.json" to manifest(indexFor(PART)), "launches/1/1.json" to TILE,
            "translations/en/index.json" to indexFor(PART), "translations/en/pge/first.json" to PART,
            "translations/en/pge/second.json" to OTHER,
        )

        fun indexFor(part: String) = """{"lang":"en","files":[
            {"source":"pge","path":"pge/first.json","sha256":"${hash(part)}"},
            {"source":"pge","path":"pge/second.json","sha256":"${hash(OTHER)}"}]}"""

        fun manifest(index: String?, date: String = "2026-02-01"): String {
            val ref = index?.let {
                """[{"lang":"en","index":{"path":"../translations/en/index.json","sha256":"${hash(it)}"}}]"""
            }
            return """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"${date}T00:00:00Z",
                "translations":$ref,"sources":[{"key":"pge"}],"launches":{"tiles":[
                {"path":"launches/1/1.json","sha256":"${hash(TILE)}","north":2,"south":0,"east":2,"west":0}]}}"""
        }

        fun hash(value: String) = sha256(value.encodeToByteArray())
    }
}
