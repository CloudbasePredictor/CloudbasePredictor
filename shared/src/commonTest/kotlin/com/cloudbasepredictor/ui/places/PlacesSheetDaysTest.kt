package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.ui.preview.PlacesSheetPreviewData
import com.cloudbasepredictor.ui.screens.forecast.EnglishForecastTexts
import kotlin.test.Test
import kotlin.test.assertEquals

class PlacesSheetDaysTest {
    @Test
    fun epochDays_becomeCalendarDates() {
        assertEquals("1970-01-01", epochDayToIsoDate(0))
        assertEquals("2000-02-29", epochDayToIsoDate(11_016))
        assertEquals("2026-12-26", epochDayToIsoDate(20_813))
        assertEquals("1969-12-31", epochDayToIsoDate(-1))
    }

    @Test
    fun days_startTodayOnTheClockOfTheDevice() {
        // 2025-12-16 18:00 UTC; the preview clock counts days in UTC.
        val days = placesSheetDays(
            PlacesSheetPreviewData.NOW_MILLIS,
            PlacesSheetPreviewData.timeFormat,
            EnglishForecastTexts,
        )

        assertEquals(PLACES_SHEET_DAYS, days.size)
        assertEquals("2025-12-16", days.first().date)
        assertEquals(EnglishForecastTexts.today, days.first().title)
        assertEquals("2025-12-22", days.last().date)
        assertEquals("Mon", days.last().title)
    }
}
