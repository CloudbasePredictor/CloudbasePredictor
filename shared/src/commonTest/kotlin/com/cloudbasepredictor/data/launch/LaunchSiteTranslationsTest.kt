package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.LaunchTextTranslation
import com.cloudbasepredictor.model.LaunchTextCatalog
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchSiteTranslationsTest {
    @Test
    fun loadsAllListedSourcesAfterTilesAndUsesTheUsersPublishedLanguage() = runTest {
        val ffvl = entry("ffvl", "renamed/italian-17.json")
        val otherIndex = """,{"lang":"it","index":{"path":"$ITALIAN_INDEX","sha256":"$HASH"}}"""
        val manifest = MANIFEST.replace("}}],", "}}${otherIndex}],")
        val source = fixture(manifest = manifest)
        source.files[ITALIAN_INDEX] = """{"lang":"it","files":[$ffvl,${entry("other")}]}"""
        val path = "../translations/it/renamed/italian-17.json"
        source.files[path] = """{"lang":"it","translations":{"id":" Italiano\u202e da una persona "}}"""
        val repository = StaticLaunchSiteRepository(source)
        val site = repository.loadLaunchSites(BOUNDS).sites.single()
        assertEquals(emptyList(), source.reads)
        assertEquals("Original", site.texts.single().text)

        val catalogs = repository.translations("it-CH").take(2).toList()
        val english = catalogs.first().applyTo(site).texts.single().translation
        assertEquals(LaunchTextTranslation("English by machine", true), english)
        assertEquals(
            LaunchTextTranslation("Italiano da una persona", false, "it"),
            catalogs.last().applyTo(site).texts.single().translation,
        )
        assertEquals(listOf(INDEX, FILE, ITALIAN_INDEX, path), source.reads)

        val newHash = "1".repeat(HASH.length)
        source.publish(manifest.replace(otherIndex, otherIndex.replace(HASH, newHash)))
        source.files[ITALIAN_INDEX] = source.files.getValue(ITALIAN_INDEX).replace(HASH, newHash)
        source.files.remove(path)
        repository.loadLaunchSites(BOUNDS)
        val refreshed = repository.translations("it-CH").take(2).toList()
        assertEquals(listOf("it", "it"), refreshed.map { it.applyTo(site).texts.single().translation?.language })
    }

    @Test
    fun failedFilesCostOnlyTheirTextsAndRetryAfterFiveMinutesOnTheNextMapLoad() = runTest {
        val source = fixture(index = """{"lang":"en","files":[${entry("pge")},${entry("ffvl")}]}""")
        val missing = "../translations/en/ffvl/second.json"
        var now = 0L
        val repository = StaticLaunchSiteRepository(source, translationClock = { now })
        val site = repository.loadLaunchSites(BOUNDS).sites.single()
        fun offer(catalog: LaunchTextCatalog) = catalog.applyTo(site).texts.single().translation?.text
        assertEquals("English by machine", offer(repository.translations("en").first()))
        source.files[missing] = part(human = """{"id":"From a person"}""")

        now = LAUNCH_SITE_RECHECK_MILLIS - 1
        repository.loadLaunchSites(BOUNDS)
        assertEquals("English by machine", offer(repository.translations("en").first()))
        assertEquals(1, source.reads.count { it == missing })

        now++
        repository.loadLaunchSites(BOUNDS)
        val refreshed = repository.translations("en").take(2).toList()
        assertEquals(listOf("English by machine", "From a person"), refreshed.map(::offer))
        assertEquals(2, source.reads.count { it == missing })
        assertEquals(1, source.reads.count { it == FILE })
    }

    @Test
    fun stalledTranslationFilesLeaveTilesAndSearchAvailableAndUseAtMostFourRequests() = runTest {
        val entries = (1..5).joinToString(",") { entry("pge", "pge/file-$it.json") }
        val source = fixture(index = """{"lang":"en","files":[$entries]}""")
        source.beforeRead = { if (it != INDEX) awaitCancellation() }
        val repository = StaticLaunchSiteRepository(source)
        backgroundScope.launch { repository.translations("en").collect {} }
        assertEquals("Launch", repository.loadLaunchSites(BOUNDS).sites.single().name)
        runCurrent()

        withTimeout(1_000) {
            assertEquals("Launch", repository.getNameIndex()?.entries?.single()?.name)
            assertEquals("Launch", repository.loadLaunchSites(BOUNDS).sites.single().name)
        }
        assertEquals(4, source.reads.count { it != INDEX })
    }

    @Test
    fun badManifestTranslationFieldsLeaveTheMapAndOriginalTextUsable() = runTest {
        for ((key, text) in listOf(
            "translations" to MANIFEST, "lang" to MANIFEST, "index" to MANIFEST, "path" to MANIFEST,
            "sha256" to MANIFEST,
        )) {
            for (bad in variants(key, text)) {
                val source = fixture(manifest = bad)
                assertOnlyOriginal(source)
                assertEquals(emptyList(), source.reads, bad)
            }
        }
        val unsafe = MANIFEST.replace(INDEX, "../translations/en/../en/index.json")
        val source = fixture(manifest = unsafe)
        assertOnlyOriginal(source)
        assertEquals(emptyList(), source.reads)
    }

    @Test
    fun badIndexFieldsAndDocumentsLeaveTheMapAndOriginalTextUsable() = runTest {
        for (key in listOf("lang", "files", "source", "path", "sha256")) {
            for (bad in variants(key, index())) assertOnlyOriginal(fixture(index = bad))
        }
        val traversal = index().replace("pge/second.json", "pge/../pge/second.json")
        for (bad in listOf("{", "null", "\"unexpected\"", traversal)) {
            assertOnlyOriginal(fixture(index = bad))
        }
    }

    @Test
    fun badTranslationFieldsAndDocumentsLeaveTheMapAndOriginalTextUsable() = runTest {
        for (key in listOf("lang", "translations", "id")) {
            for (bad in variants(key, part(human = """{"id":"English"}"""))) {
                assertOnlyOriginal(fixture(translation = bad))
            }
        }
        for (key in listOf("machineTranslations", "id")) {
            for (bad in variants(key, part(machine = """{"id":"English"}"""))) {
                assertOnlyOriginal(fixture(translation = bad))
            }
        }
        for (bad in listOf("{", "null", "\"unexpected\"")) assertOnlyOriginal(fixture(translation = bad))
    }

    @Test
    fun oldOrMalformedTextIdsAndEnglishOriginalsGetNoEnglishTranslation() = runTest {
        val tiles = variants("id", TEXT).map { TILE.replace(TEXT, it) } + TILE.replace("\"fr\"", "\"en-GB\"")
        for (tile in tiles) assertOnlyOriginal(fixture(tile = tile))
    }

    @Test
    fun aFileWithOnlyEarlierTranslationsIsLoadedOnce() = runTest {
        val source = fixture(translation = """{"lang":"en","outdatedTranslations":{
            "id":{"text":"  Earlier\u202e translation  ","original":"Earlier original","by":"person"}
        }}""")
        var now = 0L
        val repository = StaticLaunchSiteRepository(source, translationClock = { now })
        val site = repository.loadLaunchSites(BOUNDS).sites.single()
        suspend fun offer() = repository.translations("en").first().applyTo(site).texts.single().translation?.text

        assertEquals("Earlier translation", offer())

        now += LAUNCH_SITE_RECHECK_MILLIS
        repository.loadLaunchSites(BOUNDS)
        assertEquals("Earlier translation", offer())
        assertEquals(listOf(INDEX, FILE), source.reads)
    }

    @Test
    fun aRightTranslationWinsOverAnEarlierOneOfAnotherFileInAnyOrder() = runTest {
        val earlier = """{"lang":"en","outdatedTranslations":{"id":{"text":"Earlier","by":"person"}}}"""
        val right = part(machine = """{"id":"Right"}""")
        for ((first, second) in listOf(earlier to right, right to earlier)) {
            val index = """{"lang":"en","files":[${entry("pge")},${entry("ffvl")}]}"""
            val source = fixture(index = index, translation = first)
            source.files["../translations/en/ffvl/second.json"] = second
            val repository = StaticLaunchSiteRepository(source)
            val site = repository.loadLaunchSites(BOUNDS).sites.single()
            val shown = repository.translations("en").first().applyTo(site).texts.single().translation
            assertEquals(LaunchTextTranslation("Right", isMachine = true), shown)
        }
    }

    private suspend fun assertOnlyOriginal(source: TranslationFixture) {
        val repository = StaticLaunchSiteRepository(source)
        val site = repository.loadLaunchSites(BOUNDS).sites.single()
        assertEquals("Launch", site.name)
        assertEquals("Original", site.texts.single().text)
        assertNull(repository.translations("en").first().applyTo(site).texts.single().translation)
    }
}

