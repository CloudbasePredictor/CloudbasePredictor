package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.LaunchTextTranslation
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LaunchSiteTranslationsTest {
    @Test
    fun onlyFilesForTheTilesAreaAndManifestSourcesAreRead_andHumanWinsAcrossFiles() = runTest {
        val ffvl = entry("ffvl").replace("ffvl/area.json", "renamed/english-17.json")
        val unrelated = entry("pge", area = "other")
        val foreign = entry("other")
        val source = fixture(index = """{"lang":"en","files":[${entry("pge")},$ffvl,$unrelated,$foreign]}""")
        source.files["../translations/en/renamed/english-17.json"] =
            part(human = """{"id":" English\u202e by a person "}""")
        val repository = StaticLaunchSiteRepository(source)
        val site = repository.getLaunchSites(BOUNDS).single()

        assertEquals(emptyList(), source.reads)
        assertEquals("Original", site.texts.single().text)
        repeat(2) {
            val text = repository.loadTranslatedSite(site, "de").texts.single().englishTranslation
            assertEquals(LaunchTextTranslation("English by a person", isMachine = false), text)
        }
        assertEquals(
            listOf(INDEX, FILE, "../translations/en/renamed/english-17.json"),
            source.reads,
        )
    }

    @Test
    fun badManifestTranslationFieldsLeaveTheMapAndOriginalTextUsable() = runTest {
        for ((key, text) in listOf(
            "translations" to MANIFEST, "lang" to MANIFEST, "index" to MANIFEST, "path" to MANIFEST,
            "sha256" to MANIFEST, "area" to MANIFEST,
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
        for (key in listOf("lang", "files", "source", "area", "path", "sha256")) {
            for (bad in variants(key, index())) assertOnlyOriginal(fixture(index = bad))
        }
        for (bad in listOf("{", "null", "\"unexpected\"", index().replace("pge/area.json", "pge/../pge/area.json"))) {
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
    fun oldOrMalformedTextIdsAndEnglishAndAppLanguageTextsDoNotNeedTheFiles() = runTest {
        val tiles = variants("id", TEXT).map { TILE.replace(TEXT, it) } + TILE.replace("\"fr\"", "\"en-GB\"")
        for (tile in tiles) {
            val source = fixture(tile = tile)
            assertOnlyOriginal(source)
            assertEquals(emptyList(), source.reads, tile)
        }
        val source = fixture()
        val repository = StaticLaunchSiteRepository(source)
        val site = repository.getLaunchSites(BOUNDS).single()
        assertEquals(site, repository.loadTranslatedSite(site, "fr-CA"))
        assertEquals(emptyList(), source.reads)
    }

    private suspend fun assertOnlyOriginal(source: TranslationFixture) {
        val repository = StaticLaunchSiteRepository(source)
        val site = repository.getLaunchSites(BOUNDS).single()
        assertEquals("Launch", site.name)
        assertEquals("Original", site.texts.single().text)
        assertNull(repository.loadTranslatedSite(site, "de").texts.single().englishTranslation)
    }
}

private class TranslationFixture(manifest: String, tile: String, val files: MutableMap<String, String>) :
    LaunchSiteSnapshotSource {
    private val json = Json { ignoreUnknownKeys = true }
    private val manifest = json.decodeFromString<LaunchSiteSnapshotManifest>(manifest).requireUsable()
    private val tile = json.decodeFromString<LaunchSiteTileFile>(tile)
    val reads = mutableListOf<String>()

    override suspend fun loadManifest() = manifest
    override suspend fun loadTile(tile: LaunchSiteSnapshotTile) = this.tile
    override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?) = null
    override suspend fun <T : Any> loadTranslationFile(
        index: LaunchSiteSnapshotFile?,
        file: LaunchSiteSnapshotFile,
        parse: (ByteArray) -> T,
    ): LaunchSiteTranslationRead<T> {
        reads += file.path
        return LaunchSiteTranslationRead(parse(files.getValue(file.path).encodeToByteArray()))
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
    val wrong = if (key in listOf("lang", "path", "sha256", "area", "source", "id")) "42" else "\"unexpected\""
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
private fun entry(source: String, area: String = "area") =
    """{"source":"$source","area":"$area","path":"$source/$area.json","sha256":"$HASH"}"""
private fun part(human: String = "{}", machine: String = "{}") =
    """{"lang":"en","translations":$human,"machineTranslations":$machine}"""

private val BOUNDS = LaunchSiteBounds(north = 2.0, south = 0.0, west = 0.0, east = 2.0)
private const val HASH = "0000000000000000000000000000000000000000000000000000000000000000"
private const val INDEX = "../translations/en/index.json"
private const val FILE = "../translations/en/pge/area.json"
private const val TEXT = """{"source":"pge","lang":"fr","id":"id","text":"Original"}"""
private const val TILE =
    """{"launches":[{"id":"pge:1","name":"Launch","lat":1,"lon":1,"texts":{"description":[$TEXT]}}]}"""
private const val MANIFEST =
    """{"translations":[{"lang":"en","index":{"path":"$INDEX","sha256":"$HASH"}}],
        "schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-01-01T00:00:00Z",
        "sources":[{"key":"pge"},{"key":"ffvl"}],"launches":{"tiles":[{"area":"area","path":"launches/1/1.json",
        "sha256":"$HASH","south":0,"west":0,"north":2,"east":2}]}}"""
