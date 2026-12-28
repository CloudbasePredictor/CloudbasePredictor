@file:Suppress("MatchingDeclarationName", "ReturnCount")

package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import kotlin.math.abs

/** Signals that a selected forecast day cannot supply the shared chart renderers. */
class IncompleteForecastDataException : IllegalArgumentException("Forecast data is incomplete.")

/**
 * Checks every offered daytime hour inside the requested window before a forecast enters a cache.
 * A fallback model may legitimately return fewer daily rows than the requested horizon.
 * Sparse schedules are valid, but a present hour must supply its required surface inputs.
 */
fun HourlyForecastData.hasRequiredForecastWindow(forecastDays: Int): Boolean {
    if (forecastDays <= 0 || dailyForecasts.isEmpty()) return false
    val pointsByDate = pointsByDate()
    return dailyForecasts.take(forecastDays).all { day -> pointsByDate.isCompleteDay(day.date) }
}

/** True when every saved day of the [forecastDays] is complete: an older version could save one with a gap. */
fun HourlyForecastData.hasCompleteDays(forecastDays: Int): Boolean =
    hasRequiredForecastWindow(minOf(forecastDays, dailyForecasts.size))

/**
 * The downloaded forecast as far as the charts can draw it: the requested days up to, not including,
 * the first day with a gap. A gap in a later day of a model run so costs only the days from that one on.
 *
 * Throws [IncompleteForecastDataException] when the first day has a gap, or when the forecast ends, with a
 * gap or without one, before the [shownDays] that the forecast it would replace still has from today on:
 * that one is kept then.
 */
fun HourlyForecastData.acceptedForecastWindow(forecastDays: Int, shownDays: Int = 0): HourlyForecastData {
    val pointsByDate = pointsByDate()
    val requested = dailyForecasts.take(forecastDays.coerceAtLeast(0))
    val complete = requested.takeWhile { day -> pointsByDate.isCompleteDay(day.date) }
    // An answer that ends early without a gap counts like one with a gap after its last day.
    val endsEarly = complete.size < forecastDays
    if (complete.isEmpty() || (endsEarly && complete.size < shownDays)) throw IncompleteForecastDataException()
    if (complete.size == requested.size) return this
    val firstGap = requested[complete.size].date
    return copy(
        dailyForecasts = complete,
        hourlyPoints = hourlyPoints.filter { it.date < firstGap },
    )
}

/** [acceptedForecastWindow] that asks for the days of the shown forecast only when this one ends early. */
suspend fun HourlyForecastData.acceptedForecastWindow(
    forecastDays: Int,
    shownDays: suspend () -> Int,
): HourlyForecastData =
    if (dailyForecasts.size >= forecastDays && hasRequiredForecastWindow(forecastDays)) {
        this
    } else {
        acceptedForecastWindow(forecastDays, shownDays())
    }

private fun Map<String, List<HourlyPoint>>.isCompleteDay(date: String): Boolean {
    val daytimePoints = this[date].orEmpty().filter { it.hour in FIRST_FORECAST_HOUR..LAST_FORECAST_HOUR }
    return daytimePoints.isNotEmpty() &&
        daytimePoints.all { it.temperature2mC != null && it.dewPoint2mC != null } &&
        daytimePoints.any { it.hasRenderableWindInputs() }
}

/** Checks the same selected-date and hourly requirements used by ready-state creation. */
fun HourlyForecastData.hasRequiredForecastInputs(
    dayIndex: Int,
    stuveHour: Int,
): Boolean = validatedSelection(dayIndex, stuveHour) != null

internal data class ValidatedForecastSelection(
    val hourlyDayIndex: Int,
    val stuveHour: Int,
)

internal fun HourlyForecastData.validatedSelection(
    dayIndex: Int,
    stuveHour: Int,
): ValidatedForecastSelection? {
    val selectedDate = dailyForecasts.getOrNull(dayIndex)?.date ?: return null
    val pointsByDate = pointsByDate()
    val hourlyDayIndex = pointsByDate.keys.sorted().indexOf(selectedDate)
    if (hourlyDayIndex < 0) return null
    val daytimePoints = pointsByDate[selectedDate].orEmpty()
        .filter { it.hour in FIRST_FORECAST_HOUR..LAST_FORECAST_HOUR }
    if (daytimePoints.isEmpty()) return null

    val boundedHour = stuveHour.coerceIn(FIRST_FORECAST_HOUR, LAST_FORECAST_HOUR)
    val stuvePoint = daytimePoints.firstOrNull { it.hour == boundedHour }
        ?: daytimePoints.minByOrNull { point -> abs(point.hour - boundedHour) }
        ?: return null
    // This surface pair also supplies the thermic renderer's required daytime inputs.
    if (stuvePoint.temperature2mC == null || stuvePoint.dewPoint2mC == null) return null
    if (daytimePoints.none { point -> point.hasRenderableWindInputs() }) return null

    return ValidatedForecastSelection(hourlyDayIndex = hourlyDayIndex, stuveHour = stuvePoint.hour)
}

private fun HourlyPoint.hasRenderableWindInputs(): Boolean {
    val hasSurfaceWind = windSpeed10mKmh != null && windDirection10mDeg != null
    val hasPressureLevelWind = pressureLevels.any { level ->
        !level.isSynthetic &&
            level.geopotentialHeightM != null &&
            level.windSpeedKmh != null &&
            level.windDirectionDeg != null
    }
    return hasSurfaceWind || hasPressureLevelWind
}

internal const val FIRST_FORECAST_HOUR = 6
internal const val LAST_FORECAST_HOUR = 22
