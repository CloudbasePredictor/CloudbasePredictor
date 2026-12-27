package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.forecast.endOfFirstDayMillis
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.domain.forecast.THERMAL_CLOUD_BASE_CLEARANCE_KM
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.buildThermicChartFromData
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * The version of [summarizeForecast]. A stored summary of another version is calculated again, so raise it
 * with every change to the rule below or to the thermal calculation behind the thermic chart.
 */
const val PLACES_SUMMARY_VERSION = 3

/** The first and the last hour, local time, that count for a day. */
const val SUMMARY_FIRST_HOUR = 8
const val SUMMARY_LAST_HOUR = 20

/** Thermals reach at least this high above the place: the lower of the thermal top and the cloud base. */
const val GOOD_HOUR_MIN_HEIGHT_M = 600

/** The climb of the strongest thermal of the hour, m/s. */
const val GOOD_HOUR_MIN_CLIMB_MPS = 1.8f

/** The wind at the height of the place, the 10 m wind of the wind chart, km/h. */
const val GOOD_HOUR_MAX_WIND_KMH = 20.0

/** The 10 m gusts, km/h. */
const val GOOD_HOUR_MAX_GUST_KMH = 30.0

/** The rain of the hour, mm. */
const val GOOD_HOUR_MAX_RAIN_MM = 0.1

/** So many good hours in a row make a full day. */
const val FULL_DAY_HOURS_IN_A_ROW = 3

/** The days a summary covers: a week from today, and the day before for a forecast saved yesterday. */
const val SUMMARY_MAX_DAYS = 8

/** The days of one forecast as the list of places shows them. */
@Serializable
data class ForecastSummary(
    val version: Int,
    /** True when the terrain heights around the place were known: the thermal calculation uses them. */
    val terrainKnown: Boolean,
    val days: List<DaySummary>,
    /** When the first day of the forecast ends at the place, UTC millis; the forecast needs a refresh then. */
    val firstDayEndsAtMillis: Long? = null,
)

/** How a day looks for flying, by the rule of [summarizeForecast]. */
@Serializable
data class DaySummary(
    /** The calendar date, yyyy-MM-dd. */
    val date: String,
    /** The good hours, earliest first. */
    val goodHours: List<GoodHour>,
    /** The highest the thermals reach above the place in a good hour, metres; null without good hours. */
    val bestHeightM: Int?,
    /** Why the day has no good hour; null when it has one. */
    val reason: NoFlyingReason?,
    /** The strongest wind or gust over its limit, km/h, when [reason] is [NoFlyingReason.WIND]. */
    val windKmh: Int? = null,
) {
    val kind: DayKind
        get() = when {
            goodHours.isEmpty() -> DayKind.NONE
            longestRun(goodHours.map(GoodHour::hour)) >= FULL_DAY_HOURS_IN_A_ROW -> DayKind.FULL
            else -> DayKind.SHORT
        }
}

/** One good hour and the climb of its strongest thermal, m/s, for the colour of the chart. */
@Serializable
data class GoodHour(val hour: Int, val climbMps: Float)

enum class DayKind {
    /** At least [FULL_DAY_HOURS_IN_A_ROW] good hours in a row. */
    FULL,

    /** Good hours, but not as many in a row. */
    SHORT,

    NONE,
}

/** What kept most daylight hours of a day from being good; see [summarizeForecast]. */
enum class NoFlyingReason { RAIN, WIND, LOW, WEAK }

/**
 * The summary of every day of [hourlyData] from the model the thermic chart draws: the same
 * [buildThermicChartFromData], so the list cannot contradict the chart. An hour from [SUMMARY_FIRST_HOUR] to
 * [SUMMARY_LAST_HOUR] is good when the thermals reach [GOOD_HOUR_MIN_HEIGHT_M] above the place, climb at least
 * [GOOD_HOUR_MIN_CLIMB_MPS], the wind is at most [GOOD_HOUR_MAX_WIND_KMH], the gusts at most
 * [GOOD_HOUR_MAX_GUST_KMH] and the rain at most [GOOD_HOUR_MAX_RAIN_MM]. Missing gusts do not count against
 * an hour. An hour is unknown when it lacks the data for its thermals, or when it would be good if the wind and the
 * rain were known. A day without the data of the chart is left out, and so is a day without a good hour that has an
 * unknown one: only rain or wind can still name its reason, when they rule out more than half of its daylight hours.
 *
 * A day without a good hour names the reason of most of its daylight hours: those the forecast marks as day, as the
 * surface heating of the chart does, so that the dark hours of a winter evening do not make every day "low". Hours
 * without that mark count as day.
 */
fun summarizeForecast(hourlyData: HourlyForecastData, maxDays: Int = SUMMARY_MAX_DAYS): ForecastSummary {
    val pointsByDate = hourlyData.pointsByDate()
    val dates = pointsByDate.keys.sorted()
    val elevationKm = (hourlyData.elevation ?: 0.0).toFloat() / KM_IN_M
    val days = dates.take(maxDays).mapIndexedNotNull { dayIndex, date ->
        val chart = try {
            buildThermicChartFromData(hourlyData, dayIndex)
        } catch (_: IncompleteForecastDataException) {
            return@mapIndexedNotNull null
        }
        summarizeDay(date, chart, pointsByDate.getValue(date), elevationKm)
    }
    return ForecastSummary(
        version = PLACES_SUMMARY_VERSION,
        terrainKnown = hourlyData.terrainHeightsM != null,
        days = days,
        firstDayEndsAtMillis = hourlyData.endOfFirstDayMillis(),
    )
}

