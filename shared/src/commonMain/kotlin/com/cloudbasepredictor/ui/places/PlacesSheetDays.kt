package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.ui.screens.forecast.ForecastDate
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastTexts
import com.cloudbasepredictor.ui.screens.forecast.buildForecastDayChip

/**
 * The columns of the Favorites sheet: today and the days after it, on the clock of the device. The map has no
 * forecast of its own to take its days from, as the forecast screen does.
 */
fun placesSheetDays(
    nowMillis: Long,
    timeFormat: LocalTimeFormat,
    texts: ForecastTexts,
    count: Int = PLACES_SHEET_DAYS,
): List<ForecastDayChipUiModel> {
    val today = timeFormat.localDay(nowMillis)
    return (0 until count).map { offset ->
        buildForecastDayChip(epochDayToIsoDate(today + offset), isToday = offset == 0, texts = texts)
    }
}

/** The yyyy-MM-dd date of a day counted from 1970-01-01, by the civil calendar of Howard Hinnant. */
@Suppress("MagicNumber")
fun epochDayToIsoDate(epochDay: Long): String {
    val shifted = epochDay + 719_468
    val era = (if (shifted >= 0) shifted else shifted - 146_096) / 146_097
    val dayOfEra = shifted - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val monthIndex = (5 * dayOfYear + 2) / 153
    val day = (dayOfYear - (153 * monthIndex + 2) / 5 + 1).toInt()
    val month = (if (monthIndex < 10) monthIndex + 3 else monthIndex - 9).toInt()
    val year = (yearOfEra + era * 400 + if (month <= 2) 1 else 0).toInt()
    return ForecastDate(year, month, day).toIsoString()
}

/** As many days as the list of places shows at most. */
const val PLACES_SHEET_DAYS = 7
