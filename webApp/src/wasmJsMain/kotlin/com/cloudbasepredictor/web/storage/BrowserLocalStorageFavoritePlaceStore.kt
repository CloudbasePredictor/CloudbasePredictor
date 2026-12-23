@file:Suppress("ComplexCondition", "ReturnCount")

package com.cloudbasepredictor.web.storage

import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.web.favorites.WebFavoritePlaceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Storage

const val DEFAULT_FAVORITES_STORAGE_KEY = "cbp.kmp.favorites"

private const val FAVORITES_SCHEMA_VERSION = 1
private const val LEGACY_FAVORITES_STORAGE_KEY = "cbp.favorites.v1"

/**
 * Browser favorite store backed by a dedicated schema-versioned localStorage document. Every change
 * starts from the stored list, so that two open tabs do not overwrite each other's favorites.
 */
class BrowserLocalStorageFavoritePlaceStore(
    private val storageKey: String = DEFAULT_FAVORITES_STORAGE_KEY,
    private val legacyFavoritesKey: String = LEGACY_FAVORITES_STORAGE_KEY,
    private val storage: Storage? = browserLocalStorageOrNull(),
) : WebFavoritePlaceStore {
    private var durableAvailable = storage != null
    private val places = MutableStateFlow(loadInitialPlaces())

    override val isDurable: Boolean
        get() = durableAvailable

    override fun observeAll(): Flow<List<SavedPlace>> = places

    override suspend fun readAll(): List<SavedPlace> = places.value

    override suspend fun findById(placeId: String): SavedPlace? {
        return places.value.firstOrNull { it.id == placeId }
    }

    override suspend fun upsert(place: SavedPlace) {
        val favorite = place.copy(isFavorite = true)
        update { saved ->
            // A renamed favorite keeps its place in the list; a new one goes first.
            if (saved.any { it.id == favorite.id }) {
                saved.map { if (it.id == favorite.id) favorite else it }
            } else {
                listOf(favorite) + saved
            }
        }
    }

    override suspend fun delete(placeId: String) = update { saved -> saved.filterNot { it.id == placeId } }

    /** Shows what another tab has changed. [key] is that of the `storage` event; null means all keys. */
    fun onStorageChanged(key: String?) {
        if (key == null || key == storageKey) places.value = readStoredPlaces()
    }

    private fun update(change: (List<SavedPlace>) -> List<SavedPlace>) {
        val updated = change(readStoredPlaces())
        places.value = updated
        if (durableAvailable) durableAvailable = writeAndVerify(updated)
    }

    /** The stored favorites, or those of this session once the browser does not keep them. */
    private fun readStoredPlaces(): List<SavedPlace> {
        if (!durableAvailable) return places.value
        return try {
            storage?.getItemSafely(storageKey)?.let(::readFavorites).orEmpty()
        } catch (_: BrowserStorageException) {
            durableAvailable = false
            places.value
        }
    }

    private fun loadInitialPlaces(): List<SavedPlace> {
        val availableStorage = storage ?: return emptyList()
        val legacyRaw = try {
            availableStorage.getItemSafely(storageKey)?.let { raw ->
                val saved = readFavorites(raw)
                if (durableAvailable) availableStorage.removeVerifiedLegacyKey(legacyFavoritesKey)
                return saved
            }
            availableStorage.getItemSafely(legacyFavoritesKey)
        } catch (_: BrowserStorageException) {
            durableAvailable = false
            return emptyList()
        } ?: return emptyList()
        val migrated = decodeLegacyFavoritesOrNull(legacyRaw) ?: return emptyList()
        if (!writeAndVerify(migrated)) {
            durableAvailable = false
            return migrated
        }
        availableStorage.removeVerifiedLegacyKey(legacyFavoritesKey)
        return migrated
    }

    /**
     * Skips what cannot be read, and keeps a copy of the document then, because the next change
     * overwrites it. A document of a newer version is shown but never written.
     */
    private fun readFavorites(raw: String): List<SavedPlace> {
        val decoded = decodeFavorites(raw)
        if (decoded.isNewerVersion) {
            durableAvailable = false
        } else if (!decoded.isComplete) {
            storage?.backUpUnreadable(storageKey, raw)
        }
        return decoded.places
    }

    private fun writeAndVerify(updated: List<SavedPlace>): Boolean {
        val availableStorage = storage ?: return false
        return try {
            availableStorage.setItemSafely(storageKey, encodeFavorites(updated))
            availableStorage.getItemSafely(storageKey)?.let(::decodeFavorites)?.places == updated
        } catch (_: BrowserStorageException) {
            false
        }
    }
}

