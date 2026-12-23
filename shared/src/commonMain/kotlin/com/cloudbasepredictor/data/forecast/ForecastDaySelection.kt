package com.cloudbasepredictor.data.forecast

/**
 * Position of the selected calendar date counted from [today]. No selection and a day that is over
 * both mean today, so a selected Saturday stays Saturday until it ends.
 */
fun selectedDayIndex(selectedDate: String?, today: String): Int {
    val selectedDay = selectedDate?.let(::epochDayOfIsoDate)
    val firstDay = epochDayOfIsoDate(today)
    return if (selectedDay == null || firstDay == null) 0 else (selectedDay - firstDay).coerceAtLeast(0).toInt()
}

/** The calendar date [days] after [date], or null when [date] is not a yyyy-MM-dd calendar date. */
fun isoDateAfter(date: String, days: Int): String? = epochDayOfIsoDate(date)?.let { isoDateOfEpochDay(it + days) }
