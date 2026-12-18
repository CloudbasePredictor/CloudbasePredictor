package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.ParaglidingEarthFeatureCollection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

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
