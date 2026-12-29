package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.model.PlaceLocation
import kotlinx.coroutines.flow.Flow

/**
 * Search for a place by name across the favourites, the launch sites of the snapshot's name index (offline)
 * and towns from the Open-Meteo geocoder (online). The screen hands it the typed text as a flow and shows the
 * latest [PlaceSearchState]:
 *
 * ```
 * placeSearch.results(textFlow, origin = { userLocation ?: mapCentre }).collect { state -> show(state) }
 * ```
 *
 * A new text replaces the previous one at once: the favourites and launch sites answer without waiting, the
 * town request waits for a pause in typing and a request still running for an older text is cancelled. Only
 * the text that reaches the geocoder leaves the device. [origin], the point distances are measured from, is
 * read whenever results are ranked; a change of it alone ranks again with the next text.
 */
interface PlaceSearch {
    fun results(queries: Flow<String>, origin: () -> SearchOrigin? = { null }): Flow<PlaceSearchState>
}

data class SearchOrigin(
    val latitude: Double,
    val longitude: Double,
)

enum class PlaceSearchResultKind { FAVORITE, LAUNCH_SITE, TOWN }

data class PlaceSearchResult(
    val kind: PlaceSearchResultKind,
    /** The favourite's id, the launch site's id, or `town:<latitude>,<longitude>`. */
    val id: String,
    val name: String,
    /**
     * What tells places of the same name apart: the country code of a launch site ("ch"), the region and
     * country of a town ("Bavaria, Germany"); null for a favourite.
     */
    val detail: String?,
    val latitude: Double,
    val longitude: Double,
    /** Distance from the origin, or null without one. */
    val distanceMeters: Double?,
    /** The other name of a launch site that the text matched better than [name]; null when [name] did. */
    val matchedName: String? = null,
) {
    fun toPlaceLocation(): PlaceLocation = PlaceLocation(latitude = latitude, longitude = longitude, name = name)
}

/** Where the town search stands for the current text. */
enum class TownSearchStatus {
    /** Not asked: the text is too short, or towns are switched off, such as while the app runs on simulated data. */
    OFF,

    /** Waiting for the pause in typing or for the answer. */
    LOADING,

    /** Its towns, possibly none, are in the list. */
    READY,

    /** The device has no network now. */
    OFFLINE,

    /** The geocoder failed for another reason, such as a server error. */
    ERROR,
}

data class PlaceSearchState(
    val query: String,
    /** Favourites first, then launch sites and towns ranked together; see [DefaultPlaceSearch]. */
    val results: List<PlaceSearchResult>,
    val towns: TownSearchStatus,
    /** True while the first search waits for the launch-site index to load. */
    val loadingLaunchSites: Boolean = false,
) {
    /** True while more results may still arrive for this text. */
    val isLoading: Boolean
        get() = loadingLaunchSites || towns == TownSearchStatus.LOADING
}
