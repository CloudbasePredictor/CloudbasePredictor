package com.cloudbasepredictor.ui

import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.local.AppDatabase
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.SavedPlaceEntity
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.place.DefaultPlaceRepository
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.NOW
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.ReadyForecasts
import com.cloudbasepredictor.ui.screens.forecast.ForecastViewModelFixtures.forecastViewModel
import com.cloudbasepredictor.ui.screens.map.MapViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A new name of a favorite, given in the list of places of the map or of the forecast, down to the database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class RenameFavoriteTest {
    private val viewModels = ViewModelStore()
    private val mainDispatcher = StandardTestDispatcher()
    private val backup = FavoritePlacesBackupStore(FakeSharedPreferences(), Json)
    private val database =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCoroutineContext(mainDispatcher)
            .build()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        viewModels.clear()
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun onTheMap_theFavoriteKeepsItsPlaceUnderTheNewName() = assertRenamed { repository ->
        MapViewModel(
            placeRepository = repository,
            userPreferences = userPreferences(FakeSharedPreferences()),
            launchSiteRepository = object : LaunchSiteRepository {
                override fun translations(language: String) = emptyFlow<Nothing>()
                override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = emptyList<ParaglidingLaunchSite>()
            },
            mapCameraStore = object : MapCameraStore {
                override fun read(): MapCameraPosition? = null
                override fun write(position: MapCameraPosition) = Unit
                override fun clear() = Unit
            },
            sharedFavoritesInbox = SharedFavoritesInbox(),
            recentPlacesStore = RecentPlacesStore(InMemoryKeyValueStorage()) { NOW },
            launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
            deviceLocationState = DeviceLocationState(),
            networkConnection = NetworkConnection { flowOf(true) },
            placeSearch = object : PlaceSearch {
                override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) =
                    emptyFlow<PlaceSearchState>()
            },
        ).also { viewModels.put("map", it) }::renameFavorite
    }

    @Test
    fun onTheForecast_theFavoriteKeepsItsPlaceUnderTheNewName() = assertRenamed { repository ->
        forecastViewModel(repository = ReadyForecasts, clock = { NOW }, placeRepository = repository)
            .also { viewModels.put("forecast", it) }::renameFavorite
    }

    private fun assertRenamed(rename: (DefaultPlaceRepository) -> (SavedPlace, String) -> Unit) =
        runTest(mainDispatcher) {
            val repository = repository()
            repository.saveFavoritePlace(BRAUNECK)
            repository.saveFavoritePlace(WALLBERG)

            rename(repository)(BRAUNECK, "Brauneck Süd")
            advanceUntilIdle()

            val expected = listOf(BRAUNECK.copy(name = "Brauneck Süd"), WALLBERG)
            assertEquals(expected.map { it.toRow() }, database.savedPlaceDao().getFavoritePlaces())
            // The copy that a new phone is restored from.
            assertEquals(expected, backup.readFavoritePlaces())
        }

    private fun TestScope.repository() = DefaultPlaceRepository(
        savedPlaceDao = database.savedPlaceDao(),
        favoritePlacesBackupStore = backup,
        databaseErrorManager = DatabaseErrorManager(
            ApplicationProvider.getApplicationContext(),
            FakeSharedPreferences(),
        ),
        ioDispatcher = mainDispatcher,
        applicationScope = backgroundScope,
    )

    private fun SavedPlace.toRow() = SavedPlaceEntity(id, name, latitude, longitude, isFavorite)

    private companion object {
        val BRAUNECK = SavedPlace.fromCoordinates(latitude = 47.66, longitude = 11.52)
            .copy(name = "Brauneck", isFavorite = true)
        val WALLBERG = SavedPlace.fromCoordinates(latitude = 47.67, longitude = 11.79)
            .copy(name = "Wallberg", isFavorite = true)
    }
}
