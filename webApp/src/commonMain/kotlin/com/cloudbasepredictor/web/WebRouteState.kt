package com.cloudbasepredictor.web

import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateAfter
import com.cloudbasepredictor.data.forecast.selectedDayIndex
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SharedFavorite

enum class WebDestination(
    val slug: String,
    val label: String,
) {
    Map(slug = "map", label = "Map"),
    Forecast(slug = ForecastLink.SLUG, label = "Forecast"),
    Settings(slug = "settings", label = "Settings"),
    About(slug = "about", label = "About"),
}

data class WebRouteState(
    val destination: WebDestination = WebDestination.Forecast,
    val location: PlaceLocation? = null,
    val model: ForecastModel = ForecastModel.ICON_SEAMLESS,
    val mode: ForecastMode = ForecastMode.THERMIC,
    val dayIndex: Int = 0,
    /** The hour of the Stüve chart, or null when the address names none: then the one chosen for the place counts. */
    val hour: Int? = null,
    /**
     * The calendar date behind [dayIndex], see [withSelectedDate], or null for the first day. The address
     * then names no date, so that a bookmark or a tab opened again tomorrow shows the new today.
     */
    val selectedDate: String? = null,
)

/**
 * Ties the day to a calendar date, so that a selected Saturday stays Saturday after midnight.
 * `day=N` of an old link counts from [firstDateWhenOpened], the first day shown then; a day that is over
 * becomes [firstDate], the first day shown now, and a day after [lastDate] becomes that one.
 */
fun WebRouteState.withSelectedDate(
    firstDateWhenOpened: String,
    firstDate: String = firstDateWhenOpened,
    lastDate: String? = null,
): WebRouteState {
    val linkedDate = linkedDate(firstDateWhenOpened)
    val date = if (lastDate != null && linkedDate != null) minOf(linkedDate, lastDate) else linkedDate
    val index = selectedDayIndex(date, firstDate)
    return copy(dayIndex = index, selectedDate = date.takeIf { index > 0 })
}

/** Why another day is shown than the one asked for with [date]. */
sealed interface UnavailableDay {
    val date: String

    data class Over(override val date: String) : UnavailableDay

    data class TooFar(override val date: String) : UnavailableDay
}

/** The day this address asks for when the forecast from [firstDateWhenOpened] to [lastDate] has no such day. */
fun WebRouteState.unavailableDay(firstDateWhenOpened: String, lastDate: String?): UnavailableDay? {
    val date = linkedDate(firstDateWhenOpened) ?: return null
    return when {
        date < firstDateWhenOpened -> UnavailableDay.Over(date)
        lastDate != null && date > lastDate -> UnavailableDay.TooFar(date)
        else -> null
    }
}

private fun WebRouteState.linkedDate(firstDateWhenOpened: String): String? =
    selectedDate ?: isoDateAfter(firstDateWhenOpened, dayIndex)

/**
 * A transition is a *navigation* (deserves a real browser-history entry) when it changes the
 * destination or the location, and a *transient* view-state change otherwise. Model, mode
 * (Thermic/Wind/Cloud/Stüve), day-chip, and Stüve-hour changes within the same destination and
 * location are transient — they should replace the current entry so Back does not step through every
 * chip tap or scrub before leaving the screen. So is a new name for the same point (a renamed favorite).
 */
fun isRouteNavigation(previous: WebRouteState, next: WebRouteState): Boolean =
    previous.destination != next.destination ||
        !previous.location.isSamePoint(next.location)

private fun PlaceLocation?.isSamePoint(other: PlaceLocation?): Boolean =
    this?.copy(name = null) == other?.copy(name = null)

/** This view at [location]. The hour belongs to its point: another one starts with the hour chosen there. */
fun WebRouteState.movedTo(location: PlaceLocation): WebRouteState =
    copy(location = location, hour = hour.takeIf { location.isSamePoint(this.location) })

/**
 * Whether [next] gets an entry of its own in the history. A forecast that follows the map gets one for all
 * moves in a row ([isMapMoveEntry]: the current entry is it), so one step back is the place before them.
 */
fun addsHistoryEntry(
    previous: WebRouteState,
    next: WebRouteState,
    isMapMove: Boolean,
    isMapMoveEntry: Boolean,
): Boolean = isRouteNavigation(previous, next) && !(isMapMove && isMapMoveEntry)

/** This earlier entry of the history with the model that was chosen on [left], the page after it. */
fun WebRouteState.reenteredFrom(left: WebRouteState): WebRouteState =
    if (model == left.model) this else copy(model = left.model, dayIndex = 0, selectedDate = null)

object WebRouteStateCodec {
    const val PROJECT_BASE_PATH: String = "/CloudbasePredictor/"

    fun decode(
        fragment: String?,
        defaultModel: ForecastModel = ForecastModel.ICON_SEAMLESS,
    ): WebRouteState {
        val normalized = fragment
            .orEmpty()
            .substringAfter('#')
            .trim()
        val slug = normalized.substringBefore('?').trim('/')
        val parameters = decodeFragmentParameters(normalized)
        val location = decodeLocation(parameters)
        val destination = resolveDestination(slug, location)
        val model = parameters["model"]
            ?.let(ForecastModel::fromApiName)
            ?: defaultModel
        val mode = parameters["view"]
            ?.uppercase()
            ?.let { value -> ForecastMode.entries.firstOrNull { it.name == value } }
            ?: ForecastMode.THERMIC

        val date = parameters["date"]?.takeIf { it.length == ISO_DATE_LENGTH && epochDayOfIsoDate(it) != null }

        return WebRouteState(
            destination = destination,
            location = location,
            model = model,
            mode = mode,
            dayIndex = parameters["day"]?.toIntOrNull()?.takeIf { it in ForecastLink.DAY_INDICES } ?: 0,
            hour = parameters["hour"]?.toIntOrNull()?.takeIf { it in ForecastLink.HOURS },
            selectedDate = date,
        )
    }

