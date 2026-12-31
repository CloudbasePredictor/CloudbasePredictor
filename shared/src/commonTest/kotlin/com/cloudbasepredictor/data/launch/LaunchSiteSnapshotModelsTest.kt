package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.LaunchSiteActivity
import com.cloudbasepredictor.model.LaunchSiteCredit
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchSiteWind
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LaunchSiteSnapshotModelsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val manifest = json.decodeFromString(LaunchSiteSnapshotManifest.serializer(), MANIFEST_JSON)

    @Test
    fun parsesThePublishedManifestAndLeavesTheLandingsOut() {
        val launches = manifest.requireUsable().launches

        assertEquals("eac7cebbdfe8b7d9f00f53f0b1a16b1d", launches.datasetId)
        assertEquals("launches/names.tsv", launches.names?.path)
        assertEquals("aa", launches.names?.sha256)
        assertEquals("launches/other-names.tsv", launches.otherNames?.path)
        assertEquals(listOf("launches/17/55.json"), launches.tiles.map { it.path })
        assertTrue(launches.tiles.single().bounds().contains(latitude = 42.8, longitude = 0.6))
        assertTrue(LaunchSiteSnapshotTile.PATH_PATTERN.matches(launches.tiles.single().path))
    }

    @Test
    fun refusesAnotherFormatAndAnEmptySet() {
        for (version in listOf(1, 3)) {
            assertFailsWith<IllegalArgumentException> {
                LaunchSiteSnapshotManifest(schemaVersion = version, launches = manifest.launches).requireUsable()
            }
        }
        assertFailsWith<IllegalArgumentException> { LaunchSiteSnapshotManifest(schemaVersion = 2).requireUsable() }
        assertFailsWith<IllegalArgumentException> {
            json.decodeFromString<LaunchSiteSnapshotManifest>("{}").requireUsable()
        }
    }

    @Test
    fun aTileMustSupplyLaunchesEvenWhenEmpty() {
        assertFailsWith<kotlinx.serialization.SerializationException> {
            json.decodeFromString<LaunchSiteTileFile>("{}")
        }
        assertTrue(json.decodeFromString<LaunchSiteTileFile>("""{"launches":[]}""").launches.isEmpty())
    }

    @Test
    fun refusesManifestWithOnlyUnusableTiles() {
        assertFailsWith<IllegalArgumentException> {
            json.decodeFromString<LaunchSiteSnapshotManifest>(
                """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-12-29T09:43:57.000Z",""" +
                    """"launches":{"tiles":[{}]}}""",
            ).requireUsable()
        }
    }

    @Test
    fun keepsUsableTilesWhenOtherEntriesAreUnusableOrRepeated() {
        val good = manifest.launches.tiles.single()
        val invalid = LaunchSiteSnapshotTile(path = good.path)
        val duplicate = LaunchSiteSnapshotTile(
            good.path, good.south, good.west, good.north, good.east, sha256 = "duplicate",
        )
        val mixed = LaunchSiteSnapshotManifest(
            schemaVersion = manifest.schemaVersion,
            set = manifest.set,
            generatedAt = manifest.generatedAt,
            sources = manifest.sources,
            launches = LaunchSiteSnapshotSection(
                names = manifest.launches.names,
                otherNames = manifest.launches.otherNames,
                tiles = listOf(invalid, good, duplicate),
            ),
        )

        val usable = mixed.requireUsable()

        assertEquals(listOf(good), usable.launches.tiles)
        assertEquals(manifest.launches.names, usable.launches.names)
        assertEquals(manifest.launches.otherNames, usable.launches.otherNames)
        assertEquals(manifest.generatedAt, usable.generatedAt)
        assertEquals(manifest.sources, usable.sources)
    }

    @Test
    fun acceptsOnlyThePathsOfTheFormat() {
        for (path in listOf("../secret.json", "launches/../1/5.json", "landings/17/55.json", "https://x/1/5.json")) {
            assertTrue(!LaunchSiteSnapshotTile.PATH_PATTERN.matches(path), path)
        }
        for (path in listOf("names.tsv", "launches/../names.tsv", "landings/names.tsv")) {
            assertTrue(!LaunchSiteSnapshotFile.PATH_PATTERN.matches(path), path)
        }
    }

    @Test
    fun aLaunchOfTwoSourcesKeepsItsTextsAndCredits() {
        val site = assertNotNull(tile(TWO_SOURCES).single().toDomainModel(manifest.sources))

        assertEquals("pge:2761", site.id)
        assertEquals(listOf("pge:2761", "ffvl:529", "ffvl:530"), site.members)
        assertTrue(site.hasRecord("ffvl:529"))
        assertEquals(listOf("LUCHON"), site.otherNames, "the name itself and doubles are no other names")
        assertEquals(1767, site.altitudeMeters)
        assertEquals(LaunchSiteStatus.RESTRICTED, site.status)
        assertEquals(LaunchSiteWind(good = listOf("N", "S"), possible = listOf("NE"), bad = listOf("W")), site.wind)
        assertEquals(
            listOf(
                LaunchSiteActivity.PARAGLIDING, LaunchSiteActivity.HANG_GLIDING, LaunchSiteActivity.WINCH,
                LaunchSiteActivity.THERMALS, LaunchSiteActivity.CROSS_COUNTRY,
            ),
            site.activities,
        )
        assertEquals(
            listOf(
                LaunchSiteText(LaunchSiteTopic.WARNINGS, "FFVL", "fr", "Lignes\n\nBrise"),
                LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "ParaglidingEarth", null, "<b>Grass</b> & more"),
            ),
            site.texts,
        )
        assertEquals(
            listOf(
                LaunchSiteCredit(
                    "pge", "ParaglidingEarth", "© ParaglidingEarth, CC BY-SA 3.0",
                    listOf("https://www.paraglidingearth.com/?site=2761"),
                ),
                LaunchSiteCredit(
                    "ffvl", "FFVL", "© FFVL, 2026-12-28, Licence Ouverte 2.0",
                    listOf("https://federation.ffvl.fr/terrain/529", "https://federation.ffvl.fr/terrain/530"),
                ),
            ),
            site.credits,
        )
    }

    @Test
    fun machineTranslationsAreCleanedLikeTheirOriginals() {
        val launch = """{"id":"ffvl:1","name":"A","lat":1,"lon":2,"texts":{"rules":[
            {"source":"ffvl","lang":"FR","text":"Texte","machineTranslations":
              {" EN ":" Te\u0007xt\r\n\n\n\u202Eend ","de":" \u0007","und":"?","":"?","zh-Hant":"文"}},
            {"source":"ffvl","lang":"fr","text":" ","machineTranslations":{"en":"No original"}}]}}"""

        val texts = tile(launch).single().toDomainModel(manifest.sources)?.texts

        assertEquals(
            listOf(
                LaunchSiteText(
                    LaunchSiteTopic.RULES, "FFVL", "fr", "Texte", mapOf("en" to "Text\n\nend", "zh-hant" to "文"),
                ),
            ),
            texts,
        )
    }

    @Test
    fun aLinkThatIsNoWebPageLeadsToTheSource() {
        val launch = """{"id":"ffvl:1","name":"A","lat":1,"lon":2,"members":["ffvl:1"],"links":[
            {"source":"ffvl","url":"javascript:alert(1)"},{"source":"ffvl","url":"https://a b/"}]}"""

        val credit = tile(launch).single().toDomainModel(manifest.sources)?.credits?.single()

        assertEquals(listOf("https://www.data.gouv.fr/ffvl"), credit?.pages)
    }

    @Test
    fun aSourceTheManifestDoesNotTellIsCreditedByItsKey() {
        val launch = """{"id":"new:1","name":"A","lat":1,"lon":2,"status":"unheard"}"""

        val site = assertNotNull(tile(launch).single().toDomainModel(manifest.sources))

        assertEquals(LaunchSiteCredit("new", "new", "© new", emptyList()), site.credits.single())
        assertNull(site.status)
        assertTrue(!site.wind.isKnown)
    }

    @Test
    fun aLaunchWithoutPlaceOrIdIsLeftOut() {
        val launches = tile(
            """{"id":"a","name":"A","lat":91,"lon":2},{"id":"b","name":"B","lon":2},
               {"id":"","name":"D","lat":1,"lon":2}""",
        )

        assertEquals(3, launches.size)
        assertTrue(launches.all { it.toDomainModel(manifest.sources) == null })
    }

    @Test
    fun aLaunchWithoutNameIsCalledByAnotherNameOrItsPosition() {
        val sites = tile(
            """{"id":"a","lat":46.5,"lon":-7.25,"status":"closed"},
               {"id":"b","name":" ","lat":1,"lon":2,"otherNames":[{"source":"ffvl","name":"B"}]}""",
        ).map { assertNotNull(it.toDomainModel(manifest.sources)) }

        assertEquals(listOf("46.5000, -7.2500", "B"), sites.map { it.name })
        assertEquals(LaunchSiteStatus.CLOSED, sites.first().status)
        assertTrue(sites.last().otherNames.isEmpty())
    }

    private fun tile(launches: String): List<LaunchSiteRecord> =
        json.decodeFromString(LaunchSiteTileFile.serializer(), """{"launches":[$launches]}""").launches

    private companion object {
        val MANIFEST_JSON = """
            {
              "schemaVersion": 2,
              "set": "combined-by-sa",
              "generatedAt": "2026-12-29T09:43:57.000Z",
              "sources": [
                { "key": "pge", "name": "ParaglidingEarth", "url": "https://paragliding.earth/",
                  "licences": [{ "id": "CC-BY-SA-3.0" }], "attributionShort": "© ParaglidingEarth, CC BY-SA 3.0" },
                { "key": "ffvl", "name": "FFVL", "url": "https://www.data.gouv.fr/ffvl",
                  "attributionShort": "© FFVL, 2026-12-28, Licence Ouverte 2.0" }
              ],
              "launches": {
                "datasetId": "eac7cebbdfe8b7d9f00f53f0b1a16b1d", "count": 2,
                "names": { "path": "launches/names.tsv", "entryCount": 2, "bytes": 90, "sha256": "aa" },
                "otherNames": { "path": "launches/other-names.tsv", "bytes": 30, "sha256": "bb" },
                "tiles": [
                  { "key": "17:55", "path": "launches/17/55.json", "south": 42, "west": 0, "north": 44, "east": 2,
                    "count": 2, "bytes": 1438, "sha256": "1f231b49" }
                ]
              },
              "landings": { "tiles": [{ "key": "17:55", "path": "landings/17/55.json" }] }
            }
        """.trimIndent()

        val TWO_SOURCES = """
            { "id": "pge:2761", "launchBy": ["hill", "winch"], "name": "Superbagneres",
              "otherNames": [{ "source": "ffvl", "name": "LUCHON" }, { "source": "ffvl", "name": "LUCHON" },
                { "source": "ffvl", "name": "Superbagneres" }],
              "lat": 42.7681, "lon": 0.579722, "elevation": 1767, "country": "FR",
              "sports": ["paragliding", "hanggliding"], "flying": ["xc", "thermal", "later"],
              "wind": { "good": ["S", "N"], "possible": ["NE", "N"], "bad": ["W", "X"] },
              "status": "restricted", "landings": [{ "id": "pge:landing-1", "main": true }],
              "texts": {
                "description": [{ "source": "pge", "lang": "und", "text": " <b>Grass</b> &  more " },
                  { "source": "ffvl", "lang": "fr", "text": " " }],
                "warnings": [{ "source": "ffvl", "lang": "fr", "text": "Lignes\r\n\n\n\nBr\u0007i\u202Ese" }],
                "later": [{ "source": "ffvl", "lang": "fr", "text": "Club" }]
              },
              "links": [{ "source": "pge", "url": "http://www.paraglidingearth.com/?site=2761" },
                { "source": "ffvl", "url": "https://federation.ffvl.fr/terrain/529" },
                { "source": "ffvl", "url": "https://federation.ffvl.fr/terrain/530" }],
              "members": ["pge:2761", "ffvl:529", "ffvl:530"], "from": { "*": ["pge"], "wind": ["ffvl"] } }
        """.trimIndent()
    }
}
