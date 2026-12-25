package com.cloudbasepredictor.data.search

import com.cloudbasepredictor.model.PlaceLocation
import kotlinx.coroutines.flow.Flow

/**
 * Search for a place by name across the favourites, the launch sites of the snapshot's name index (offline)
 * and towns from the Open-Meteo geocoder (online). The screen hands it the typed text as a flow and shows the
 * latest [PlaceSearchState]:
 *
 * ```
 * placeSearch.results(queryFlow).collect { state -> show(state) }
 * ```
 *
 * A new query replaces the previous one at once: the favourites and launch sites answer without waiting, the
 * town request waits for a pause in typing and a request still running for an older text is cancelled. Only
 * the text of a query that reaches the geocoder leaves the device.
 */
interface PlaceSearch {
    fun results(queries: Flow<PlaceSearchQuery>): Flow<PlaceSearchState>
}

/**
 * The typed [text] and the point distances are measured from: the user's location when it is known, the map
 * centre otherwise, or none.
 */
data class PlaceSearchQuery(
    val text: String,
    val origin: SearchOrigin? = null,
)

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
    /** Distance from the query's origin, or null without one. */
    val distanceMeters: Double?,
) {
    fun toPlaceLocation(): PlaceLocation = PlaceLocation(latitude = latitude, longitude = longitude, name = name)
}

/** What one source contributes to the current results. */
enum class SearchSourceStatus {
    /** Nothing asked: the text is empty or too short for this source. */
    IDLE,

    /** Waiting for the pause in typing, the request or the first load of the data. */
    LOADING,

    /** Its results, possibly none, are in the list. */
    READY,

    /** The source needs a network the device does not have now. */
    OFFLINE,

    /** The source failed for another reason, such as a server error or a damaged file. */
    ERROR,

    /** The source is switched off, such as towns while the app runs on simulated data. */
    DISABLED,
}

data class PlaceSearchState(
    val query: PlaceSearchQuery,
    /** Favourites first, then launch sites and towns ranked together; see [DefaultPlaceSearch]. */
    val results: List<PlaceSearchResult>,
    val favorites: SearchSourceStatus,
    val launchSites: SearchSourceStatus,
    val towns: SearchSourceStatus,
) {
    /** True while a source may still add results to this query. */
    val isLoading: Boolean
        get() = favorites == SearchSourceStatus.LOADING ||
            launchSites == SearchSourceStatus.LOADING ||
            towns == SearchSourceStatus.LOADING
}
