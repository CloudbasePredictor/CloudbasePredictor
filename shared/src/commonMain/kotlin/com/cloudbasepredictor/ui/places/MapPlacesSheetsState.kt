package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.globeDistanceMeters

/** The sheets that the chips and the search bar of the map open, besides the favorites. */
enum class MapPlacesSheet {
    RECENT,
    LAUNCH_SITES,

    /** The search by name, which the bar at the top of the map opens. */
    SEARCH,
}

/** Where the distances of a sheet are measured from: the device where it is known, else the map center. */
data class DistanceReference(
    val location: PlaceLocation,
    val isDevice: Boolean,
)

/** A place that the map flies to; [count] tells one tap from the next on the same place. */
data class FlyTarget(val location: PlaceLocation, val count: Int)

/** What the rows of the sheets are made of; the platform passes it in from its stores and strings. */
data class MapPlacesInputs(
    val favorites: List<SavedPlace>,
    val recent: List<RecentPlace>,
    val altitudeUnit: AltitudeUnit,
    val texts: PlaceRowTexts,
    val timeFormat: LocalTimeFormat,
    val nowMillis: () -> Long,
)

/**
 * The Recent, Launch sites and search sheets of the map, the same on Android and in the browser: which one is
 * open, which one the card of one of its places goes back to, where the launch sites are looked for,
 * their rows and the numbers that their flags carry. Only the container differs per platform: a
 * bottom sheet on Android, an overlay in the browser.
 *
 * A tap on a row closes the sheet ([showRow]) and remembers it behind the card; Back from that card,
 * or its close button in the browser, opens it again ([reopenBehindCard]).
 */
