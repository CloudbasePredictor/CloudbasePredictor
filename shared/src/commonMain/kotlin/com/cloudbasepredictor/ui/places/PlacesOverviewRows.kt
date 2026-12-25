package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.places.NEAR_PLACE_DISTANCE_METERS
import com.cloudbasepredictor.data.places.PlaceOverviewEntry
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.model.SavedPlace

/** What the list of places shows: [state] as it is at [nowMillis], which tells the forecasts that are out of date. */
data class ForecastPlacesOverview(
    val state: PlacesOverviewState,
    val nowMillis: Long,
)

/** One row of the list of places. */
data class PlacesOverviewRow(
    val place: SavedPlace,
    val isCurrent: Boolean,
    /** From the place on screen, metres; null without one. */
    val distanceMeters: Double?,
    val entry: PlaceOverviewEntry,
)

/** The rows of the list: the near places first, the place on screen at their top, then the farther ones. */
data class PlacesOverviewRows(
    val near: List<PlacesOverviewRow>,
    val farther: List<PlacesOverviewRow>,
)

/**
 * The place on screen and the favorites, each once, sorted by their distance from the place on screen. Near is
 * within [NEAR_PLACE_DISTANCE_METERS]; without a place on screen every favorite is a farther one, by name.
 */
fun buildPlacesOverviewRows(
    current: SavedPlace?,
    favorites: List<SavedPlace>,
    state: PlacesOverviewState,
): PlacesOverviewRows {
    fun entry(place: SavedPlace) = state.entries[place.id] ?: PlaceOverviewEntry()
    if (current == null) {
        return PlacesOverviewRows(
            near = emptyList(),
            farther = favorites.sortedBy { it.name.lowercase() }
                .map { PlacesOverviewRow(it, isCurrent = false, distanceMeters = null, entry = entry(it)) },
        )
    }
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
