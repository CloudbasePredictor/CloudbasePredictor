package com.cloudbasepredictor.di

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.datasource.InMemoryDataSourceRepository
import com.cloudbasepredictor.data.launch.DefaultLaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteName
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSection
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotAttribution
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSource
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.remote.OpenMeteoGeocodingDataSource
import com.cloudbasepredictor.data.launch.LaunchSiteTileFile
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.data.search.TownSearchStatus
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

/** The owner rules that live in [NetworkModule.providePlaceSearch], not in the search itself. */
class PlaceSearchWiringTest {
    private var geocoderRequests = 0
    private val geocoding = OpenMeteoGeocodingDataSource(
        createCloudbaseHttpClient(
            MockEngine {
                geocoderRequests++
                respond("""{"results":[]}""", headers = headersOf(HttpHeaders.ContentType, "application/json"))
            },
            Json { ignoreUnknownKeys = true },
        ),
    )
    private val snapshot = StaticLaunchSiteRepository(LocalIndexSource)
    private val dataSource = InMemoryDataSourceRepository()

    @Test
    fun townsAreAskedOnlyWithRealData() = runBlocking {
        val asked = DataSourcePreference.entries.associateWith { preference ->
            dataSource.setPreference(preference)
            geocoderRequests = 0
            search("brauneck").towns to geocoderRequests
        }

        assertEquals(TownSearchStatus.READY to 1, asked[DataSourcePreference.REAL])
        assertEquals(TownSearchStatus.OFF to 0, asked[DataSourcePreference.SIMULATED])
        assertEquals(TownSearchStatus.OFF to 0, asked[DataSourcePreference.FAKE])
    }

    @Test
    fun searchFindsLaunchSitesTheMapHides() = runBlocking {
        val map = DefaultLaunchSiteRepository(snapshot, hiddenLaunchSites(), Dispatchers.Unconfined)

        assertEquals(emptyList<Any>(), map.getLaunchSites(LaunchSiteBounds(48.0, 47.0, 11.0, 12.0)))
        assertEquals(listOf("Brauneck"), search("brauneck").results.map { it.name })
    }

    private suspend fun search(text: String) = NetworkModule.providePlaceSearch(
        placeRepository = NoFavorites,
        launchSiteSnapshotRepository = snapshot,
        geocoding = geocoding,
        dataSourceRepository = dataSource,
        ioDispatcher = Dispatchers.Default,
    ).results(flowOf(text)).last()

    private object LocalIndexSource : LaunchSiteSnapshotSource {
        override suspend fun loadManifest() = LaunchSiteSnapshotManifest(
            launches = LaunchSiteSnapshotSection(
                tiles = listOf(
                    LaunchSiteSnapshotTile("launches/1/1.json", south = 47.0, west = 11.0, north = 48.0, east = 12.0),
                ),
            ),
        )

        override suspend fun loadTile(tile: LaunchSiteSnapshotTile) = LaunchSiteTileFile(emptyList())

        override suspend fun loadNameIndex(manifest: LaunchSiteSnapshotManifest?): LaunchSiteNameIndex? = null

        override suspend fun loadLocalNameIndex() = LaunchSiteNameIndex.of(
            listOf(LaunchSiteName("1", "Brauneck", 47.66, 11.52, "de")),
            LaunchSiteSnapshotAttribution("ParaglidingEarth", "CC BY-SA 3.0"),
        )
    }

    private fun hiddenLaunchSites() = userPreferences(FakeSharedPreferences()).apply { setShowLaunchSites(false) }

    private object NoFavorites : PlaceRepository {
        override fun observeFavoritePlaces() = flowOf(emptyList<SavedPlace>())

        override suspend fun saveFavoritePlace(place: SavedPlace) = false

        override suspend fun deleteFavorite(placeId: String) = false
    }
}