@Stable
class MapPlacesSheetsState(
    openSheet: MapPlacesSheet? = null,
    behindCard: MapPlacesSheet? = null,
    nearMe: Boolean = false,
    mapCenter: PlaceLocation? = null,
    val recentList: LazyListState = LazyListState(),
    val launchSitesList: LazyListState = LazyListState(),
    /** The typed text of the search and its results. */
    val search: MapSearchState = MapSearchState(),
) {
    var openSheet by mutableStateOf(openSheet)
        private set

    /** The sheet that Back brings back while the card of one of its places is shown. */
    var behindCard by mutableStateOf(behindCard)
        private set

    /** Whether the launch sites are looked for around the device rather than the map center. */
    var nearMe by mutableStateOf(nearMe)
        private set

    /**
     * The device location, once the map has found it; null while it is unknown or not allowed. A new fix
     * moves where the launch sites are looked for only once the device has gone [NEAR_ME_MOVE_METERS] from
     * there: a fix comes every second in the browser, also while the device lies still.
     */
    var deviceLocation: PlaceLocation?
        get() = device
        set(value) {
            device = value
            val anchor = nearMeAnchor
            if (value == null || anchor == null || value.metersTo(anchor) > NEAR_ME_MOVE_METERS) nearMeAnchor = value
        }

    private var device by mutableStateOf<PlaceLocation?>(null)

    /** Where the device was when the launch sites near it were last looked for. */
    private var nearMeAnchor by mutableStateOf<PlaceLocation?>(null)

    /** The middle of the map when the launch sites were last looked for. */
    private var mapCenter by mutableStateOf(mapCenter)

    /**
     * Where the launch sites of the sheet are looked for: the device when it is chosen and known, else the
     * map center. A location found after the sheet opened, as after the activity was recreated, moves it.
     */
    val reference: PlaceLocation?
        get() = nearMeAnchor?.takeIf { nearMe } ?: mapCenter

    /** Whether the sheet now measures from the device. */
    val isNearMe: Boolean
        get() = nearMe && deviceLocation != null

    private var loaded by mutableStateOf<LaunchSitesLoad?>(null)

    /** Changes to ask [MapPlacesSheetsEffects] for the launch sites again. */
    var loadAttempt by mutableStateOf(0)
        private set

    /**
     * The launch sites around [reference]; none while they load, after a failure or for an earlier area.
     * Those near the device stay while the sites around where it has moved to load.
     */
    val sites: List<ParaglidingLaunchSite>
        get() = loaded?.takeIf { it.reference == reference || it.isNearMe && isNearMe }?.sites.orEmpty()

    /** Whether the launch sites around [reference] are still loading and no earlier ones near the device stand in. */
    val isLoadingSites: Boolean
        get() = reference != null && loaded?.reference != reference && sites.isEmpty()

    /** Whether the launch sites around [reference] failed to load. */
    val hasSitesFailed: Boolean
        get() = !isLoadingSites && loaded?.sites == null && reference != null

    /** Where the map flies after a tap on a row. */
    var flyTarget by mutableStateOf<FlyTarget?>(null)
        private set

    var inputs by mutableStateOf<MapPlacesInputs?>(null)

    /** The launch sites around [at] have loaded; null when they failed. Ignored when the sheet looks elsewhere now. */
    fun sitesLoaded(at: PlaceLocation, sites: List<ParaglidingLaunchSite>?) {
        if (at == reference) loaded = LaunchSitesLoad(at, sites, isNearMe)
    }

    /** Loads the launch sites again after a failure. */
    fun retrySites() {
        loaded = null
        loadAttempt++
    }

    val launchSiteRows: List<PlaceSheetRow>
        get() {
            val inputs = inputs ?: return emptyList()
            val reference = reference ?: return emptyList()
            val sites = sites
            val key = Triple(sites, reference, inputs)
            // The map reads the numbers on every frame while it moves; the rows change only with their inputs.
            launchSiteRowsCache?.let { (cachedKey, rows) -> if (cachedKey == key) return rows }
            return launchSiteSheetRows(sites, reference, inputs.favorites, inputs.altitudeUnit, inputs.texts)
                .also { launchSiteRowsCache = key to it }
        }

    private var launchSiteRowsCache:
        Pair<Triple<List<ParaglidingLaunchSite>, PlaceLocation, MapPlacesInputs>, List<PlaceSheetRow>>? = null

    /** The recent places while their sheet is open, with their times counted from now. */
    val recentRows: List<PlaceSheetRow>
        get() {
            val inputs = inputs?.takeIf { openSheet == MapPlacesSheet.RECENT } ?: return emptyList()
            return recentSheetRows(inputs.recent, inputs.favorites, inputs.nowMillis(), inputs.timeFormat, inputs.texts)
        }

    /** The numbers on the flags of the launch sites while their sheet or the card of one of its rows is open. */
    val numbers: Map<String, Int>
        get() = if (MapPlacesSheet.LAUNCH_SITES == openSheet || MapPlacesSheet.LAUNCH_SITES == behindCard) {
            launchSiteRows.mapNotNull { row -> row.launchSite?.id?.let { id -> row.number?.let { id to it } } }.toMap()
        } else {
            emptyMap()
        }

    /** The choice between the map area and the device, offered once the device location is known. */
    val nearMeChoice: Boolean?
        get() = isNearMe.takeIf { deviceLocation != null }

    /** Whether Back now goes from the card of a place of a sheet back to that sheet. */
    val reopensOnBack: Boolean
        get() = openSheet == null && behindCard != null

    /** The results of the search for the text now in its field, while the search is open. */
    val searchRows: List<PlaceSheetRow>
        get() {
            val inputs = inputs?.takeIf { openSheet == MapPlacesSheet.SEARCH } ?: return emptyList()
            val results = search.current?.results ?: return emptyList()
            return searchSheetRows(results, inputs.favorites, inputs.altitudeUnit, inputs.texts)
        }

    /** Opens the search with the text it had, from the top of its results. */
    fun openSearch() {
        behindCard = null
        search.list.requestScrollToItem(0)
        openSheet = MapPlacesSheet.SEARCH
    }

    fun openRecent() {
        behindCard = null
        recentList.requestScrollToItem(0)
        openSheet = MapPlacesSheet.RECENT
    }

    /** Opens the launch sites around [center], the middle of the map, or around the device when chosen. */
    fun openLaunchSites(center: PlaceLocation?) {
        lookAround(center)
        behindCard = null
        launchSitesList.requestScrollToItem(0)
        openSheet = MapPlacesSheet.LAUNCH_SITES
    }

    /** Looks for launch sites around [center], the middle of the map, unless the device is chosen. */
    fun lookAround(center: PlaceLocation?) {
        mapCenter = center ?: mapCenter
    }

    fun chooseNearMe(value: Boolean) {
        nearMe = value && deviceLocation != null
        launchSitesList.requestScrollToItem(0)
    }

    /** A tap on a row of the open sheet: the sheet closes and waits behind the card of the place. */
    fun showRow(row: PlaceSheetRow) {
        behindCard = openSheet ?: behindCard
        openSheet = null
        flyTarget = FlyTarget(row.location, (flyTarget?.count ?: 0) + 1)
    }

    fun dismiss() {
        openSheet = null
    }

    /** Another place was selected on the map, or the selection closed: Back no longer reopens a sheet. */
    fun forgetBehindCard() {
        behindCard = null
    }

    /** Opens the sheet that waits behind the card again; false when there is none. */
    fun reopenBehindCard(): Boolean {
        val sheet = behindCard ?: return false
        behindCard = null
        openSheet = sheet
        return true
    }

    companion object {
        /**
         * Turning the device keeps the open sheet, the card that Back leaves, the place the launch sites were
         * looked for around, the text of the search and the positions of the lists.
         */
        val Saver: Saver<MapPlacesSheetsState, Any> = listSaver(
            save = { state ->
                listOf(
                    state.openSheet?.name.orEmpty(),
                    state.behindCard?.name.orEmpty(),
                    state.nearMe,
                    state.recentList.firstVisibleItemIndex,
                    state.recentList.firstVisibleItemScrollOffset,
                    state.launchSitesList.firstVisibleItemIndex,
                    state.launchSitesList.firstVisibleItemScrollOffset,
                    state.mapCenter?.latitude ?: Double.NaN,
                    state.mapCenter?.longitude ?: Double.NaN,
                    state.search.text,
                    state.search.list.firstVisibleItemIndex,
                    state.search.list.firstVisibleItemScrollOffset,
                )
            },
            restore = { saved ->
                MapPlacesSheetsState(
                    openSheet = (saved[0] as String).toSheet(),
                    behindCard = (saved[1] as String).toSheet(),
                    nearMe = saved[2] as Boolean,
                    recentList = LazyListState(saved[3] as Int, saved[4] as Int),
                    launchSitesList = LazyListState(saved[5] as Int, saved[6] as Int),
                    mapCenter = (saved[7] as Double).takeUnless { it.isNaN() }?.let { latitude ->
                        PlaceLocation(latitude = latitude, longitude = saved[8] as Double)
                    },
                    search = MapSearchState(
                        text = saved[9] as String,
                        list = LazyListState(saved[10] as Int, saved[11] as Int),
                    ),
                )
            },
        )

        private fun String.toSheet(): MapPlacesSheet? = MapPlacesSheet.entries.firstOrNull { it.name == this }
    }
}

/** The launch sites loaded around [reference]; null [sites] when they failed. */
private class LaunchSitesLoad(
    val reference: PlaceLocation,
    val sites: List<ParaglidingLaunchSite>?,
    val isNearMe: Boolean,
)

private fun PlaceLocation.metersTo(other: PlaceLocation): Double =
    globeDistanceMeters(latitude, longitude, other.latitude, other.longitude)

/** How far the device moves before the launch sites near it are looked for again. */
const val NEAR_ME_MOVE_METERS = 500.0

/** The rows of [sheet]. */
fun MapPlacesSheetsState.rows(sheet: MapPlacesSheet): List<PlaceSheetRow> = when (sheet) {
    MapPlacesSheet.LAUNCH_SITES -> launchSiteRows
    MapPlacesSheet.RECENT -> recentRows
    MapPlacesSheet.SEARCH -> searchRows
}

/** Where the list of [sheet] stands. */
fun MapPlacesSheetsState.listState(sheet: MapPlacesSheet): LazyListState = when (sheet) {
    MapPlacesSheet.LAUNCH_SITES -> launchSitesList
    MapPlacesSheet.RECENT -> recentList
    MapPlacesSheet.SEARCH -> search.list
}
