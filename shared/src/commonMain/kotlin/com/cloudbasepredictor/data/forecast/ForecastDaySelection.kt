package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData

/**
 * Position of the selected calendar date among the shown days, which start at [firstDate]. No
 * selection and a day that is over both mean the first day, so a selected Saturday stays Saturday
 * until it ends.
 */
fun selectedDayIndex(selectedDate: String?, firstDate: String): Int {
    val selectedDay = selectedDate?.let(::epochDayOfIsoDate)
    val firstDay = epochDayOfIsoDate(firstDate)
    return if (selectedDay == null || firstDay == null) 0 else (selectedDay - firstDay).coerceAtLeast(0).toInt()
}

/** The first day shown: today, or the first forecast day when the device clock is behind it. */
fun HourlyForecastData.firstShownDateAt(nowMillis: Long): String =
    maxOf(localDateAt(nowMillis), dailyForecasts.firstOrNull()?.date.orEmpty())

/** The calendar date [days] after [date], or null when [date] is not a yyyy-MM-dd calendar date. */
fun isoDateAfter(date: String, days: Int): String? = epochDayOfIsoDate(date)?.let { isoDateOfEpochDay(it + days) }
