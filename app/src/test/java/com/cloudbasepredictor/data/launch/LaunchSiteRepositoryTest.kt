package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.ParaglidingEarthFeatureCollection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class LaunchSiteRepositoryTest {
    @Test
    fun getLaunchSites_launchSitesDisabled_doesNotReadSnapshot() = runBlocking {
        val source = CountingSnapshotSource()
        val repository = DefaultLaunchSiteRepository(
            snapshotRepository = StaticLaunchSiteRepository(source),
            launchSiteDisplayRepository = FakeLaunchSiteDisplayRepository(showLaunchSites = false),
            ioDispatcher = Dispatchers.Unconfined,
        )

        val sites = repository.getLaunchSites(testBounds)

        assertEquals(0, sites.size)
        assertEquals(0, source.manifestLoads)
    }

    @Test
    fun manifestLoad_hidesOnlyExceptions() {
        fun load(failure: Throwable) = runBlocking {
            StaticLaunchSiteRepository(FailingSnapshotSource(manifestFailure = failure)).getLaunchSites(testBounds)
        }

        assertEquals(0, load(IOException("offline")).size)
        assertThrows(OutOfMemoryError::class.java) { load(OutOfMemoryError("test")) }
    }

    @Test
    fun tileLoad_hidesOnlyExceptions() {
        fun load(failure: Throwable) = runBlocking {
            StaticLaunchSiteRepository(FailingSnapshotSource(tileFailure = failure)).getLaunchSites(testBounds)
        }

        assertEquals(0, load(IOException("offline")).size)
        assertThrows(OutOfMemoryError::class.java) { load(OutOfMemoryError("test")) }
        assertThrows(LinkageError::class.java) { load(LinkageError("test")) }
    }

    private class FailingSnapshotSource(
        private val manifestFailure: Throwable? = null,
        private val tileFailure: Throwable? = null,
    ) : LaunchSiteSnapshotSource {
        override suspend fun loadManifest(): LaunchSiteSnapshotManifest {
            manifestFailure?.let { throw it }
            val tile = LaunchSiteSnapshotTile(path = "tile", south = 44.0, west = 4.0, north = 46.0, east = 8.0)
            return LaunchSiteSnapshotManifest(tiles = listOf(tile))
        }

        override suspend fun loadTile(tile: LaunchSiteSnapshotTile): ParaglidingEarthFeatureCollection =
            throw checkNotNull(tileFailure)

        override suspend fun loadNameIndex(file: LaunchSiteNameIndexFile?): LaunchSiteNameIndex? =
            error("Not used by this test")
    }

    private class FakeLaunchSiteDisplayRepository(
        showLaunchSites: Boolean,
    ) : LaunchSiteDisplayRepository {
        private val mutableShowLaunchSites = MutableStateFlow(showLaunchSites)

        override val showLaunchSites: StateFlow<Boolean> = mutableShowLaunchSites.asStateFlow()

        override fun setShowLaunchSites(showLaunchSites: Boolean) {
            mutableShowLaunchSites.value = showLaunchSites
        }
    }

    private class CountingSnapshotSource : LaunchSiteSnapshotSource {
        var manifestLoads = 0

        override suspend fun loadManifest(): LaunchSiteSnapshotManifest {
            manifestLoads++
            return LaunchSiteSnapshotManifest()
        }

        override suspend fun loadTile(tile: LaunchSiteSnapshotTile): ParaglidingEarthFeatureCollection =
            ParaglidingEarthFeatureCollection()

        override suspend fun loadNameIndex(file: LaunchSiteNameIndexFile?): LaunchSiteNameIndex? =
            error("Not used by this test")
    }

    private companion object {
        val testBounds = LaunchSiteBounds(
            south = 45.0,
            west = 5.75,
            north = 45.5,
            east = 6.25,
        )
    }
}
