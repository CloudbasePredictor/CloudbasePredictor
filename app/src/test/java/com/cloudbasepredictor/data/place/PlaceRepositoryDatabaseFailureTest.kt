package com.cloudbasepredictor.data.place

import android.content.ContextWrapper
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.SavedPlaceDao
import com.cloudbasepredictor.data.local.SavedPlaceEntity
import com.cloudbasepredictor.di.DispatcherModule
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaceRepositoryDatabaseFailureTest {
    private val backupStore = FavoritePlacesBackupStore(FakeSharedPreferences(), Json)
    private val errors = DatabaseErrorManager(ContextWrapper(null), FakeSharedPreferences())

    @Test
    fun unusableDatabase_startsWithFavoritesFromBackup() = runTest {
        backupStore.saveFavoritePlaces(listOf(BRAUNECK))

        // The restore fails on the application scope; it must be logged, not crash the app.
        val repository = repository(FailingSavedPlaceDao(), StandardTestDispatcher(testScheduler))

        assertEquals(listOf(BRAUNECK), repository.observeFavoritePlaces().first())
        assertFalse("Favorites failures are database failures", errors.isCacheAvailable)
    }

    @Test
    fun outOfMemoryErrorInTheFavoritesQuery_isNotHiddenByTheBackup() {
        val dao = object : SavedPlaceDao by InMemorySavedPlaceDao() {
            override fun observeFavoritePlaces(): Flow<List<SavedPlaceEntity>> =
                flow { throw OutOfMemoryError("test") }
        }

        assertThrows(OutOfMemoryError::class.java) {
            runTest {
                repository(dao, StandardTestDispatcher(testScheduler)).observeFavoritePlaces().first()
            }
        }
    }

    @Test
    fun failingFavoriteWrites_returnFalseAndKeepBackup() = runTest {
        backupStore.saveFavoritePlaces(listOf(BRAUNECK))
        val repository = repository(FailingSavedPlaceDao(), StandardTestDispatcher(testScheduler))

        assertFalse(repository.saveFavoritePlace(WANK))
        assertFalse(repository.saveFavorite(WANK.id, "Wank"))
        assertFalse(repository.deleteFavorite(BRAUNECK.id))

        assertEquals(listOf(BRAUNECK), backupStore.readFavoritePlaces())
    }

    @Test
    fun favoritesUnreadableAfterWrite_backupGetsTheStoredChange() = runTest {
        backupStore.saveFavoritePlaces(listOf(BRAUNECK))
        val dao = InMemorySavedPlaceDao().apply { failFavoritesQuery = true }
        val repository = repository(dao, StandardTestDispatcher(testScheduler))

        assertTrue(repository.saveFavoritePlace(WANK))
        assertEquals(listOf(BRAUNECK, WANK), backupStore.readFavoritePlaces())

        assertTrue(repository.deleteFavorite(BRAUNECK.id))
        assertEquals(listOf(WANK), backupStore.readFavoritePlaces())
        assertEquals(false, dao.rows.getValue(BRAUNECK.id).isFavorite)
    }

    @Test
    fun failedRestore_thenSuccessfulWrite_keepsUnrestoredFavoritesInBackup() = runTest {
        backupStore.saveFavoritePlaces(listOf(BRAUNECK, KAMPENWAND))
        // The first restore and its retry before the write both fail on the first row.
        val dao = InMemorySavedPlaceDao().apply { failingUpserts = 2 }
        val repository = repository(dao, StandardTestDispatcher(testScheduler))

        assertTrue(repository.saveFavoritePlace(WANK))

        assertEquals(listOf(WANK.id), dao.rows.keys.toList())
        assertEquals(listOf(BRAUNECK, KAMPENWAND, WANK), backupStore.readFavoritePlaces())
    }

    @Test
    fun failedRestore_isRetriedBeforeTheNextWrite() = runTest {
        backupStore.saveFavoritePlaces(listOf(BRAUNECK))
        val dao = InMemorySavedPlaceDao().apply { failingUpserts = 1 }
        val repository = repository(dao, StandardTestDispatcher(testScheduler))

        assertTrue(repository.saveFavoritePlace(WANK))

        assertEquals(setOf(BRAUNECK.id, WANK.id), dao.rows.keys)
        assertEquals(listOf(BRAUNECK, WANK), backupStore.readFavoritePlaces())
    }

    @Test
    fun cancelledCaller_stillMirrorsTheStoredFavorite() = runTest {
        val dao = InMemorySavedPlaceDao()
        val repository = repository(dao, StandardTestDispatcher(testScheduler))
        val upsertGate = CompletableDeferred<Unit>()
        dao.upsertGate = upsertGate

        val caller = launch { repository.saveFavoritePlace(WANK) }
        advanceUntilIdle()
        caller.cancel()
        upsertGate.complete(Unit)
        advanceUntilIdle()

        assertTrue(caller.isCancelled)
        assertEquals(listOf(WANK.id), dao.rows.keys.toList())
        assertEquals(listOf(WANK), backupStore.readFavoritePlaces())
    }

    private fun TestScope.repository(dao: SavedPlaceDao, dispatcher: TestDispatcher) = DefaultPlaceRepository(
        savedPlaceDao = dao,
        favoritePlacesBackupStore = backupStore,
        databaseErrorManager = errors,
        ioDispatcher = dispatcher,
        applicationScope = DispatcherModule.provideApplicationScope(dispatcher),
    ).also { advanceUntilIdle() }

    private class InMemorySavedPlaceDao : SavedPlaceDao {
        val rows = linkedMapOf<String, SavedPlaceEntity>()
        var failFavoritesQuery = false
        var failingUpserts = 0
        var upsertGate: CompletableDeferred<Unit>? = null

        override fun observeSavedPlaces(): Flow<List<SavedPlaceEntity>> = flow { emit(rows.values.toList()) }

        override fun observeFavoritePlaces(): Flow<List<SavedPlaceEntity>> =
            flow { emit(rows.values.filter { it.isFavorite }) }

        override suspend fun getFavoritePlaces(): List<SavedPlaceEntity> {
            if (failFavoritesQuery) throw IllegalStateException("disk I/O")
            return rows.values.filter { it.isFavorite }
        }

        override suspend fun findById(id: String): SavedPlaceEntity? = rows[id]

        override suspend fun upsert(place: SavedPlaceEntity) {
            if (failingUpserts > 0) {
                failingUpserts -= 1
                throw IllegalStateException("database or disk is full")
            }
            rows[place.id] = place
            // Room commits before the caller resumes; a cancelled caller resumes with an exception.
            upsertGate?.await()
        }

        override suspend fun deleteById(id: String) {
            rows.remove(id)
        }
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

    private companion object {
        val BRAUNECK = SavedPlace.fromCoordinates(latitude = 47.66, longitude = 11.52)
            .copy(name = "Brauneck", isFavorite = true)
        val KAMPENWAND = SavedPlace.fromCoordinates(latitude = 47.75, longitude = 12.35)
            .copy(name = "Kampenwand", isFavorite = true)
        val WANK = SavedPlace.fromCoordinates(latitude = 47.51, longitude = 11.14)
            .copy(name = "Wank", isFavorite = true)
    }
}
