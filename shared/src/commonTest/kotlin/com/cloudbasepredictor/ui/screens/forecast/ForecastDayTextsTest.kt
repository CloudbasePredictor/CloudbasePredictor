package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.WeatherCondition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForecastDayTextsTest {
    @Test
    fun weekdayIsRightAcrossLeapDaysAndYearEnds() {
        val weekdays = listOf(
            "2024-02-29" to 4,
            "2024-03-01" to 5,
            "2026-12-25" to 5,
            "2026-12-31" to 4,
            "2027-01-01" to 5,
            "2000-02-29" to 2,
            "2100-03-01" to 1,
        )

        weekdays.forEach { (date, dayOfWeek) ->
            assertEquals(dayOfWeek, ForecastDate.parse(date)?.dayOfWeek, date)
        }
    }

    @Test
    fun onlyRealCalendarDatesAreRead() {
        listOf("2026-02-29", "2100-02-29", "2026-13-01", "2026-00-10", "2026-04-31", "26-1", "today").forEach {
            assertNull(ForecastDate.parse(it), it)
        }
        assertEquals(ForecastDate(2024, 2, 29), ForecastDate.parse("2024-02-29"))
        assertEquals("2024-02-09", ForecastDate(2024, 2, 9).toIsoString())
    }

    @Test
    fun chipsNameTodayThenWeekdaysWithTheirDayAndMonth() {
        val chips = buildForecastDayChips(days("2026-12-24", "2026-12-25", "bad"), today = "2026-12-24", TaggedTexts())

        assertEquals(
            listOf(
                ForecastDayChipUiModel("today", "dm:2026-12-24", "2026-12-24"),
                ForecastDayChipUiModel("wd:5", "dm:2026-12-25", "2026-12-25"),
                ForecastDayChipUiModel("bad", "bad", "bad"),
            ),
            chips,
        )
    }

    @Test
    fun aLanguageWithoutWeekdaysNamesTheDayByItsDate() {
        val chip = buildForecastDayChip("2026-12-25", isToday = false, TaggedTexts(hasWeekdays = false))

        assertEquals("dm:2026-12-25", chip.title)
    }

    @Test
    fun summaryNamesAnotherDayByItsDayAndMonth() {
        val days = days("2026-12-24", "2026-12-25")

        assertEquals(
            "THERMIC|today|Lienz|w:CLEAR_SKY|c:21.5|c:-3.0",
            buildForecastSummary(TaggedTexts(), ForecastMode.THERMIC, PLACE, days, 0, today = "2026-12-24"),
        )
        assertEquals(
            "WIND|dm:2026-12-25|Lienz|w:CLEAR_SKY|c:21.5|c:-3.0",
            buildForecastSummary(TaggedTexts(), ForecastMode.WIND, PLACE, days, 1, today = "2026-12-24"),
        )
        assertEquals(
            "pending:CLOUD:Lienz",
            buildForecastSummary(TaggedTexts(), ForecastMode.CLOUD, PLACE, days, 5, today = "2026-12-24"),
        )
    }

    @Test
    fun englishTextsKeepTheirWording() {
        val days = days("2026-12-24", "2026-12-25")

        assertEquals(
            listOf("Today" to "24 Dec", "Fri" to "25 Dec"),
            buildForecastDayChips(days, "2026-12-24", EnglishForecastTexts).map { it.title to it.subtitle },
        )
        assertEquals(
            "25 Dec in Lienz. Clear sky. Stuve diagram is ready for the selected hour.",
            buildForecastSummary(EnglishForecastTexts, ForecastMode.STUVE, PLACE, days, 1, "2026-12-24"),
        )
        assertEquals(
            "Today in Lienz. Clear sky. High 21.5°C, low -3.0°C. " +
                "Thermic profile is ready for the selected altitude range.",
            buildForecastSummary(EnglishForecastTexts, ForecastMode.THERMIC, PLACE, days, 0, "2026-12-24"),
        )
    }

    private fun days(vararg dates: String) = dates.map {
        DailyForecast(date = it, weatherCode = 0, maxTemperatureCelsius = 21.5, minTemperatureCelsius = -3.0)
    }

    /** Texts that name what was asked, so a test sees which word went where. */
    private class TaggedTexts(private val hasWeekdays: Boolean = true) : ForecastTexts {
        override val today = "today"

        override fun weekday(date: ForecastDate) = if (hasWeekdays) "wd:${date.dayOfWeek}" else null

        override fun dayMonth(date: ForecastDate) = "dm:${date.toIsoString()}"

        override fun weather(condition: WeatherCondition) = "w:$condition"

        override fun celsius(value: String) = "c:$value"

        override fun pending(mode: ForecastMode, place: String) = "pending:$mode:$place"

        override fun summary(
            mode: ForecastMode,
            day: String,
            place: String,
            weather: String,
            high: String,
            low: String,
        ) =
            listOf(mode, day, place, weather, high, low).joinToString("|")
    }

    private companion object {
        val PLACE = SavedPlace.fromCoordinates(46.83, 12.77).copy(name = "Lienz")
    }
}
