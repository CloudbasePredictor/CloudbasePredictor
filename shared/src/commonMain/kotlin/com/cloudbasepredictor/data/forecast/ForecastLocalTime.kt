@file:Suppress("MagicNumber")

package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData

/** UTC offset of [timeZoneId] at [epochMillis], or null when the platform does not know the zone. */
internal expect fun utcOffsetSecondsAt(timeZoneId: String, epochMillis: Long): Int?

/** The calendar date (yyyy-MM-dd) at the forecast location. */
fun HourlyForecastData.localDateAt(epochMillis: Long): String = isoDateOfEpochDay(localEpochDayAt(epochMillis))

/** The first moment of the next calendar day at the forecast location. */
fun HourlyForecastData.nextLocalMidnightMillis(nowMillis: Long): Long =
    startOfLocalDayMillis(localEpochDayAt(nowMillis) + 1)

/** Drops the days that are over at the forecast location; the first remaining day is today or later. */
fun HourlyForecastData.withoutPastDays(nowMillis: Long): HourlyForecastData {
    val today = localDateAt(nowMillis)
    if (dailyForecasts.none { it.date < today } && hourlyPoints.none { it.date < today }) return this
    return copy(
        dailyForecasts = dailyForecasts.filter { it.date >= today },
        hourlyPoints = hourlyPoints.filter { it.date >= today },
    )
}

/** When the first forecast day ends at the forecast location, or null without a readable date. */
internal fun HourlyForecastData.endOfFirstDayMillis(): Long? =
    dailyForecasts.firstOrNull()?.date?.let(::epochDayOfIsoDate)?.let { startOfLocalDayMillis(it + 1) }

private fun HourlyForecastData.localEpochDayAt(epochMillis: Long): Long =
    (epochMillis + offsetMillisAt(epochMillis)).floorDiv(DAY_MILLIS)

private fun HourlyForecastData.startOfLocalDayMillis(epochDay: Long): Long {
    val localMidnight = epochDay * DAY_MILLIS
    val guess = localMidnight - offsetMillisAt(localMidnight - utcOffsetSeconds * SECOND_MILLIS)
    val corrected = localMidnight - offsetMillisAt(guess)
    // Where clocks change at midnight, the earlier candidate can still belong to the previous day.
    return listOf(guess, corrected).filter { localEpochDayAt(it) >= epochDay }.minOrNull() ?: guess
}

/** The zone rules win over the offset of the response, which ignores a later clock change. */
private fun HourlyForecastData.offsetMillisAt(epochMillis: Long): Long {
    val offsetSeconds = timezone?.takeIf(String::isNotBlank)?.let { utcOffsetSecondsAt(it, epochMillis) }
    return (offsetSeconds ?: utcOffsetSeconds) * SECOND_MILLIS
}

/** Formats days since 1970-01-01 as yyyy-MM-dd (proleptic Gregorian calendar). */
fun isoDateOfEpochDay(epochDay: Long): String {
    val shifted = epochDay + 719_468
    val era = shifted.floorDiv(146_097)
    val dayOfEra = shifted - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val shiftedMonth = (5 * dayOfYear + 2) / 153
    val day = dayOfYear - (153 * shiftedMonth + 2) / 5 + 1
    val month = if (shiftedMonth < 10) shiftedMonth + 3 else shiftedMonth - 9
    val year = yearOfEra + era * 400 + if (month <= 2) 1 else 0
    return "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
}

/** Days since 1970-01-01, or null when [date] is not a yyyy-MM-dd calendar date. */
fun epochDayOfIsoDate(date: String): Long? {
    val parts = date.split('-').map(String::toLongOrNull)
    val (year, month, day) = parts.takeIf { it.size == 3 }?.filterNotNull()?.takeIf { it.size == 3 } ?: return null
    val shiftedYear = if (month <= 2) year - 1 else year
    val era = shiftedYear.floorDiv(400)
    val yearOfEra = shiftedYear - era * 400
    val dayOfYear = (153 * (if (month > 2) month - 3 else month + 9) + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return (era * 146_097 + dayOfEra - 719_468).takeIf { isoDateOfEpochDay(it) == date }
}

private const val SECOND_MILLIS = 1_000L
private const val DAY_MILLIS = 86_400_000L
