package com.cloudbasepredictor.data.forecast

/** How long ago a forecast was downloaded, in the unit shown to the user. */
data class ForecastAge(val value: Int, val unit: ForecastAgeUnit)

enum class ForecastAgeUnit { MINUTES, HOURS, DAYS }

/** Minutes below an hour (at least one), then full hours, and full days from 48 hours. */
fun forecastAge(fetchedAtMillis: Long, nowMillis: Long): ForecastAge {
    val minutes = ((nowMillis - fetchedAtMillis) / MILLIS_PER_MINUTE).coerceAtLeast(1).toInt()
    val hours = minutes / MINUTES_PER_HOUR
    return when {
        hours < 1 -> ForecastAge(minutes, ForecastAgeUnit.MINUTES)
        hours < FIRST_HOUR_IN_DAYS -> ForecastAge(hours, ForecastAgeUnit.HOURS)
        else -> ForecastAge(hours / HOURS_PER_DAY, ForecastAgeUnit.DAYS)
    }
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60
private const val HOURS_PER_DAY = 24
private const val FIRST_HOUR_IN_DAYS = 48
