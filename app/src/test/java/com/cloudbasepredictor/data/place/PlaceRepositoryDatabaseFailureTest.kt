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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
