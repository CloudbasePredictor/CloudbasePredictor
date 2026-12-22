package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.data.local.SavedPlaceDao
import com.cloudbasepredictor.data.local.SavedPlaceEntity
import com.cloudbasepredictor.di.DispatcherModule
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceRepositoryDatabaseFailureTest {

    @Test
    fun unusableDatabase_startsWithFavoritesFromBackup() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), Json)
        val favorite = SavedPlace.fromCoordinates(latitude = 47.66, longitude = 11.52)
            .copy(name = "Brauneck", isFavorite = true)
        backupStore.saveFavoritePlaces(listOf(favorite))

        // The restore job fails on the application scope; it must be logged, not crash the app.
        val repository = DefaultPlaceRepository(
            savedPlaceDao = FailingSavedPlaceDao(),
            favoritePlacesBackupStore = backupStore,
            ioDispatcher = dispatcher,
            applicationScope = DispatcherModule.provideApplicationScope(dispatcher),
        )
        advanceUntilIdle()

        assertEquals(listOf(favorite), repository.observeFavoritePlaces().first())
    }

    @Test
    fun failingFavoriteWrites_returnFalseAndKeepBackup() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), Json)
        backupStore.saveFavoritePlaces(listOf(BRAUNECK))
        val repository = repository(FailingSavedPlaceDao(), backupStore, dispatcher)

        assertFalse(repository.saveFavoritePlace(WANK))
        assertFalse(repository.saveFavorite(WANK.id, "Wank"))
        assertFalse(repository.deleteFavorite(BRAUNECK.id))

        assertEquals(listOf(BRAUNECK), backupStore.readFavoritePlaces())
    }

    @Test
    fun favoritesUnreadableAfterWrite_backupGetsTheStoredChange() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), Json)
        backupStore.saveFavoritePlaces(listOf(BRAUNECK))
        val dao = WriteOnlySavedPlaceDao()
        val repository = repository(dao, backupStore, dispatcher)

        assertTrue(repository.saveFavoritePlace(WANK))
        assertEquals(listOf(BRAUNECK, WANK), backupStore.readFavoritePlaces())

        assertTrue(repository.deleteFavorite(BRAUNECK.id))
        assertEquals(listOf(WANK), backupStore.readFavoritePlaces())
        assertEquals(false, dao.rows.getValue(BRAUNECK.id).isFavorite)
    }

    private fun TestScope.repository(
        dao: SavedPlaceDao,
        backupStore: FavoritePlacesBackupStore,
        dispatcher: TestDispatcher,
    ) = DefaultPlaceRepository(
        savedPlaceDao = dao,
        favoritePlacesBackupStore = backupStore,
        ioDispatcher = dispatcher,
        applicationScope = DispatcherModule.provideApplicationScope(dispatcher),
    ).also { advanceUntilIdle() }

    /** Writes and lookups work, but the favorites query fails. */
    private class WriteOnlySavedPlaceDao : SavedPlaceDao {
        val rows = linkedMapOf<String, SavedPlaceEntity>()

        override fun observeSavedPlaces(): Flow<List<SavedPlaceEntity>> = flow { emit(rows.values.toList()) }

        override fun observeFavoritePlaces(): Flow<List<SavedPlaceEntity>> =
            flow { emit(rows.values.filter { it.isFavorite }) }

        override suspend fun getFavoritePlaces(): List<SavedPlaceEntity> = throw IllegalStateException("disk I/O")

        override suspend fun findById(id: String): SavedPlaceEntity? = rows[id]

        override suspend fun upsert(place: SavedPlaceEntity) {
            rows[place.id] = place
        }

        override suspend fun deleteById(id: String) {
            rows.remove(id)
        }
    }

    private companion object {
        val BRAUNECK = SavedPlace.fromCoordinates(latitude = 47.66, longitude = 11.52)
            .copy(name = "Brauneck", isFavorite = true)
        val WANK = SavedPlace.fromCoordinates(latitude = 47.51, longitude = 11.14)
            .copy(name = "Wank", isFavorite = true)
    }

    private class FailingSavedPlaceDao : SavedPlaceDao {
        private fun failure() = IllegalStateException("database is locked")

        override fun observeSavedPlaces(): Flow<List<SavedPlaceEntity>> = flow { throw failure() }

        override fun observeFavoritePlaces(): Flow<List<SavedPlaceEntity>> = flow { throw failure() }

        override suspend fun getFavoritePlaces(): List<SavedPlaceEntity> = throw failure()

        override suspend fun findById(id: String): SavedPlaceEntity? = throw failure()

        override suspend fun upsert(place: SavedPlaceEntity) = throw failure()

        override suspend fun deleteById(id: String) = throw failure()
    }
}