private class TranslationFixture(manifest: String, tile: String, val files: MutableMap<String, String>) :
    LaunchSiteSnapshotSource {
    private val json = Json { ignoreUnknownKeys = true }
    private var manifest = decodeManifest(manifest)
    var beforeRead: suspend (String) -> Unit = {}

    fun publish(contents: String) { manifest = decodeManifest(contents) }

    private fun decodeManifest(contents: String) =
        json.decodeFromString<LaunchSiteSnapshotManifest>(contents).requireUsable()
    private val tile = json.decodeFromString<LaunchSiteTileFile>(tile)
    val reads = mutableListOf<String>()

    override suspend fun loadManifest() = manifest
    override suspend fun loadTile(tile: LaunchSiteSnapshotTile) = this.tile
    override suspend fun isManifestCurrent(manifest: LaunchSiteSnapshotManifest) = manifest === this.manifest
    override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?) =
        LaunchSiteNameIndex.parse("#launch-site-names\t1\n#source\tLaunches\n#license\tCC\npge:1\t1\t1\t\tLaunch\n")
    override suspend fun <T : Any> loadTranslationFile(
        file: LaunchSiteSnapshotFile, localOnly: Boolean, parse: (ByteArray) -> T,
    ): T? {
        if (localOnly) return null
        reads += file.path
        beforeRead(file.path)
        return parse(files.getValue(file.path).encodeToByteArray())
    }
}

