package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What a place in the recent list was when its forecast was opened. */
@Serializable
enum class RecentPlaceKind {
    LAUNCH_SITE,
    POINT,
    FAVORITE,
}

/** A place whose forecast was opened; [name] is null for a point without one. */
@Serializable
data class RecentPlace(
    val name: String? = null,
    val latitude: Double,
    val longitude: Double,
    val kind: RecentPlaceKind,
    val openedAtMillis: Long,
) {
    /** The same place opened again replaces its entry: coordinates rounded like a saved point. */
    val id: String get() = SavedPlace.fromCoordinates(latitude, longitude).id

    fun toLocation(): PlaceLocation = PlaceLocation(latitude = latitude, longitude = longitude, name = name)
}

/**
 * The places whose forecast was opened, newest first, on Android and in the browser. Only the last
 * [MAX_RECENT_PLACES] stay. A storage that fails keeps the list for this session. Every change starts from the
 * stored list, so that two open tabs do not overwrite each other's places.
 */
class RecentPlacesStore(
    private val storage: KeyValueStorage,
    private val nowMillis: () -> Long,
) {
    private val state = MutableStateFlow(read().orEmpty())

    val places: StateFlow<List<RecentPlace>> = state.asStateFlow()

    fun record(location: PlaceLocation, kind: RecentPlaceKind) {
        val entry = RecentPlace(
            name = location.name?.takeIf { it.isNotBlank() },
            latitude = location.latitude,
            longitude = location.longitude,
            kind = kind,
            openedAtMillis = nowMillis(),
        )
        val next = (listOf(entry) + (read() ?: state.value).filterNot { it.id == entry.id }).take(MAX_RECENT_PLACES)
        state.value = next
        write(next)
    }

    fun clear() {
        state.value = emptyList()
        runCatching { storage.remove(STORAGE_KEY) }
    }

    /** Shows what another tab has changed. */
    fun onStorageChanged() {
        read()?.let { state.value = it }
    }

    /** The stored places, or null when the storage fails. */
    private fun read(): List<RecentPlace>? =
        runCatching { storage.getString(STORAGE_KEY) }.map { it?.let(::decode).orEmpty() }.getOrNull()

    private fun decode(text: String): List<RecentPlace> =
        runCatching { json.decodeFromString<List<RecentPlace>>(text) }
            .getOrDefault(emptyList())
            .take(MAX_RECENT_PLACES)

    private fun write(places: List<RecentPlace>) {
        runCatching { storage.putString(STORAGE_KEY, json.encodeToString(places)) }
    }

    companion object {
        const val MAX_RECENT_PLACES = 10
        internal const val STORAGE_KEY = "recent_places"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
