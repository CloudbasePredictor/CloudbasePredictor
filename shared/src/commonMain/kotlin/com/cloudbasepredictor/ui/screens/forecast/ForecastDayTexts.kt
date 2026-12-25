@file:Suppress("MagicNumber", "ReturnCount")

package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.WeatherCode
import com.cloudbasepredictor.model.WeatherCondition
import com.cloudbasepredictor.util.toFixedDecimalString

/** A forecast day as a calendar date, read from its yyyy-MM-dd text. */
data class ForecastDate(val year: Int, val month: Int, val day: Int) {
    /** 0 for Sunday to 6 for Saturday. */
    val dayOfWeek: Int
        get() {
            val adjustedYear = if (month < 3) year - 1 else year
            return (
                adjustedYear + adjustedYear / 4 - adjustedYear / 100 + adjustedYear / 400 +
                    WEEKDAY_MONTH_OFFSETS[month - 1] + day
                ).mod(DAYS_PER_WEEK)
        }

    /** The yyyy-MM-dd text of this date. */
    fun toIsoString(): String =
        "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

    companion object {
        /** The date of [isoDate], or null when it is not a valid yyyy-MM-dd date. */
        fun parse(isoDate: String): ForecastDate? {
            val parts = isoDate.split('-')
            if (parts.size != 3) return null
            val year = parts[0].toIntOrNull() ?: return null
            val month = parts[1].toIntOrNull() ?: return null
            val day = parts[2].toIntOrNull() ?: return null
            if (month !in 1..12) return null
            val maxDay = DAYS_IN_MONTH[month - 1] + if (month == 2 && isLeapYear(year)) 1 else 0
            if (day !in 1..maxDay) return null
            return ForecastDate(year, month, day)
        }
    }
}

/** The words of the day chips and the forecast summary; each platform takes them from its own catalog. */
interface ForecastTexts {
    val today: String

    /** The short weekday, or null when the language has none; the day and month stand in then. */
    fun weekday(date: ForecastDate): String?

    /** The day and the short month, for example "25 Dec". */
    fun dayMonth(date: ForecastDate): String

    fun weather(condition: WeatherCondition): String

    /** A temperature in degrees Celsius, given with one decimal. */
    fun celsius(value: String): String

    /** The summary while the selected day has no data yet. */
    fun pending(mode: ForecastMode, place: String): String

    /** The summary of a day; [high] and [low] are already formatted by [celsius]. */
    fun summary(mode: ForecastMode, day: String, place: String, weather: String, high: String, low: String): String
}

/** One chip per day; only the date that is [today] at the forecast location is called today. */
fun buildForecastDayChips(
    days: List<DailyForecast>,
    today: String?,
    texts: ForecastTexts,
): List<ForecastDayChipUiModel> = days.map { day -> buildForecastDayChip(day.date, day.date == today, texts) }

/** The chip of the day [isoDate]: today, else its weekday, with the day and month below. */
fun buildForecastDayChip(isoDate: String, isToday: Boolean, texts: ForecastTexts): ForecastDayChipUiModel {
    val date = ForecastDate.parse(isoDate)
    return ForecastDayChipUiModel(
        title = when {
            isToday -> texts.today
            date == null -> isoDate
            else -> texts.weekday(date) ?: texts.dayMonth(date)
        },
        subtitle = date?.let(texts::dayMonth) ?: isoDate,
        date = isoDate,
    )
}

/** The day and month of [isoDate] in the words of [texts], or the date itself when it cannot be read. */
fun formatForecastDayMonth(isoDate: String, texts: ForecastTexts): String =
    ForecastDate.parse(isoDate)?.let(texts::dayMonth) ?: isoDate

/** The summary of the selected day, read out as the description of the charts. */
fun buildForecastSummary(
    texts: ForecastTexts,
    mode: ForecastMode,
    place: SavedPlace,
    days: List<DailyForecast>,
    selectedDayIndex: Int,
    today: String?,
): String {
    val selectedDay = days.getOrNull(selectedDayIndex) ?: return texts.pending(mode, place.name)
    val dayTitle = if (selectedDay.date == today) texts.today else formatForecastDayMonth(selectedDay.date, texts)
    return texts.summary(
        mode = mode,
        day = dayTitle,
        place = place.name,
        weather = texts.weather(WeatherCode.condition(selectedDay.weatherCode)),
        high = texts.celsius(selectedDay.maxTemperatureCelsius.toFixedDecimalString(1)),
        low = texts.celsius(selectedDay.minTemperatureCelsius.toFixedDecimalString(1)),
    )
}

private fun isLeapYear(year: Int): Boolean = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

private const val DAYS_PER_WEEK = 7
private val WEEKDAY_MONTH_OFFSETS = intArrayOf(0, 3, 2, 5, 0, 3, 5, 1, 4, 6, 2, 4)
private val DAYS_IN_MONTH = intArrayOf(31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31)