    fun encodeFragment(state: WebRouteState): String {
        val path = "#/${state.destination.slug}"
        val location = state.location ?: return path
        val link = ForecastLink(location, state.model, state.mode, state.dayIndex, state.hour, state.selectedDate)
        return "$path?${link.toQuery()}"
    }

    fun encodePath(
        state: WebRouteState,
        basePath: String = PROJECT_BASE_PATH,
    ): String = normalizeBasePath(basePath) + encodeFragment(state)

    private fun normalizeBasePath(basePath: String): String {
        val normalized = basePath.trim().trim('/')
        return if (normalized.isEmpty()) "/" else "/$normalized/"
    }

    internal fun percentDecode(value: String): String {
        val bytes = mutableListOf<Byte>()
        var index = 0
        while (index < value.length) {
            when {
                value[index] == '%' && index + 2 < value.length -> {
                    val decoded = value.substring(index + 1, index + PERCENT_ESCAPE_LENGTH)
                        .toIntOrNull(HEX_RADIX)
                    if (decoded != null) {
                        bytes += decoded.toByte()
                        index += PERCENT_ESCAPE_LENGTH
                    } else {
                        bytes += '%'.code.toByte()
                        index++
                    }
                }
                value[index] == '+' -> {
                    bytes += ' '.code.toByte()
                    index++
                }
                else -> {
                    bytes += value[index].toString().encodeToByteArray().toList()
                    index++
                }
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    /**
     * The empty fragment (`#/`) opens the Map, matching the Android app's start destination.
     * Legacy share links used the empty slug with `lat`/`lon` parameters to encode a forecast
     * (`#/?lat=…`); those keep resolving to the forecast so existing links do not break. The old
     * `#/favorites` route is redirected to the Map (favorites are now surfaced from the Map, not a
     * dedicated tab).
     */
    private fun resolveDestination(slug: String, location: PlaceLocation?): WebDestination = when {
        slug.isEmpty() -> if (location != null) WebDestination.Forecast else WebDestination.Map
        slug == LEGACY_FAVORITES_SLUG -> WebDestination.Map
        else -> WebDestination.entries.firstOrNull { it.slug == slug } ?: WebDestination.Map
    }

    private fun decodeLocation(parameters: Map<String, String>): PlaceLocation? {
        val latitude = parameters["lat"]?.toDoubleOrNull() ?: Double.NaN
        val longitude = parameters["lon"]?.toDoubleOrNull() ?: Double.NaN
        return if (latitude.isValidLatitude() && longitude.isValidLongitude()) {
            PlaceLocation(
                latitude = latitude,
                longitude = longitude,
                name = parameters["name"]?.trim()?.takeIf(String::isNotEmpty),
            )
        } else {
            null
        }
    }

    private fun Double.isValidLatitude(): Boolean = isFinite() && this in MIN_LATITUDE..MAX_LATITUDE

    private fun Double.isValidLongitude(): Boolean = isFinite() && this in MIN_LONGITUDE..MAX_LONGITUDE

    private const val LEGACY_FAVORITES_SLUG = "favorites"
    private const val HEX_RADIX = 16
    private const val PERCENT_ESCAPE_LENGTH = 3
    private const val ISO_DATE_LENGTH = 10
    private const val MIN_LATITUDE = -90.0
    private const val MAX_LATITUDE = 90.0
    private const val MIN_LONGITUDE = -180.0
    private const val MAX_LONGITUDE = 180.0
}

/**
 * The places of a link of shared favorites, which the page at [FavoritesShareLink.PATH] forwards to the map
 * in [PARAMETER]. The route keeps nothing of them.
 */
object SharedFavoritesRoute {
    /** Kept in step with resources/favorites/index.html. */
    const val PARAMETER: String = "favorites"

    /** The places in [fragment] as [FavoritesShareLink.decode] gives them: empty for a link cut short. */
    fun decode(fragment: String?): List<SharedFavorite>? =
        parameter(fragment)?.let(FavoritesShareLink::decodePayload)

    /** Whether the address still carries a link of favorites, one that was read or one that was no good. */
    fun isIn(fragment: String?): Boolean = parameter(fragment) != null

    private fun parameter(fragment: String?): String? = decodeFragmentParameters(fragment)[PARAMETER]
}

/**
 * The parameters after `?` in the address after `#`, decoded; none for an address longer than any
 * that this app makes, which would only cost time to decode.
 */
private fun decodeFragmentParameters(fragment: String?): Map<String, String> =
    fragment.orEmpty().takeIf { it.length <= MAX_FRAGMENT_LENGTH }.orEmpty()
        .substringAfter('#').trim().substringAfter('?', missingDelimiterValue = "")
        .split('&')
        .mapNotNull { entry ->
            val separator = entry.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            WebRouteStateCodec.percentDecode(entry.substring(0, separator)) to
                WebRouteStateCodec.percentDecode(entry.substring(separator + 1))
        }
        .toMap()

/** A percent-encoded link of favorites of the longest kind that [FavoritesShareLink.decode] still reads. */
private const val MAX_FRAGMENT_LENGTH = FavoritesShareLink.MAX_PAYLOAD_LENGTH * 3
