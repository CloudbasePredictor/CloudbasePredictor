package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.COLOCATED_MARKER_THRESHOLD_METERS
import com.cloudbasepredictor.model.LaunchSiteStatus
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.globeDistanceMeters
import com.cloudbasepredictor.util.toFixedDecimalString
import kotlin.math.roundToInt

/** What a row of a places sheet shows in front of its name. */
enum class PlaceSheetRowKind {
    LAUNCH_SITE,
    RECENT,
    FAVORITE,

    /** A town or village that the search found through the geocoder. */
    TOWN,
}

/** One row of the Launch sites, Recent or Favorites sheet. [number] matches the flag on the map. */
data class PlaceSheetRow(
    val key: String,
    val title: String,
    val detail: String,
    val kind: PlaceSheetRowKind,
    val location: PlaceLocation,
    val isFavorite: Boolean,
    val number: Int? = null,
    val launchSite: ParaglidingLaunchSite? = null,
    val favorite: SavedPlace? = null,
    /**
     * The launch site that the search found by name: only its id and point are known until the map loads
     * the sites around it ([findSearchedLaunchSite]).
     */
    val searchedLaunchSiteId: String? = null,
    /** A launch site that is restricted or closed. */
    val status: LaunchSiteStatusLabel? = null,
)

/** The texts of the rows. [today], [yesterday] and [bestDirections] hold a `%s`. */
data class PlaceRowTexts(
    val launchSite: String,
    val point: String,
    val favorite: String,
    /** `%s` is the time, e.g. "today, %s". */
    val today: String,
    /** `%s` is the time, e.g. "yesterday, %s". */
    val yesterday: String,
    /** `%s` is the list of directions, e.g. "best %s". */
    val bestDirections: String,
    /** What a town of the search is, in front of its region and country. */
    val town: String,
    /** The labels of a launch site that may be used only under conditions, and of one that may not be used. */
    val restricted: String,
    val closed: String,
)

/** The label of a launch site that is not simply open. */
data class LaunchSiteStatusLabel(val text: String, val isClosed: Boolean)

/** Null for an open launch site and for one whose status no source tells. */
fun launchSiteStatusLabel(site: ParaglidingLaunchSite, texts: PlaceRowTexts): LaunchSiteStatusLabel? =
    when (site.status) {
        LaunchSiteStatus.RESTRICTED -> LaunchSiteStatusLabel(texts.restricted, isClosed = false)
        LaunchSiteStatus.CLOSED -> LaunchSiteStatusLabel(texts.closed, isClosed = true)
        LaunchSiteStatus.OPEN, null -> null
    }

/** Local days and times for the recent list, from the platform: the shared code has no time zone. */
interface LocalTimeFormat {
    /** A number that grows by one with each local day. */
    fun localDay(epochMillis: Long): Long

    /** The local time of day, e.g. "09:12". */
    fun timeOfDay(epochMillis: Long): String

    /** The short day name within the last week, e.g. "Tue". */
    fun weekday(epochMillis: Long): String

    /** The short date, e.g. "12 Nov". */
    fun date(epochMillis: Long): String
}

/** The [limit] launch sites nearest to [reference], numbered from 1 in that order. */
fun launchSiteSheetRows(
    sites: List<ParaglidingLaunchSite>,
    reference: PlaceLocation,
    favorites: List<SavedPlace>,
    altitudeUnit: AltitudeUnit,
    texts: PlaceRowTexts,
    limit: Int = LAUNCH_SITE_SHEET_LIMIT,
): List<PlaceSheetRow> {
    return sites
        .distinctBy { it.id }
        .map { it to globeDistanceMeters(reference.latitude, reference.longitude, it.latitude, it.longitude) }
        .sortedWith(compareBy<Pair<ParaglidingLaunchSite, Double>> { it.second }.thenBy { it.first.name })
        .take(limit)
        .mapIndexed { index, (site, distance) ->
            val favorite = favorites.nearestWithin(site.latitude, site.longitude, COLOCATED_MARKER_THRESHOLD_METERS)
            PlaceSheetRow(
                key = "launch-${site.id}",
                title = site.name,
                detail = listOfNotNull(
                    site.altitudeMeters?.let { formatSiteAltitude(it, altitudeUnit) },
                    bestDirectionsLabel(site, texts),
                    formatDistance(distance, altitudeUnit),
                ).joinToString(DETAIL_SEPARATOR),
                kind = PlaceSheetRowKind.LAUNCH_SITE,
                location = site.toPlaceLocation(),
                isFavorite = favorite != null,
                number = index + 1,
                launchSite = site,
                favorite = favorite,
                status = launchSiteStatusLabel(site, texts),
            )
        }
}

/**
 * The recent places, newest first, with what they were and when their forecast was opened. Those beside a favorite
 * go by its name, so of them only the newest is a row.
 */
