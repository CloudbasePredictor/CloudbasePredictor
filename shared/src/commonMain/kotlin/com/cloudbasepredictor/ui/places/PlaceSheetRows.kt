package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.place.RecentPlace
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.COLOCATED_MARKER_THRESHOLD_METERS
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.util.toFixedDecimalString
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What a row of a places sheet shows in front of its name. */
enum class PlaceSheetRowKind {
    LAUNCH_SITE,
    RECENT,
    FAVORITE,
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
)

/** The texts of the rows. [today], [yesterday], [bestDirections] and [nearestFirst] hold a `%s`. */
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
)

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
        .map { site -> site to distanceMeters(reference.latitude, reference.longitude, site.latitude, site.longitude) }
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
            )
        }
}

/** The recent places, newest first, with what they were and when their forecast was opened. */
fun recentSheetRows(
    recent: List<RecentPlace>,
    favorites: List<SavedPlace>,
    nowMillis: Long,
    timeFormat: LocalTimeFormat,
    texts: PlaceRowTexts,
): List<PlaceSheetRow> {
    return recent.sortedByDescending { it.openedAtMillis }.map { place ->
        val favorite = favorites.nearestWithin(place.latitude, place.longitude, SAME_PLACE_METERS)
        val coordinates = coordinatesLabel(place.latitude, place.longitude)
        val what = when (place.kind) {
            RecentPlaceKind.LAUNCH_SITE -> texts.launchSite
            RecentPlaceKind.FAVORITE -> texts.favorite
            RecentPlaceKind.POINT -> "${texts.point} $coordinates"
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

/**
 * The favorites with their distance from [reference] where it is known, nearest first when
 * [sortByDistance]; otherwise in the order they are saved.
 */
fun favoriteSheetRows(
    favorites: List<SavedPlace>,
    reference: PlaceLocation?,
    sortByDistance: Boolean,
    altitudeUnit: AltitudeUnit,
): List<PlaceSheetRow> {
    val withDistance = favorites.map { place ->
        place to reference?.let { distanceMeters(it.latitude, it.longitude, place.latitude, place.longitude) }
    }
    val ordered = if (sortByDistance && reference != null) {
        withDistance.sortedBy { it.second }
    } else {
        withDistance
    }
    return ordered.map { (place, distance) ->
        PlaceSheetRow(
            key = "favorite-${place.id}",
            title = place.name,
            detail = listOfNotNull(
                distance?.let { formatDistance(it, altitudeUnit) },
                coordinatesLabel(place.latitude, place.longitude),
            ).joinToString(DETAIL_SEPARATOR),
            kind = PlaceSheetRowKind.FAVORITE,
            location = PlaceLocation.fromSavedPlace(place),
            isFavorite = true,
            favorite = place,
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

/** "best S, SW" for the directions rated best, else all directions; null without any. */
fun bestDirectionsLabel(site: ParaglidingLaunchSite, texts: PlaceRowTexts): String? {
    if (site.orientations.isEmpty()) return null
    val best = site.orientations.filter { it.rating >= BEST_RATING }.map { it.direction }
    return if (best.isNotEmpty()) {
        texts.bestDirections.replace("%s", best.joinToString(", "))
    } else {
        site.orientations.joinToString(", ") { it.direction }
    }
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

/** The box around [reference] in which the Launch sites sheet looks, about 28 km each way. */
fun launchSiteSheetBounds(reference: PlaceLocation): LaunchSiteBounds {
    val longitudeRadius = (LAUNCH_SITE_SHEET_RADIUS_DEGREES / cos(reference.latitude.toRadians()))
        .coerceAtMost(MAX_LONGITUDE_RADIUS_DEGREES)
    return LaunchSiteBounds(
        north = (reference.latitude + LAUNCH_SITE_SHEET_RADIUS_DEGREES).coerceAtMost(MAX_LATITUDE),
        south = (reference.latitude - LAUNCH_SITE_SHEET_RADIUS_DEGREES).coerceAtLeast(-MAX_LATITUDE),
        west = (reference.longitude - longitudeRadius).coerceAtLeast(-MAX_LONGITUDE),
        east = (reference.longitude + longitudeRadius).coerceAtMost(MAX_LONGITUDE),
    )
}

/** Great-circle distance in meters. */
fun distanceMeters(latitude1: Double, longitude1: Double, latitude2: Double, longitude2: Double): Double {
    val dLat = (latitude2 - latitude1).toRadians()
    val dLon = (longitude2 - longitude1).toRadians()
    val a = sin(dLat / 2).let { it * it } +
        cos(latitude1.toRadians()) * cos(latitude2.toRadians()) * sin(dLon / 2).let { it * it }
    return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(a)))
}

private fun coordinatesLabel(latitude: Double, longitude: Double): String =
    "${latitude.toFixedDecimalString(COORDINATE_DECIMALS)}, ${longitude.toFixedDecimalString(COORDINATE_DECIMALS)}"

/** The favorite saved on this place: a launch site and a favorite within 30 m are one flag on the map. */
private fun List<SavedPlace>.nearestWithin(latitude: Double, longitude: Double, reachMeters: Double): SavedPlace? =
    map { it to distanceMeters(latitude, longitude, it.latitude, it.longitude) }
        .filter { it.second <= reachMeters }
        .minByOrNull { it.second }
        ?.first

private fun Double.toRadians(): Double = this * PI / HALF_TURN_DEGREES

/** The nearest launch sites in the sheet; the map numbers the same ones. */
const val LAUNCH_SITE_SHEET_LIMIT = 20

/** Half the side of the box around the reference point in which the sheet looks for launch sites. */
const val LAUNCH_SITE_SHEET_RADIUS_DEGREES = 0.25

private const val MAX_LONGITUDE_RADIUS_DEGREES = 1.0
private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0
private const val DETAIL_SEPARATOR = " · "
private const val DAYS_IN_WEEK = 7L
private const val BEST_RATING = 2
private const val METERS_PER_KILOMETER = 1000.0
private const val METERS_PER_MILE = 1609.344
private const val FEET_PER_METER = 3.28084
private const val WHOLE_NUMBER_FROM = 10.0
private const val MIN_DISTANCE = 0.1
private const val COORDINATE_DECIMALS = 4
private const val EARTH_RADIUS_METERS = 6_371_000.0
private const val HALF_TURN_DEGREES = 180.0
/** Like a tap on the map, which selects a favorite within this reach. */
private const val SAME_PLACE_METERS = 200.0
