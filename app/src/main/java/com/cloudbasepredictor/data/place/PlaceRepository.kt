package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.SavedPlaceDao
import com.cloudbasepredictor.data.local.SavedPlaceEntity
import com.cloudbasepredictor.di.ApplicationScope
import com.cloudbasepredictor.di.IoDispatcher
import com.cloudbasepredictor.model.SavedPlace
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

interface PlaceRepository {
    val selectedPlace: StateFlow<SavedPlace?>

    fun observeSavedPlaces(): Flow<List<SavedPlace>>

    fun observeFavoritePlaces(): Flow<List<SavedPlace>>

    suspend fun saveAndSelectPlace(place: SavedPlace)

    /** Returns false when the change could not be stored; the favorites are then unchanged. */
    suspend fun saveFavorite(placeId: String, name: String): Boolean

    /** Returns false when the change could not be stored; the favorites are then unchanged. */
    suspend fun saveFavoritePlace(place: SavedPlace): Boolean

    /** Returns false when the change could not be stored; the favorites are then unchanged. */
    suspend fun deleteFavorite(placeId: String): Boolean

    suspend fun selectPlace(place: SavedPlace)
}

@SingleIn(AppScope::class)
class DefaultPlaceRepository @Inject constructor(
    private val savedPlaceDao: SavedPlaceDao,
    private val favoritePlacesBackupStore: FavoritePlacesBackupStore,
    private val databaseErrorManager: DatabaseErrorManager,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope applicationScope: CoroutineScope,
) : PlaceRepository {
    private val mutableSelectedPlace = MutableStateFlow<SavedPlace?>(null)

    // Serializes the restore and every favorites change with its backup mirror.
    private val favoritesMutex = Mutex()

    /**
     * True once every backup favorite is in the database. Until then the database may miss
     * favorites, so it must never replace the backup. Guarded by [favoritesMutex].
     */
    private var restoredFromBackup = false
    private val restoreJob: Job = applicationScope.launch {
        favoritesMutex.withLock { restoredFromBackup = restoreFavoritePlacesFromBackup() }
    }

    override val selectedPlace: StateFlow<SavedPlace?> = mutableSelectedPlace.asStateFlow()

    override fun observeSavedPlaces(): Flow<List<SavedPlace>> {
        return savedPlaceDao.observeSavedPlaces().map { entities ->
            entities.map(SavedPlaceEntity::toDomainModel)
        }.catch { error -> emitBackupFavorites(error) }
    }

    override fun observeFavoritePlaces(): Flow<List<SavedPlace>> {
        return savedPlaceDao.observeFavoritePlaces().map { entities ->
            entities.map(SavedPlaceEntity::toDomainModel)
        }.catch { error -> emitBackupFavorites(error) }
    }

    override suspend fun saveAndSelectPlace(place: SavedPlace) = withContext(ioDispatcher) {
        val existing = savedPlaceDao.findById(place.id)
        if (existing != null) {
            mutableSelectedPlace.value = existing.toDomainModel()
        } else {
            savedPlaceDao.upsert(
                SavedPlaceEntity(
                    id = place.id,
                    name = place.name,
                    latitude = place.latitude,
                    longitude = place.longitude,
                    isFavorite = false,
                )
            )
            mutableSelectedPlace.value = place
        }
    }

    override suspend fun saveFavorite(placeId: String, name: String): Boolean =
        updateFavorite("save favorite") {
            val existing = savedPlaceDao.findById(placeId) ?: return@updateFavorite null
            existing.copy(name = name, isFavorite = true).also { savedPlaceDao.upsert(it) }
        }

    override suspend fun saveFavoritePlace(place: SavedPlace): Boolean =
        updateFavorite("save favorite place") {
            place.toFavoriteEntity().also { savedPlaceDao.upsert(it) }
        }

    override suspend fun deleteFavorite(placeId: String): Boolean =
        updateFavorite("delete favorite") {
            val existing = savedPlaceDao.findById(placeId) ?: return@updateFavorite null
            val lat = String.format(Locale.US, "%.4f", existing.latitude)
            val lon = String.format(Locale.US, "%.4f", existing.longitude)
            existing.copy(name = "$lat, $lon", isFavorite = false).also { savedPlaceDao.upsert(it) }
        }

    /**
     * Runs one favorites change against the database and mirrors it into the backup.
     * [write] returns the stored row, or null when there was nothing to change. A database
     * failure is reported as false; the backup is touched only after the row was stored, so
     * it never holds a change the database rejected. The write and its mirror run to the
     * end even if the caller is cancelled, so a stored row always reaches the backup.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun updateFavorite(
        action: String,
        write: suspend () -> SavedPlaceEntity?,
    ): Boolean = withContext(ioDispatcher + NonCancellable) {
        restoreJob.join()
        favoritesMutex.withLock {
            if (!restoredFromBackup) restoredFromBackup = restoreFavoritePlacesFromBackup()
            val updated = try {
                write() ?: return@withLock true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Failed to %s", action)
                databaseErrorManager.reportError(e)
                return@withLock false
            }
            syncFavoritePlacesToBackup(updated.toDomainModel())
            if (mutableSelectedPlace.value?.id == updated.id) {
                mutableSelectedPlace.value = updated.toDomainModel()
            }
            true
        }
    }

    override suspend fun selectPlace(place: SavedPlace) {
        mutableSelectedPlace.value = place
    }

    /** The query failed; the flow ends with the favorites from the backup instead of failing the screen. */
    private suspend fun FlowCollector<List<SavedPlace>>.emitBackupFavorites(error: Throwable) {
        if (error is Error) throw error
        Timber.e(error, "Saved places unavailable; showing favorites from the backup")
        databaseErrorManager.reportError(error)
        emit(favoritePlacesBackupStore.readFavoritePlaces())
    }

    /** Returns false when the database did not take every backup favorite. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun restoreFavoritePlacesFromBackup(): Boolean = withContext(ioDispatcher) {
        try {
            favoritePlacesBackupStore.readFavoritePlaces().forEach { place ->
                savedPlaceDao.upsert(place.toFavoriteEntity())
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Restoring favorites from the backup failed")
            databaseErrorManager.reportError(e)
            false
        }
    }

    /**
     * Mirrors all database favorites into the backup once the restore succeeded. Before
     * that, or if the favorites cannot be read back, only the [changed] place is applied to
     * the backup, so favorites missing from the database are never dropped from it.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun syncFavoritePlacesToBackup(changed: SavedPlace) {
        val favorites = if (restoredFromBackup) {
            try {
                savedPlaceDao.getFavoritePlaces().map(SavedPlaceEntity::toDomainModel)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Favorites unreadable after a change; updating the backup with that change only")
                databaseErrorManager.reportError(e)
                null
            }
        } else {
            null
        }
        if (favorites != null) {
            favoritePlacesBackupStore.saveFavoritePlaces(favorites)
        } else {
            favoritePlacesBackupStore.updateFavoritePlaces { places ->
                val others = places.filterNot { it.id == changed.id }
                if (changed.isFavorite) others + changed else others
            }
        }
    }
}

private fun SavedPlaceEntity.toDomainModel(): SavedPlace {
    return SavedPlace(
        id = id,
        name = name,
        latitude = latitude,
        longitude = longitude,
        isFavorite = isFavorite,
    )
}

private fun SavedPlace.toFavoriteEntity(): SavedPlaceEntity {
    return SavedPlaceEntity(
        id = id,
        name = name,
        latitude = latitude,
        longitude = longitude,
        isFavorite = true,
    )
}