fun recentSheetRows(
    recent: List<RecentPlace>,
    favorites: List<SavedPlace>,
    nowMillis: Long,
    timeFormat: LocalTimeFormat,
    texts: PlaceRowTexts,
): List<PlaceSheetRow> {
    val places = recent.sortedByDescending { it.openedAtMillis }
        .map { place -> place to favorites.nearestWithin(place.latitude, place.longitude, SAME_PLACE_METERS) }
        .distinctBy { (place, favorite) -> favorite?.id ?: place.id }
    return places.map { (place, favorite) ->
        val coordinates = coordinatesLabel(place.latitude, place.longitude)
        val what = when {
            favorite != null -> texts.favorite
            place.kind == RecentPlaceKind.LAUNCH_SITE -> texts.launchSite
            // Also a favorite that was deleted since.
            else -> "${texts.point} $coordinates"
        }
        PlaceSheetRow(
            key = "recent-${place.id}",
            title = favorite?.name ?: place.name ?: coordinates,
            detail = what + DETAIL_SEPARATOR + openedAtLabel(place.openedAtMillis, nowMillis, timeFormat, texts),
            kind = PlaceSheetRowKind.RECENT,
            location = place.toLocation(),
            isFavorite = favorite != null,
            favorite = favorite,
        )
    }
}

/** "today, 09:12", "yesterday, 18:40", "Tue" within the week, the date before. */
fun openedAtLabel(
    openedAtMillis: Long,
    nowMillis: Long,
    timeFormat: LocalTimeFormat,
    texts: PlaceRowTexts,
): String {
    val daysAgo = timeFormat.localDay(nowMillis) - timeFormat.localDay(openedAtMillis)
    return when {
        daysAgo <= 0L -> texts.today.replace("%s", timeFormat.timeOfDay(openedAtMillis))
        daysAgo == 1L -> texts.yesterday.replace("%s", timeFormat.timeOfDay(openedAtMillis))
        daysAgo < DAYS_IN_WEEK -> timeFormat.weekday(openedAtMillis)
        else -> timeFormat.date(openedAtMillis)
    }
}

/** "best S, SW" for the good directions, else the possible ones; null without any. */
fun bestDirectionsLabel(site: ParaglidingLaunchSite, texts: PlaceRowTexts): String? = when {
    site.wind.good.isNotEmpty() -> texts.bestDirections.replace("%s", site.wind.good.joinToString(", "))
    site.wind.possible.isNotEmpty() -> site.wind.possible.joinToString(", ")
    else -> null
}

/** "0.4 km" and "38 km"; "0.2 mi" and "24 mi" where heights are in feet. */
fun formatDistance(meters: Double, altitudeUnit: AltitudeUnit): String {
    val (value, unit) = when (altitudeUnit) {
        AltitudeUnit.METERS -> meters / METERS_PER_KILOMETER to "km"
        AltitudeUnit.FEET -> meters / METERS_PER_MILE to "mi"
    }
    val text = if (value < WHOLE_NUMBER_FROM) {
        value.coerceAtLeast(MIN_DISTANCE).toFixedDecimalString(1)
    } else {
        value.roundToInt().toString()
    }
    return "$text $unit"
}

/** "1520 m" or "4987 ft". */
fun formatSiteAltitude(altitudeMeters: Int, altitudeUnit: AltitudeUnit): String = when (altitudeUnit) {
    AltitudeUnit.METERS -> "$altitudeMeters m"
    AltitudeUnit.FEET -> "${(altitudeMeters * FEET_PER_METER).roundToInt()} ft"
}

internal fun coordinatesLabel(latitude: Double, longitude: Double): String =
    "${latitude.toFixedDecimalString(COORDINATE_DECIMALS)}, ${longitude.toFixedDecimalString(COORDINATE_DECIMALS)}"

/** The favorite saved on this place: a launch site and a favorite within 30 m are one flag on the map. */
private fun List<SavedPlace>.nearestWithin(latitude: Double, longitude: Double, reachMeters: Double): SavedPlace? =
    map { it to globeDistanceMeters(latitude, longitude, it.latitude, it.longitude) }
        .filter { it.second <= reachMeters }
        .minByOrNull { it.second }
        ?.first

/** The nearest launch sites in the sheet; the map numbers the same ones. */
const val LAUNCH_SITE_SHEET_LIMIT = 20

private const val DETAIL_SEPARATOR = " · "
private const val DAYS_IN_WEEK = 7L
private const val METERS_PER_KILOMETER = 1000.0
private const val METERS_PER_MILE = 1609.344
private const val FEET_PER_METER = 3.28084
private const val WHOLE_NUMBER_FROM = 10.0
private const val MIN_DISTANCE = 0.1
private const val COORDINATE_DECIMALS = 4
/** Like a tap on the map, which selects a favorite within this reach. */
private const val SAME_PLACE_METERS = 200.0
