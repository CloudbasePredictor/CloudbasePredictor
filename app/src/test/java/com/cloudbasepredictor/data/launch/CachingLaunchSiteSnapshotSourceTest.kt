package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.data.search.DefaultPlaceSearch
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

class CachingLaunchSiteSnapshotSourceTest {
    @get:Rule
    val cacheFolder = TemporaryFolder()

    private val retiredCache by lazy { cacheFolder.newFolder("format-1") }
    private val json = Json { ignoreUnknownKeys = true }
    private val server = FakeSnapshotServer()
    private var nowMillis = 0L
    private val refreshJob = SupervisorJob()
    private val refreshScope = CoroutineScope(refreshJob + Dispatchers.IO)

    @Test
    fun offlineAfterBrowsing_reusesStoredManifestAndTiles() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")))
        val online = source()
        online.loadTile(online.loadManifest().launches.tiles.single())

        server.offline = true
        val offline = source()
        val manifest = offline.loadManifest()

        assertEquals("v1", manifest.launches.datasetId)
        assertEquals("Beatenberg", offline.loadTile(manifest.launches.tiles.single()).siteNames().single())
    }

    @Test
    fun changedManifest_refetchesOnlyChangedTiles() = runBlocking {
        val berlin = BERLIN to tileJson("Teufelsberg")
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg"), berlin))
        val first = source()
        first.loadManifest().launches.tiles.forEach { first.loadTile(it) }

        server.publish(dataset = "v2", tiles = mapOf(ALPS to tileJson("Niederhorn"), berlin))
        val second = source()
        val manifest = second.loadManifest()
        val alps = second.loadTile(manifest.launches.tiles.first { it.path == ALPS })
        second.loadTile(manifest.launches.tiles.first { it.path == BERLIN })

        assertEquals("\"v1\"", server.lastIfNoneMatch)
        assertEquals("v2", manifest.launches.datasetId)
        assertEquals(listOf("Niederhorn"), alps.siteNames())
        assertEquals(2, server.tileRequests.count { it == ALPS })
        assertEquals(1, server.tileRequests.count { it == BERLIN })
    }

    @Test
    fun unchangedTile_isNotDownloadedAgain() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"), BERLIN to tileJson("Teufelsberg"))
        server.publish(dataset = "v2", tiles = tiles)
        // The APK holds one of the two tiles, with an older manifest.
        val bundled = bundledSnapshot("v1", mapOf(ALPS to tileJson("Beatenberg")), namesTsv("Beatenberg"))

        repeat(2) { source(bundled).run { loadManifest().launches.tiles.forEach { loadTile(it) } } }

        assertEquals(listOf(BERLIN), server.tileRequests)
        assertEquals("one manifest for each start", 2, server.manifestRequests)
    }

    @Test
    fun aManifestOfAnotherFormatOrWithoutTiles_leavesTheLocalCopyInUse() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")))
        source().loadManifest()

        server.publish(dataset = "v2", tiles = emptyMap())
        assertEquals("v1", source().loadManifest().launches.datasetId)
        server.publish(dataset = "v3", tiles = mapOf(ALPS to tileJson("Niederhorn")), schemaVersion = 3)
        assertEquals("v1", source().loadManifest().launches.datasetId)
        val bundled = bundledSnapshot("v2", mapOf(ALPS to tileJson("Bundled")), namesTsv("Bundled"))
        val manifest = source(bundled).loadManifest()
        assertEquals("the newer local copy", "v2", manifest.launches.datasetId)
    }

    @Test
    fun theCacheOfTheEarlierFormat_isDeletedAndNothingElse() = runBlocking {
        File(retiredCache, "tiles/68").mkdirs()
        File(retiredCache, "tiles/68/93.json").writeText("{}")
        val other = cacheFolder.newFile("other.txt")
        server.publish(dataset = "v2", tiles = mapOf(ALPS to tileJson("Beatenberg")))

        source().loadManifest()

        assertFalse(retiredCache.exists())
        assertTrue(other.exists())
    }

    @Test
    fun tilesFromAnotherPublicationAreRefusedAndTheNextViewportRefreshesTheManifest() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg"), BERLIN to tileJson("Teufelsberg")))
        val repository = StaticLaunchSiteRepository(source(mirrored = true))
        server.beforeFile = { path ->
            if (path == ALPS) server.bodies[ALPS] = tileJson("Niederhorn")
        }

        val first = repository.loadLaunchSites(ALPS_BOUNDS)
        assertFalse(first.isComplete)
        assertEquals(listOf("Teufelsberg"), first.sites.map { it.name })
        assertEquals(1, server.manifestRequests)
        assertEquals(2, server.tileRequests.count { it == ALPS })
        assertFalse(File(cacheFolder.root, ALPS).exists())

        assertFalse(repository.loadLaunchSites(ALPS_BOUNDS).isComplete)
        assertEquals(1, server.manifestRequests)
        assertEquals(2, server.tileRequests.count { it == ALPS })

        nowMillis += REFRESH_MILLIS
        server.beforeFile = {}
        server.bodies.clear()
        server.publish("v2", mapOf(ALPS to tileJson("Niederhorn"), BERLIN to tileJson("New Berlin")))
        val second = repository.loadLaunchSites(ALPS_BOUNDS)

        assertTrue(second.isComplete)
        assertEquals(listOf("New Berlin", "Niederhorn"), second.sites.map { it.name })
        assertEquals(2, server.manifestRequests)
    }

    @Test
    fun aMismatchAfterStartingOfflineRefreshesTheLocalManifest() = runBlocking {
        val oldManifest = manifestJson("v1", mapOf(ALPS to tileJson("Beatenberg"))).encodeToByteArray()
        val bundled = BundledLaunchSiteSnapshot { path -> oldManifest.takeIf { path == "manifest.json" } }
        server.offline = true
        val repository = StaticLaunchSiteRepository(source(bundled, mirrored = true))
        assertFalse(repository.loadLaunchSites(ALPS_BOUNDS).isComplete)

        server.offline = false
        server.publish("v2", mapOf(ALPS to tileJson("Niederhorn")))
        assertFalse(repository.loadLaunchSites(ALPS_BOUNDS).isComplete)

        nowMillis += REFRESH_MILLIS
        assertEquals(listOf("Niederhorn"), repository.loadLaunchSites(ALPS_BOUNDS).sites.map { it.name })
    }

    @Test
    fun wrongTilesOnBothAddressesLeaveTheStoredTileInUse() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg")))
        source().run { loadTile(loadManifest().launches.tiles.single()) }
        server.publish("v2", mapOf(ALPS to tileJson("Niederhorn")))
        server.bodies[ALPS] = tileJson("Unverified")
        val source = source(mirrored = true)

        assertEquals(listOf("Beatenberg"), source.loadTile(source.loadManifest().launches.tiles.single()).siteNames())
        assertEquals(
            listOf(FIRST_HOST to ALPS, FIRST_HOST to ALPS, SECOND_HOST to ALPS),
            server.requests.filter { it.second == ALPS },
        )
        assertEquals(tileJson("Beatenberg"), File(cacheFolder.root, ALPS).readText())
    }

    @Test
    fun aWrongTileOnTheFirstAddressUsesTheSecondAndPrefersItForTheNextTile() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg"), BERLIN to tileJson("Teufelsberg")))
        server.firstBodies[ALPS] = tileJson("Unverified")
        val source = source(mirrored = true)
        val manifest = source.loadManifest()

        assertEquals(listOf("Beatenberg"), source.loadTile(manifest.launches.tiles.first()).siteNames())
        source.loadTile(manifest.launches.tiles.last())

        assertEquals(
            listOf(FIRST_HOST to ALPS, SECOND_HOST to ALPS, SECOND_HOST to BERLIN),
            server.requests.filter { it.second in listOf(ALPS, BERLIN) },
        )
        assertEquals(1, server.manifestRequests)
    }

    @Test
    fun aDeadFirstHostDoesNotGetAskedForEveryFile() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg")))
        server.firstOffline = true
        val source = source(mirrored = true)

        assertEquals(listOf("Beatenberg"), source.loadTile(source.loadManifest().launches.tiles.single()).siteNames())
        assertEquals(
            listOf(FIRST_HOST to "manifest.json", SECOND_HOST to "manifest.json",
                SECOND_HOST to "manifest.json.sig", SECOND_HOST to ALPS),
            server.requests,
        )
    }

    @Test
    fun aMissingOrChangedManifestSignatureTriesTheOtherAddress() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg")))
        server.firstMissingSignature = true
        assertEquals("v1", source(mirrored = true).loadManifest().launches.datasetId)
        server.firstMissingSignature = false
        server.firstBodies["manifest.json"] = server.firstManifest + "\n"
        assertEquals("v1", source(mirrored = true).loadManifest().launches.datasetId)
        assertEquals(2, server.requests.count { it == SECOND_HOST to "manifest.json.sig" })
    }

    @Test
    fun aNotModifiedResponseUsesOnlyValidatorsForItsOwnAddressAndNeedsNoSignature() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg")))
        source(mirrored = true).loadManifest()

        server.firstOffline = true
        source(mirrored = true).loadManifest()
        assertEquals(null to null, server.validators[SECOND_HOST])

        server.firstOffline = false
        server.answerNotModified = true
        server.requests.clear()
        val manifest = source(mirrored = true).loadManifest()

        assertEquals("v1", manifest.launches.datasetId)
        assertEquals(null to null, server.validators[FIRST_HOST])
        // The first host's 200 replaced the second host's validators without sending them there.
        assertEquals(listOf(FIRST_HOST to "manifest.json", FIRST_HOST to "manifest.json.sig"), server.requests)
        server.requests.clear()
        source(mirrored = true).loadManifest()
        assertEquals(listOf(FIRST_HOST to "manifest.json"), server.requests)
        assertEquals("\"v1\"" to LAST_MODIFIED, server.validators[FIRST_HOST])
    }

    @Test
    fun olderAndWrongSetManifestsLeaveTheNewestLocalCopyInUse() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        server.publish("v2", tiles)
        source().loadManifest()

        server.publish("v1", tiles)
        assertEquals("v2", source(mirrored = true).loadManifest().launches.datasetId)
        val bundled = bundledSnapshot("v3", tiles, namesTsv("Bundled"))
        server.publish("v4", tiles, set = "another-set")
        assertEquals("v3", source(bundled, mirrored = true).loadManifest().launches.datasetId)

        server.publish("v2", tiles)
        server.answerNotModified = true
        assertEquals("v3", source(bundled, mirrored = true).loadManifest().launches.datasetId)
    }

    @Test
    fun namesAndOtherNamesMustBothMatchTheManifest() = runBlocking {
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg")), names = namesTsv("Beatenberg"))
        server.firstBodies[NAMES] = namesTsv("Wrong main")
        server.firstBodies[OTHER_NAMES] = otherNamesTsv(namesTsv("Wrong alias"))
        val source = source(mirrored = true)

        assertEquals(listOf("Beatenberg"), source.loadNameIndex(source.loadManifest())?.siteNames())
        assertEquals(otherNamesTsv(namesTsv("Beatenberg")), File(cacheFolder.root, "other-names.tsv").readText())
        assertEquals(
            listOf(FIRST_HOST to NAMES, SECOND_HOST to NAMES, SECOND_HOST to OTHER_NAMES),
            server.requests.filter { it.second.endsWith(".tsv") },
        )
    }

    @Test
    fun aWrongOtherNamesFileTriesTheSecondAddress() = runBlocking {
        val names = namesTsv("Beatenberg")
        server.publish("v1", mapOf(ALPS to tileJson("Beatenberg")), names = names)
        server.firstBodies[OTHER_NAMES] = "id\tname\nBeatenberg\tUnverified\n"
        val source = source(mirrored = true)

        source.loadNameIndex(source.loadManifest())

        assertEquals(otherNamesTsv(names), File(cacheFolder.root, "other-names.tsv").readText())
        assertEquals(
            listOf(FIRST_HOST to OTHER_NAMES, SECOND_HOST to OTHER_NAMES),
            server.requests.filter { it.second == OTHER_NAMES },
        )
    }

    @Test
    fun aTileWithoutLaunchesUsesTheBundledCopy() = runBlocking {
        server.publish(dataset = "v2", tiles = mapOf(ALPS to """{"error":"unavailable"}"""))
        val bundled = bundledSnapshot("v1", mapOf(ALPS to tileJson("Beatenberg")), namesTsv("Beatenberg"))
        val source = source(bundled)

        assertEquals(listOf("Beatenberg"), source.loadTile(source.loadManifest().launches.tiles.single()).siteNames())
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

        assertEquals("bundled", manifest.launches.datasetId)
        assertEquals(listOf("Beatenberg"), source.loadTile(manifest.launches.tiles.single()).siteNames())
    }

    @Test
    fun firstStartWithoutABundledSnapshot_loadsFromTheNetwork() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")), names = namesTsv("Beatenberg"))
        val repository = StaticLaunchSiteRepository(source())

        assertEquals(listOf("Beatenberg"), repository.getLaunchSitesOrFail(ALPS_BOUNDS).map { it.name })
        assertEquals(listOf("Beatenberg"), repository.getNameIndex()?.siteNames())
    }

    @Test
    fun firstStartOfflineWithoutABundledSnapshot_hasNoSitesUntilTheNetworkIsBack() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")), names = namesTsv("Beatenberg"))
        server.offline = true
        val repository = StaticLaunchSiteRepository(source())

        assertEquals(emptyList<Any>(), repository.getLaunchSites(ALPS_BOUNDS))
        val failure = runCatching { repository.getLaunchSitesOrFail(ALPS_BOUNDS) }.exceptionOrNull()
        assertTrue("$failure", failure is LaunchSitesUnavailableException)
        assertEquals(null, repository.getNameIndex())

        server.offline = false
        assertEquals(listOf("Beatenberg"), repository.getLaunchSitesOrFail(ALPS_BOUNDS).map { it.name })
        assertEquals(listOf("Beatenberg"), repository.getNameIndex()?.siteNames())
    }

    @Test
    fun nameIndex_bundledCopyWithThePublishedHashIsUsedWithoutDownload() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        server.publish(dataset = "v1", tiles = tiles, names = namesTsv("Beatenberg"))
        val source = source(bundledSnapshot("v1", tiles, namesTsv("Beatenberg")))

        val index = source.loadNameIndex(source.loadManifest())
        awaitRefresh()

        assertEquals(listOf("Beatenberg"), index?.siteNames())
        assertEquals(0, server.tileRequests.count { it == NAMES })
    }

    @Test
    fun nameIndex_aNewerPublishedIndexAnswersLocallyAtOnceAndIsStoredForTheNextLoad() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        val bundled = bundledSnapshot("v0", tiles, namesTsv("Old name"))
        server.publish(dataset = "v1", tiles = tiles, names = namesTsv("Beatenberg"))
        server.holdNames = CompletableDeferred()
        val online = source(bundled)

        // The download is held, yet the bundled index answers.
        val first = online.loadLocalNameIndex()
        assertEquals(listOf("Old name"), first?.siteNames())
        checkNotNull(server.holdNames).complete(Unit)
        awaitRefresh()

        server.offline = true
        val next = source(bundled).loadLocalNameIndex()

        assertEquals("the stored copy is newer than the bundled one", listOf("Beatenberg"), next?.siteNames())
        assertEquals(otherNamesTsv(namesTsv("Beatenberg")), File(cacheFolder.root, "other-names.tsv").readText())
        assertEquals(1, server.tileRequests.count { it == NAMES })
    }

    @Test
    fun nameIndex_matchingStoredFilesKeepTheNewerManifestDateWithoutDownloadingAgain() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        val names = namesTsv("Beatenberg")
        server.publish("v1", tiles, names)
        source().run { loadNameIndex(loadManifest()) }
        server.publish("v2", tiles, names)

        assertEquals(listOf("Beatenberg"), source().loadLocalNameIndex()?.siteNames())
        awaitRefresh()

        assertEquals(publishedAt("v2"), File(cacheFolder.root, NAMES_DATE).readText())
        assertEquals(1, server.tileRequests.count { it == NAMES })
        assertEquals(1, server.tileRequests.count { it == OTHER_NAMES })
    }

    @Test
    fun nameIndex_aBrokenOtherNamesFileLeavesThePrimaryIndexUsable() = runBlocking {
        server.publish(dataset = "v1", tiles = mapOf(ALPS to tileJson("Beatenberg")), names = namesTsv("Beatenberg"))
        server.otherNamesBody = "Not an index"
        val repository = StaticLaunchSiteRepository(source())

        val search = DefaultPlaceSearch(
            favorites = { emptyList() },
            launchSiteNames = repository::getNameIndex,
            towns = { _, _ -> error("Town search is disabled") },
            townsEnabled = { false },
            loadScope = this,
        )
        for (query in listOf("Beaten", "Beatenberg")) {
            val result = search.results(flowOf(query)) { null }.first { !it.isLoading }
            assertEquals(listOf("Beatenberg"), result.results.map { it.name })
        }
        assertEquals(1, server.tileRequests.count { it == NAMES })
        assertEquals(1, server.tileRequests.count { it == OTHER_NAMES })
        assertFalse(File(cacheFolder.root, NAMES_DATE).exists())
        assertFalse(File(cacheFolder.root, STORED_NAMES).exists())
    }

    @Test
    fun nameIndex_firstLaunchOfflineUsesTheBundledIndex() = runBlocking {
        server.offline = true
        val source = source(bundledSnapshot("bundled", mapOf(ALPS to tileJson("Beatenberg")), namesTsv("Beatenberg")))

        val index = source.loadNameIndex(source.loadManifest())

        assertEquals(listOf("Beatenberg"), index?.siteNames())
    }

    @Test
    fun nameIndex_anUpgradeOfflineWithAStoredManifestWithoutIndexUsesTheBundledIndex() = runBlocking {
        // The stored manifest of the same dataset does not list a name index.
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        server.publish(dataset = "v1", tiles = tiles)
        source().loadManifest()
        server.offline = true
        val upgraded = source(bundledSnapshot("v1", tiles, namesTsv("Beatenberg")))

        val manifest = upgraded.loadManifest()
        val index = upgraded.loadNameIndex(manifest)

        assertEquals(null, manifest.launches.names)
        assertEquals(listOf("Beatenberg"), index?.siteNames())
    }

    @Test
    fun nameIndex_aPortalPageAnsweredWithHttp200IsNotTakenForTheIndex() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        server.publish(dataset = "v1", tiles = tiles, names = namesTsv("Beatenberg"))
        val manifest = source().loadManifest()
        server.namesBody = "<!DOCTYPE html><title>Hut Wi-Fi login</title>"

        val withoutLocalCopy = runCatching { source().loadNameIndex(manifest) }
        val withBundled = source(bundledSnapshot("v0", tiles, namesTsv("Old name"))).loadLocalNameIndex()
        awaitRefresh()

        assertEquals(IllegalArgumentException::class, withoutLocalCopy.exceptionOrNull()?.let { it::class })
        assertEquals(listOf("Old name"), withBundled?.siteNames())
        assertFalse("the portal page is never stored", File(cacheFolder.root, STORED_NAMES).exists())
    }

    @Test
    fun nameIndex_theFirstSearchDoesNotWaitForAHangingNetwork() = runBlocking {
        server.hang = true
        val source = source(bundledSnapshot("v1", mapOf(ALPS to tileJson("Beatenberg")), namesTsv("Beatenberg")))

        val index = withTimeout(LOCAL_ANSWER_BUDGET_MILLIS) { source.loadLocalNameIndex() }

        assertEquals(listOf("Beatenberg"), index?.siteNames())
        // The manifest is asked for in the background and still hangs.
        withTimeout(LOCAL_ANSWER_BUDGET_MILLIS) { while (server.manifestRequests == 0) delay(POLL_MILLIS) }
        refreshJob.cancel()
    }

    @Test
    fun theSearchCheckAndTheRepositoryShareOneManifestRequest() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        server.publish(dataset = "v1", tiles = tiles, names = namesTsv("Beatenberg"))
        val source = source(bundledSnapshot("v0", tiles, namesTsv("Old name")))

        // The background check of the index and the repository ask at the same time.
        source.loadLocalNameIndex()
        val manifest = source.loadManifest()
        awaitRefresh()

        assertEquals("v1", manifest.launches.datasetId)
        assertEquals(1, server.manifestRequests)
    }

    @Test
    fun nameIndex_aNewerBundledIndexWinsOverAnOlderStoredOne() = runBlocking {
        server.offline = true
        val bundled = bundledSnapshot("2026-12-01", mapOf(ALPS to tileJson("Beatenberg")), namesTsv("Bundled"))
        File(cacheFolder.root, STORED_NAMES).writeText(namesTsv("Stored"))

        File(cacheFolder.root, NAMES_DATE).writeText(publishedAt("2026-10-19"))
        val olderStored = source(bundled).loadLocalNameIndex()
        File(cacheFolder.root, NAMES_DATE).writeText(publishedAt("2026-12-08"))
        val newerStored = source(bundled).loadLocalNameIndex()

        assertEquals(listOf("Bundled"), olderStored?.siteNames())
        assertEquals(listOf("Stored"), newerStored?.siteNames())
    }

    @Test
    fun nameIndex_downloadedWithoutABundledOneWinsOverAnOlderBundledOneOfAnUpdate() = runBlocking {
        val tiles = mapOf(ALPS to tileJson("Beatenberg"))
        server.publish(dataset = "v1", tiles = tiles, names = namesTsv("Beatenberg"))
        source().run { loadNameIndex(loadManifest()) }
        val updated = bundledSnapshot("v0", tiles, namesTsv("Old name"))

        server.offline = true
        val first = source(updated).loadLocalNameIndex()
        awaitRefresh()
        assertEquals(listOf("Beatenberg"), first?.siteNames())

        assertEquals(listOf("Beatenberg"), source(updated).loadLocalNameIndex()?.siteNames())
        assertEquals("nothing is downloaded again", 1, server.tileRequests.count { it == NAMES })
    }

    private fun bundledSnapshot(dataset: String, tiles: Map<String, String>, names: String): BundledLaunchSiteSnapshot {
        val files = tiles.mapValues { it.value.encodeToByteArray() } +
            mapOf(
                "manifest.json" to manifestJson(dataset, tiles, names).encodeToByteArray(),
                NAMES to names.encodeToByteArray(),
                OTHER_NAMES to otherNamesTsv(names).encodeToByteArray(),
            )
        return BundledLaunchSiteSnapshot { files[it] }
    }

    private fun source(
        bundled: BundledLaunchSiteSnapshot = BundledLaunchSiteSnapshot { null },
        mirrored: Boolean = false,
    ) =
        CachingLaunchSiteSnapshotSource(
            download = LaunchSiteSnapshotDownload(
                httpClient = createCloudbaseHttpClient(server.engine, json),
                baseUrls = if (mirrored) listOf(BASE_URL, MIRROR_URL) else listOf(BASE_URL),
                verifier = AndroidLaunchSiteSignatureVerifier(listOf(TEST_KEY)),
                sha256 = ::sha256,
                nowMillis = { nowMillis },
            ),
            json = json,
            cacheDir = cacheFolder.root,
            bundled = bundled,
            refreshScope = refreshScope,
            retiredCacheDir = retiredCache,
        )

    private suspend fun awaitRefresh() = refreshJob.children.toList().joinAll()

    private fun LaunchSiteNameIndex.siteNames() = entries.map { it.name }

    private fun LaunchSiteTileFile.siteNames() = launches.map { it.name }

    private class FakeSnapshotServer {
        var offline = false
        var firstOffline = false
        var firstMissingSignature = false
        var answerNotModified = false
        var holdNames: CompletableDeferred<Unit>? = null
        var hang = false
        var manifestRequests = 0
        var namesBody: String? = null
        var otherNamesBody: String? = null
        var lastIfNoneMatch: String? = null
        val tileRequests = mutableListOf<String>()
        val requests = java.util.Collections.synchronizedList(mutableListOf<Pair<String, String>>())
        val validators = mutableMapOf<String, Pair<String?, String?>>()
        val firstBodies = mutableMapOf<String, String>()
        val bodies = mutableMapOf<String, String>()
        var beforeFile: (String) -> Unit = {}
        private var dataset = ""
        var firstManifest = ""
            private set
        private var signature = ByteArray(0)
        private var tiles = emptyMap<String, String>()

        fun publish(
            dataset: String,
            tiles: Map<String, String>,
            names: String? = null,
            schemaVersion: Int = 2,
            set: String = "combined-by-sa",
        ) {
            this.dataset = dataset
            this.tiles = if (names == null) tiles else tiles + (NAMES to names) + (OTHER_NAMES to otherNamesTsv(names))
            firstManifest = manifestJson(dataset, tiles, names)
                .replace(""""schemaVersion":2""", """"schemaVersion":$schemaVersion""")
                .replace("combined-by-sa", set)
            signature = Signature.getInstance("Ed25519").run {
                initSign(TEST_KEY_PAIR.private)
                update(firstManifest.encodeToByteArray())
                sign()
            }
        }

        val engine = MockEngine { request ->
            val path = request.url.encodedPath.removePrefix(BASE_PATH)
            val host = request.url.host
            val first = host == FIRST_HOST
            requests += host to path
            if (offline || first && firstOffline) throw IOException("offline")
            when (path) {
                "manifest.json" -> {
                    manifestRequests++
                    if (hang) awaitCancellation()
                    val etag = request.headers[HttpHeaders.IfNoneMatch]
                    lastIfNoneMatch = etag
                    validators[host] = etag to request.headers[HttpHeaders.IfModifiedSince]
                    if (answerNotModified && etag == "\"$dataset\"") {
                        respond("", HttpStatusCode.NotModified)
                    } else {
                        respond(
                            if (first) firstBodies[path] ?: firstManifest else firstManifest,
                            HttpStatusCode.OK,
                            headersOf(
                                HttpHeaders.ETag to listOf("\"$dataset\""),
                                HttpHeaders.LastModified to listOf(LAST_MODIFIED),
                            ),
                        )
                    }
                }
                "manifest.json.sig" -> if (first && firstMissingSignature) {
                    respond("", HttpStatusCode.NotFound)
                } else {
                    respond(signature)
                }
                else -> {
                    tileRequests += path
                    beforeFile(path)
                    if (path == NAMES) holdNames?.await()
                    val override = when (path) {
                        NAMES -> namesBody
                        OTHER_NAMES -> otherNamesBody
                        else -> null
                    }
                    val body = firstBodies[path]?.takeIf { first } ?: bodies[path] ?: override ?: tiles[path]
                    body?.let { respond(it) } ?: respond("", HttpStatusCode.NotFound)
                }
            }
        }
    }

    private companion object {
        const val REFRESH_MILLIS = 300_000L
        const val BASE_PATH = "/v2/combined-by-sa/"
        const val FIRST_HOST = "snapshot.test"
        const val SECOND_HOST = "mirror.test"
        const val BASE_URL = "https://$FIRST_HOST$BASE_PATH"
        const val MIRROR_URL = "https://$SECOND_HOST$BASE_PATH"
        const val LAST_MODIFIED = "Tue, 29 Dec 2026 10:00:00 GMT"
        val TEST_KEY_PAIR = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        val TEST_KEY = Base64.getEncoder().encodeToString(TEST_KEY_PAIR.public.encoded)
        const val ALPS = "launches/68/93.json"
        const val BERLIN = "launches/71/96.json"
        const val NAMES = "launches/names.tsv"
        const val OTHER_NAMES = "launches/other-names.tsv"
        const val STORED_NAMES = "names.tsv"
        const val NAMES_DATE = "names.generatedAt"
        val ALPS_BOUNDS = LaunchSiteBounds(north = 48.0, south = 46.0, west = 6.0, east = 8.0)
        const val LOCAL_ANSWER_BUDGET_MILLIS = 2_000L
        const val POLL_MILLIS = 10L

        fun namesTsv(name: String): String =
            "#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n$name\t46.7\t7.8\tch\t$name\n"

        /** One other name for the site of [names]. */
        fun otherNamesTsv(names: String): String =
            names.lines().dropLast(1).last().substringBefore('\t').let { "id\tname\n$it\t$it Nord\n" }

        fun tileJson(name: String): String =
            """{"launches":[{"id":"$name","name":"$name","lat":46.7,"lon":7.8}]}"""

        fun manifestJson(dataset: String, tiles: Map<String, String>, names: String? = null): String {
            val entries = tiles.entries.joinToString(",") { (path, body) ->
                """{"path":"$path","sha256":"${hashText(body)}","south":46,"west":6,"north":48,"east":8}"""
            }
            val nameFiles = names?.let {
                """"names":{"path":"$NAMES","sha256":"${hashText(it)}"},""" +
                    """"otherNames":{"path":"$OTHER_NAMES","sha256":"${hashText(otherNamesTsv(it))}"},"""
            }.orEmpty()
            return """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"${publishedAt(dataset)}",""" +
                """"launches":{"datasetId":"$dataset",$nameFiles"tiles":[$entries]}}"""
        }

        fun publishedAt(dataset: String): String = when {
            dataset.startsWith("2026-") -> "${dataset}T00:00:00.000Z"
            else -> "2026-11-0${(dataset.removePrefix("v").toIntOrNull() ?: 0) + 1}T00:00:00.000Z"
        }

        fun hashText(body: String): String = MessageDigest.getInstance("SHA-256")
            .digest(body.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
