package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.places.NEAR_PLACE_DISTANCE_METERS
import com.cloudbasepredictor.data.places.PlaceOverviewEntry
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace

/**
 * What the list of places shows: [state] as it is at [nowMillis], which tells the forecasts that are out of date,
 * and [deviceLocation], where the device is when that is known, for the distances from the user.
 */
data class ForecastPlacesOverview(
    val state: PlacesOverviewState,
    val nowMillis: Long,
    val deviceLocation: PlaceLocation? = null,
)

/** One row of the list of places. */
data class PlacesOverviewRow(
    val place: SavedPlace,
    val isCurrent: Boolean,
    /** From the place on screen, or from the device when [PlacesOverviewRows.isFromDevice], metres; else null. */
    val distanceMeters: Double?,
    val entry: PlaceOverviewEntry,
)

/** The rows of the list: the near places first, the place on screen at their top, then the farther ones. */
data class PlacesOverviewRows(
    val near: List<PlacesOverviewRow>,
    val farther: List<PlacesOverviewRow>,
    /** The distances are measured from the device rather than from the place on screen. */
    val isFromDevice: Boolean = false,
    /** The farther rows stand by their distance from the device, the nearest first. */
    val isByDistanceFromDevice: Boolean = false,
)

/**
 * The place on screen and the favorites, each once, sorted by their distance from the place on screen. Near is
 * within [NEAR_PLACE_DISTANCE_METERS]; without a place on screen every favorite is a farther one, by name, with
 * its distance from [device] when that is known.
 *
 * With [byDistanceFromDevice] and a known [device] the place on screen stays at the top and every other
 * favorite follows by its distance from the device, the nearest first.
 */
fun buildPlacesOverviewRows(
    current: SavedPlace?,
    favorites: List<SavedPlace>,
    state: PlacesOverviewState,
    device: PlaceLocation? = null,
    byDistanceFromDevice: Boolean = false,
): PlacesOverviewRows {
    fun entry(place: SavedPlace) = state.entries[place.id] ?: PlaceOverviewEntry()
    fun fromDevice(place: SavedPlace) = device?.let { place.distanceMetersTo(it.latitude, it.longitude) }
    return when {
        device != null && byDistanceFromDevice -> PlacesOverviewRows(
            near = listOfNotNull(current?.let { PlacesOverviewRow(it, true, fromDevice(it), entry(it)) }),
            farther = favorites.filterNot { it.id == current?.id }
                .map { PlacesOverviewRow(it, isCurrent = false, distanceMeters = fromDevice(it), entry = entry(it)) }
                .sortedBy { it.distanceMeters },
            isFromDevice = true,
            isByDistanceFromDevice = true,
        )
        current == null -> PlacesOverviewRows(
            near = emptyList(),
            farther = favorites.sortedBy { it.name.lowercase() }
                .map { PlacesOverviewRow(it, isCurrent = false, distanceMeters = fromDevice(it), entry = entry(it)) },
            isFromDevice = device != null,
        )
        else -> rowsAround(current, favorites, ::entry)
    }
}

/** Near and farther from [current], the place on screen. */
private fun rowsAround(
    current: SavedPlace,
    favorites: List<SavedPlace>,
    entry: (SavedPlace) -> PlaceOverviewEntry,
): PlacesOverviewRows {
    val others = favorites.filterNot { it.id == current.id }
        .map { place ->
            PlacesOverviewRow(
                place = place,
                isCurrent = false,
                distanceMeters = place.distanceMetersTo(current.latitude, current.longitude),
                entry = entry(place),
            )
        }
        .sortedBy { it.distanceMeters }
    val (near, farther) = others.partition { requireNotNull(it.distanceMeters) <= NEAR_PLACE_DISTANCE_METERS }
    return PlacesOverviewRows(
        near = listOf(PlacesOverviewRow(current, isCurrent = true, distanceMeters = 0.0, entry(current))) + near,
        farther = farther,
    )
}