private fun fixture(
    manifest: String = MANIFEST,
    tile: String = TILE,
    index: String = index(),
    translation: String = part(machine = """{"id":"English by machine"}"""),
) = TranslationFixture(manifest, tile, mutableMapOf(INDEX to index, FILE to translation))

/** Replaces the first field of this name with null, a value of the wrong type, or no field. */
private fun variants(key: String, text: String): List<String> {
    val value = Regex("(?s)\"$key\":(?:\\[.*?]|\\{[^}]*}|\"[^\"]*\")")
    val wrong = if (key in listOf("lang", "path", "sha256", "source", "id")) "42" else "\"unexpected\""
    val range = requireNotNull(value.find(text)).range
    val without = if (text.getOrNull(range.last + 1) == ',') range.first..range.last + 1 else {
        val preceding = (range.first - 1).takeIf { text.getOrNull(it) == ',' } ?: range.first
        preceding..range.last
    }
    return listOf(
        text.replaceRange(range, "\"$key\":null"),
        text.replaceRange(range, "\"$key\":$wrong"),
        text.removeRange(without),
    )
}

private fun index() = """{"lang":"en","files":[${entry("pge")}]}"""
private fun entry(source: String, path: String = "$source/second.json") =
    """{"source":"$source","path":"$path","sha256":"$HASH"}"""
private fun part(human: String = "{}", machine: String = "{}") =
    """{"lang":"en","translations":$human,"machineTranslations":$machine}"""

private val BOUNDS = LaunchSiteBounds(north = 2.0, south = 0.0, west = 0.0, east = 2.0)
private const val HASH = "0000000000000000000000000000000000000000000000000000000000000000"
private const val ITALIAN_INDEX = "../translations/it/index.json"
private const val INDEX = "../translations/en/index.json"
private const val FILE = "../translations/en/pge/second.json"
private const val TEXT = """{"source":"pge","lang":"fr","id":"id","text":"Original"}"""
private const val TILE =
    """{"launches":[{"id":"pge:1","name":"Launch","lat":1,"lon":1,"texts":{"description":[$TEXT]}}]}"""
private const val MANIFEST =
    """{"translations":[{"lang":"en","index":{"path":"$INDEX","sha256":"$HASH"}}],
        "schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-01-01T00:00:00Z",
        "sources":[{"key":"pge"},{"key":"ffvl"}],"launches":{"tiles":[{"path":"launches/1/1.json",
        "sha256":"$HASH","south":0,"west":0,"north":2,"east":2}]}}"""
