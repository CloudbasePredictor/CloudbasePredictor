package com.cloudbasepredictor.data.place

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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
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
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope applicationScope: CoroutineScope,
) : PlaceRepository {
    private val mutableSelectedPlace = MutableStateFlow<SavedPlace?>(null)
    private val restoreJob: Job = applicationScope.launch {
        restoreFavoritePlacesFromBackup()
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
     * failure is logged and reported as false; the backup is touched only after the row
     * was stored, so it never holds a change the database rejected.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun updateFavorite(
        action: String,
        write: suspend () -> SavedPlaceEntity?,
    ): Boolean = withContext(ioDispatcher) {
        restoreJob.join()
        val updated = try {
            write() ?: return@withContext true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Failed to %s", action)
            return@withContext false
        }
        syncFavoritePlacesToBackup(updated.toDomainModel())
        if (mutableSelectedPlace.value?.id == updated.id) {
            mutableSelectedPlace.value = updated.toDomainModel()
        }
        true
    }

    override suspend fun selectPlace(place: SavedPlace) {
        mutableSelectedPlace.value = place
    }

    /** The query failed; the flow ends with the favorites from the backup instead of failing the screen. */
    private suspend fun FlowCollector<List<SavedPlace>>.emitBackupFavorites(error: Throwable) {
        Timber.e(error, "Saved places unavailable; showing favorites from the backup")
        emit(favoritePlacesBackupStore.readFavoritePlaces())
    }

    private suspend fun restoreFavoritePlacesFromBackup() = withContext(ioDispatcher) {
        favoritePlacesBackupStore.readFavoritePlaces().forEach { place ->
            savedPlaceDao.upsert(place.toFavoriteEntity())
        }
    }

    /**
     * Mirrors all database favorites into the backup. If they cannot be read back, the
     * [changed] place alone is applied to the backup, so it still matches the stored row.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun syncFavoritePlacesToBackup(changed: SavedPlace) {
        val favorites = try {
            savedPlaceDao.getFavoritePlaces().map(SavedPlaceEntity::toDomainModel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Favorites unreadable after a change; updating the backup with that change only")
            favoritePlacesBackupStore.updateFavoritePlaces { places ->
                val others = places.filterNot { it.id == changed.id }
                if (changed.isFavorite) others + changed else others
            }
            return
        }
        favoritePlacesBackupStore.saveFavoritePlaces(favorites)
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