private fun Storage.removeVerifiedLegacyKey(key: String) {
    try {
        if (getItemSafely(key) != null) removeItemSafely(key)
    } catch (_: BrowserStorageException) {
        // Existing KMP state remains authoritative; cleanup can be retried later.
    }
}

private fun encodeFavorites(places: List<SavedPlace>): String {
    return buildJsonObject {
        put("schemaVersion", JsonPrimitive(FAVORITES_SCHEMA_VERSION))
        put(
            "places",
            buildJsonArray {
                places.forEach { place ->
                    add(
                        buildJsonObject {
                            put("id", JsonPrimitive(place.id))
                            put("name", JsonPrimitive(place.name))
                            put("latitude", JsonPrimitive(place.latitude))
                            put("longitude", JsonPrimitive(place.longitude))
                            put("isFavorite", JsonPrimitive(place.isFavorite))
                        },
                    )
                }
            },
        )
    }.toString()
}

private class DecodedFavorites(
    val places: List<SavedPlace> = emptyList(),
    val isComplete: Boolean = false,
    val isNewerVersion: Boolean = false,
)

private fun decodeFavorites(raw: String): DecodedFavorites {
    return try {
        val root = Json.parseToJsonElement(raw).jsonObject
        val version = root["schemaVersion"]?.jsonPrimitive?.intOrNull
        val rawPlaces = root["places"] as? JsonArray
        val places = rawPlaces.orEmpty().mapNotNull(::decodeKmpFavorite)
        DecodedFavorites(
            places = places.distinctBy(SavedPlace::id),
            isComplete = version == FAVORITES_SCHEMA_VERSION && places.size == rawPlaces?.size,
            isNewerVersion = version != null && version > FAVORITES_SCHEMA_VERSION,
        )
    } catch (_: IllegalArgumentException) {
        DecodedFavorites()
    }
}

private fun decodeKmpFavorite(element: kotlinx.serialization.json.JsonElement): SavedPlace? {
    val place = element as? JsonObject ?: return null
    val id = place.string("id")?.takeIf(String::isNotBlank) ?: return null
    val name = place.string("name")?.trim()?.takeIf(String::isNotEmpty) ?: return null
    val latitude = place.number("latitude") ?: return null
    val longitude = place.number("longitude") ?: return null
    if (!coordinatesAreValid(latitude, longitude)) return null
    return SavedPlace(id, name, latitude, longitude, isFavorite = true)
}

private fun decodeLegacyFavoritesOrNull(raw: String): List<SavedPlace>? {
    return try {
        val root = Json.parseToJsonElement(raw).jsonObject
        if (root["schemaVersion"]?.jsonPrimitive?.intOrNull != 1) return null
        val rawPlaces = root["places"] as? JsonArray ?: return null
        rawPlaces.mapNotNull { element ->
            val place = element as? JsonObject ?: return@mapNotNull null
            val latitude = place.number("latitude") ?: return@mapNotNull null
            val longitude = place.number("longitude") ?: return@mapNotNull null
            if (!coordinatesAreValid(latitude, longitude)) return@mapNotNull null
            val base = SavedPlace.fromCoordinates(latitude, longitude)
            val name = place.string("name")?.trim()?.takeIf(String::isNotEmpty) ?: base.name
            base.copy(name = name, isFavorite = true)
        }.distinctBy(SavedPlace::id)
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun JsonObject.string(name: String): String? {
    return (this[name] as? JsonPrimitive)
        ?.takeIf(JsonPrimitive::isString)
        ?.contentOrNull
}

private fun JsonObject.number(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull

private fun coordinatesAreValid(latitude: Double, longitude: Double): Boolean {
    return latitude.isFinite() && longitude.isFinite() &&
        latitude in MIN_LATITUDE..MAX_LATITUDE &&
        longitude in MIN_LONGITUDE..MAX_LONGITUDE
}

private const val MIN_LATITUDE = -90.0
private const val MAX_LATITUDE = 90.0
private const val MIN_LONGITUDE = -180.0
private const val MAX_LONGITUDE = 180.0
