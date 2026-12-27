package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The hour that the user chose on the Stüve chart of each place, on Android and in the browser. Points
 * within ~200 m are one place, as for the name and the star of a forecast ([SavedPlace.isNearby]): a favorite
 * and the launch site beside it share their hour. Only the last [MAX_PLACES] places with a chosen hour stay.
 */
class StuveHourStore(
    private val storage: KeyValueStorage,
) {
    /** The hour to show at [location]: that of the link when it names one, else the chosen one, else noon. */
    fun hourFor(location: PlaceLocation, linkedHour: Int? = null): Int =
        linkedHour ?: chosenHour(location) ?: ForecastLink.DEFAULT_HOUR

    /** Call only for an hour that the user chose; one from a link or of another place is not stored. */
    fun choose(location: PlaceLocation, hour: Int) {
        val chosen = ChosenHour(location.latitude, location.longitude, hour.coerceIn(ForecastLink.HOURS))
        val others = read().filterNot { it.place.isNearby(location.latitude, location.longitude) }
        val next = (listOf(chosen) + others).take(MAX_PLACES)
        runCatching { storage.putString(STORAGE_KEY, json.encodeToString(next)) }
    }

    private fun chosenHour(location: PlaceLocation): Int? = read()
        .filter { it.place.isNearby(location.latitude, location.longitude) }
        .minByOrNull { it.place.distanceMetersTo(location.latitude, location.longitude) }
        ?.hour

    /** Read each time: another tab of the browser can have stored an hour since. */
    private fun read(): List<ChosenHour> {
        val text = runCatching { storage.getString(STORAGE_KEY) }.getOrNull() ?: return emptyList()
        return runCatching { json.decodeFromString<List<ChosenHour>>(text) }
            .getOrDefault(emptyList())
            .filter { it.hour in ForecastLink.HOURS }
    }

    @Serializable
    private data class ChosenHour(val latitude: Double, val longitude: Double, val hour: Int) {
        val place: SavedPlace get() = SavedPlace.fromCoordinates(latitude, longitude)
    }

    companion object {
        const val MAX_PLACES = RecentPlacesStore.MAX_RECENT_PLACES
        internal const val STORAGE_KEY = "stuve_hours"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