private fun summarizeDay(
    date: String,
    chart: ThermicForecastChartUiModel,
    points: List<HourlyPoint>,
    elevationKm: Float,
): DaySummary? {
    val pointsByHour = points.associateBy(HourlyPoint::hour)
    val scores = (SUMMARY_FIRST_HOUR..SUMMARY_LAST_HOUR).mapNotNull { hour ->
        pointsByHour[hour]?.let { scoreHour(hour, it, chart, elevationKm) }
    }
    val good = scores.filter { it.reason == null && !it.isUnknown }
    val daylight = scores.filter { pointsByHour[it.hour]?.isDaylight != false }.ifEmpty { scores }
    val reason = if (good.isEmpty()) dayReason(daylight) else null
    if (reason != null && (chart.isDataMissing || daylight.any { it.isUnknown })) {
        val ruledOutHours = daylight.count { it.reason.isWeather }
        if (!reason.isWeather || ruledOutHours <= daylight.size - ruledOutHours) return null
    }
    return DaySummary(
        date = date,
        goodHours = good.map { GoodHour(it.hour, (it.climbMps * TENTHS).roundToInt() / TENTHS) },
        bestHeightM = good.maxOfOrNull { it.heightM },
        reason = reason,
        windKmh = if (reason == NoFlyingReason.WIND) {
            scores.filter { it.reason == NoFlyingReason.WIND }.maxOf { it.windOverLimitKmh }.roundToInt()
        } else {
            null
        },
    )
}

/** An hour that the forecast does not mark counts as day. */
private val HourlyPoint.isDaylight: Boolean get() = isDay?.let { it > IS_DAY_THRESHOLD } != false

/** True for a reason that stands whatever the thermals are. */
private val NoFlyingReason?.isWeather: Boolean get() = this == NoFlyingReason.RAIN || this == NoFlyingReason.WIND

private class HourScore(
    val hour: Int,
    val heightM: Int,
    val climbMps: Float,
    val reason: NoFlyingReason?,
    val windOverLimitKmh: Double,
    /** True when the hour has no reason, and may not be good either, for want of data. */
    val isUnknown: Boolean,
)

private fun scoreHour(
    hour: Int,
    point: HourlyPoint,
    chart: ThermicForecastChartUiModel,
    elevationKm: Float,
): HourScore {
    val minute = hour * MINUTES_PER_HOUR
    val cells = chart.cells.filter { it.startMinuteOfDayLocal == minute }
    val cloudBaseKm = chart.slotDiagnostics.firstOrNull { it.startMinuteOfDayLocal == minute }?.cloudBaseKm
    val heightM = usableHeightM(cells.maxOfOrNull { it.endAltitudeKm }, cloudBaseKm, elevationKm)
    val climbMps = cells.maxOfOrNull { it.strengthMps } ?: 0f
    val windOverLimitKmh = windOverLimitKmh(point)
    val areThermalsUnknown = minute in chart.missingHeatingSlots
    val reason = when {
        (point.precipitationMm ?: 0.0) > GOOD_HOUR_MAX_RAIN_MM -> NoFlyingReason.RAIN
        windOverLimitKmh > 0.0 -> NoFlyingReason.WIND
        areThermalsUnknown -> null
        heightM < GOOD_HOUR_MIN_HEIGHT_M -> NoFlyingReason.LOW
        climbMps < GOOD_HOUR_MIN_CLIMB_MPS -> NoFlyingReason.WEAK
        else -> null
    }
    val isUnknown = reason == null &&
        (areThermalsUnknown || point.precipitationMm == null || point.windSpeed10mKmh == null)
    return HourScore(hour, heightM, climbMps, reason, windOverLimitKmh, isUnknown)
}

/** Above the place, metres: the lower of the thermal top and the cloud base less its clearance. */
private fun usableHeightM(topKm: Float?, cloudBaseKm: Float?, elevationKm: Float): Int {
    val usableTopKm = topKm?.let { top -> cloudBaseKm?.let { minOf(top, it - THERMAL_CLOUD_BASE_CLEARANCE_KM) } ?: top }
    return usableTopKm?.let { ((it - elevationKm) * KM_IN_M).roundToInt() }?.coerceAtLeast(0) ?: 0
}

/** The wind or gust that is too strong, the stronger of them; 0 when neither is or neither is known. */
private fun windOverLimitKmh(point: HourlyPoint): Double {
    val gust = point.windGusts10mKmh?.takeIf { it > GOOD_HOUR_MAX_GUST_KMH } ?: 0.0
    val wind = point.windSpeed10mKmh?.takeIf { it > GOOD_HOUR_MAX_WIND_KMH } ?: 0.0
    return maxOf(gust, wind)
}

/** The reason of the most hours; a tie goes to the reason named first in [NoFlyingReason]. */
private fun dayReason(scores: List<HourScore>): NoFlyingReason {
    val counts = scores.mapNotNull { it.reason }.groupingBy { it }.eachCount()
    return NoFlyingReason.entries.maxByOrNull { counts[it] ?: 0 }
        ?.takeIf { (counts[it] ?: 0) > 0 }
        ?: NoFlyingReason.LOW
}

private fun longestRun(hours: List<Int>): Int {
    var longest = 0
    var run = 0
    var previous: Int? = null
    hours.forEach { hour ->
        run = if (previous == hour - 1) run + 1 else 1
        longest = maxOf(longest, run)
        previous = hour
    }
    return longest
}

private const val KM_IN_M = 1000f
private const val MINUTES_PER_HOUR = 60
private const val TENTHS = 10f
private const val IS_DAY_THRESHOLD = 0.5
