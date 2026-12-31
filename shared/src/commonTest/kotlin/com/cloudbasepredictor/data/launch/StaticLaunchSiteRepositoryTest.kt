package com.cloudbasepredictor.data.launch

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StaticLaunchSiteRepositoryTest {
    @Test
    fun loadsOnlyTilesIntersectingBounds() = runTest {
        val source = FakeSnapshotSource()
        val repository = StaticLaunchSiteRepository(source)

        val sites = repository.getLaunchSites(alpsBounds)

        assertEquals(listOf("1001", "1002"), sites.map { it.id })
        assertEquals(1, source.loadCount(ALPS_TILE))
        assertEquals(0, source.loadCount(BERLIN_TILE))
    }

    @Test
    fun boundsOverThe180thMeridian_giveTheNearestSitesOfBothSides() = runTest {
        val bounds = requireNotNull(
            LaunchSiteBounds.normalizedForMap(north = -16.6, south = -17.1, west = 179.4, east = 180.6, zoom = 10.0),
        )

        assertEquals(
            listOf("3001", "3002", "4001"),
            StaticLaunchSiteRepository(FakeSnapshotSource()).getLaunchSites(bounds).map { it.id },
        )
        // The middle of the box is the line itself, so the site right behind it comes before the farther one here.
        assertEquals(
            listOf("3002", "4001"),
            StaticLaunchSiteRepository(FakeSnapshotSource(), maxResults = 2).getLaunchSites(bounds).map { it.id },
        )
    }

    @Test
    fun filtersSitesOutsideExactBounds() = runTest {
        val source = FakeSnapshotSource()
        val repository = StaticLaunchSiteRepository(source)

        // Bounds intersect the Alps tile but exclude Niederhorn (latitude 46.71).
        val sites = repository.getLaunchSites(
            LaunchSiteBounds(north = 46.70, south = 46.0, west = 7.0, east = 8.0),
        )

        assertEquals(listOf("1001"), sites.map { it.id })
    }

    @Test
    fun deduplicatesSitesById() = runTest {
        val source = FakeSnapshotSource(
            alpsLaunches = listOf(
                launch("1001", 7.7986, 46.696),
                launch("1002", 7.75, 46.71),
                launch("1001", 7.7986, 46.696, name = "Duplicate"),
            ),
        )
        val repository = StaticLaunchSiteRepository(source)

        val sites = repository.getLaunchSites(alpsBounds)

        assertEquals(listOf("1001", "1002"), sites.map { it.id })
    }

    @Test
    fun rejectsLaunchesWithInvalidCoordinates() = runTest {
        val source = FakeSnapshotSource(
            alpsLaunches = listOf(
                launch("1001", 7.7986, 46.696),
                launch("bad", 400.0, 900.0),
            ),
        )
        val repository = StaticLaunchSiteRepository(source)

        val sites = repository.getLaunchSites(alpsBounds)

        assertEquals(listOf("1001"), sites.map { it.id })
    }

    @Test
    fun cachesTilesAcrossRequests() = runTest {
        val source = FakeSnapshotSource()
        val repository = StaticLaunchSiteRepository(source)

        repository.getLaunchSites(alpsBounds)
        repository.getLaunchSites(alpsBounds)

        assertEquals(1, source.loadCount(ALPS_TILE))
        assertEquals(1, source.manifestLoads)
    }

    @Test
    fun suppressesConcurrentDuplicateTileRequests() = runTest {
        val gate = CompletableDeferred<Unit>()
        val source = FakeSnapshotSource(tileGate = gate)
        val repository = StaticLaunchSiteRepository(source)

        val first = async { repository.getLaunchSites(alpsBounds) }
        val second = async { repository.getLaunchSites(alpsBounds) }
        testScheduler.advanceUntilIdle()
        gate.complete(Unit)
        val firstResult = first.await()
        val secondResult = second.await()

        assertEquals(1, source.loadCount(ALPS_TILE))
        assertEquals(firstResult.map { it.id }, secondResult.map { it.id })
    }

    @Test
    fun cancelledRequestDoesNotEmptyATileForAConcurrentRequest() = runTest {
        val gate = CompletableDeferred<Unit>()
        val source = FakeSnapshotSource(tileGate = gate)
        val repository = StaticLaunchSiteRepository(source)

        val cancelled = async { repository.getLaunchSites(alpsBounds) }
        testScheduler.advanceUntilIdle()
        val survivor = async { repository.getLaunchSites(alpsBounds) }
        testScheduler.advanceUntilIdle()
        cancelled.cancel()
        testScheduler.advanceUntilIdle()
        gate.complete(Unit)

        assertEquals(listOf("1001", "1002"), survivor.await().map { it.id })
    }

    @Test
    fun limitsResultsToNearestMaxMarkers() = runTest {
        val source = FakeSnapshotSource(
            alpsLaunches = listOf(
                launch("far", 6.10, 46.10),
                launch("near", 7.00, 47.00),
                launch("mid", 6.60, 46.60),
            ),
        )
        val repository = StaticLaunchSiteRepository(source, maxResults = 2)

        val sites = repository.getLaunchSites(
            LaunchSiteBounds(north = 48.0, south = 46.0, west = 6.0, east = 8.0),
        )

        assertEquals(2, sites.size)
        assertTrue(sites.any { it.id == "near" })
        assertTrue(sites.none { it.id == "far" })
    }

    @Test
    fun failedLoad_isEmptyForTheMap_butFailsForTheList_untilItLoads() = runTest {
        val source = FakeSnapshotSource().apply { failsManifest = true }
        val repository = StaticLaunchSiteRepository(source)

        assertTrue(repository.getLaunchSites(alpsBounds).isEmpty())
        assertFailsWith<LaunchSitesUnavailableException> { repository.getLaunchSitesOrFail(alpsBounds) }

        source.failsManifest = false
        source.failsTiles = true
        assertTrue(repository.getLaunchSites(alpsBounds).isEmpty())
        assertFailsWith<LaunchSitesUnavailableException> { repository.getLaunchSitesOrFail(alpsBounds) }

        source.failsTiles = false
        assertEquals(listOf("1001", "1002"), repository.getLaunchSitesOrFail(alpsBounds).map { it.id })
    }

    @Test
    fun areaWithoutTiles_hasNoSites_ratherThanFailing() = runTest {
        val repository = StaticLaunchSiteRepository(FakeSnapshotSource())

        val sites = repository.getLaunchSitesOrFail(LaunchSiteBounds(north = 1.0, south = 0.0, west = 0.0, east = 1.0))

        assertTrue(sites.isEmpty())
    }

    private class FakeSnapshotSource(
        private val alpsLaunches: List<LaunchSiteRecord> = listOf(
            launch("1001", 7.7986, 46.696),
            launch("1002", 7.75, 46.71),
        ),
        private val tileGate: CompletableDeferred<Unit>? = null,
        private val nameIndexFile: LaunchSiteSnapshotFile? = LaunchSiteSnapshotFile(path = "launches/names.tsv"),
        var nameIndexText: () -> String = { NAME_INDEX_TEXT },
        private val localNameIndex: LaunchSiteNameIndex? = null,
        private val manifestGate: CompletableDeferred<Unit>? = null,
    ) : LaunchSiteSnapshotSource {
        var manifestLoads = 0
            private set
        var failsManifest = false
        var failsTiles = false
        var nameIndexLoads = 0
            private set
        private val tileLoads = mutableMapOf<String, Int>()

        fun loadCount(path: String): Int = tileLoads[path] ?: 0

        override suspend fun loadManifest(): LaunchSiteSnapshotManifest {
            manifestLoads++
            if (failsManifest) error("offline")
            manifestGate?.await()
            return LaunchSiteSnapshotManifest(
                schemaVersion = 2,
                launches = LaunchSiteSnapshotSection(names = nameIndexFile, tiles = listOf(
                    LaunchSiteSnapshotTile(
                        path = ALPS_TILE,
                        south = 46.0,
                        west = 6.0,
                        north = 48.0,
                        east = 8.0,
                    ),
                    LaunchSiteSnapshotTile(
                        path = BERLIN_TILE,
                        south = 52.0,
                        west = 12.0,
                        north = 54.0,
                        east = 14.0,
                    ),
                    LaunchSiteSnapshotTile(
                        path = WEST_OF_LINE_TILE,
                        south = -18.0,
                        west = 178.0,
                        north = -16.0,
                        east = 180.0,
                    ),
                    LaunchSiteSnapshotTile(
                        path = EAST_OF_LINE_TILE,
                        south = -18.0,
                        west = -180.0,
                        north = -16.0,
                        east = -178.0,
                    ),
                )),
            )
        }

        override suspend fun loadTile(tile: LaunchSiteSnapshotTile): LaunchSiteTileFile {
            val relativePath = tile.path
            tileLoads[relativePath] = (tileLoads[relativePath] ?: 0) + 1
            tileGate?.await()
            if (failsTiles) error("offline")
            val launches = when (relativePath) {
                ALPS_TILE -> alpsLaunches
                BERLIN_TILE -> listOf(launch("2001", 13.24, 52.49))
                WEST_OF_LINE_TILE -> listOf(launch("3001", 179.5, -16.85), launch("3002", 179.9, -16.85))
                EAST_OF_LINE_TILE -> listOf(launch("4001", -179.95, -16.85))
                else -> emptyList()
            }
            return LaunchSiteTileFile(launches)
        }

        override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? {
            nameIndexLoads++
            return manifest?.launches?.names?.let { LaunchSiteNameIndex.parse(nameIndexText()) }
        }

        override suspend fun loadLocalNameIndex(): LaunchSiteNameIndex? = localNameIndex
    }

    @Test
    fun aLocalNameIndexAnswersWithoutWaitingForAHangingManifest() = runTest {
        val local = LaunchSiteNameIndex.parse(NAME_INDEX_TEXT)
        val source = FakeSnapshotSource(localNameIndex = local, manifestGate = CompletableDeferred())

        assertSame(local, StaticLaunchSiteRepository(source).getNameIndex())
        assertEquals(0, source.manifestLoads, "the manifest is not awaited")
        assertEquals(0, source.nameIndexLoads)
    }

    @Test
    fun readsTheNameIndexTheManifestNamesOnlyWhenAsked() = runTest {
        val source = FakeSnapshotSource()
        val repository = StaticLaunchSiteRepository(source)

        repository.getLaunchSites(alpsBounds)
        assertEquals(0, source.nameIndexLoads, "the map alone does not load the index")

        assertEquals(listOf("Beatenberg"), repository.getNameIndex()?.entries?.map { it.name })
        source.nameIndexText = { "not an index" }
        assertNull(repository.getNameIndex(), "a file of another format is no index")
    }

    @Test
    fun aSnapshotWithoutNameIndexGivesNone() = runTest {
        val source = FakeSnapshotSource(nameIndexFile = null)

        assertNull(StaticLaunchSiteRepository(source).getNameIndex())
        assertEquals(1, source.nameIndexLoads, "the source decides, it may have a local copy")
    }

    private companion object {
        const val NAME_INDEX_TEXT = "#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
            "1001\t46.696\t7.7986\tch\tBeatenberg\n"
        const val ALPS_TILE = "launches/68/93.json"
        const val BERLIN_TILE = "launches/71/96.json"
        const val WEST_OF_LINE_TILE = "launches/36/179.json"
        const val EAST_OF_LINE_TILE = "launches/36/0.json"
        val alpsBounds = LaunchSiteBounds(north = 47.0, south = 46.0, west = 7.0, east = 8.0)

        fun launch(
            id: String,
            longitude: Double,
            latitude: Double,
            name: String = "Site $id",
        ): LaunchSiteRecord = LaunchSiteRecord(id = id, name = name, lat = latitude, lon = longitude)
    }
}
