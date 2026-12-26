package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.buildThermicChartFromData
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

/**
 * Recorded days with values taken away: the thermic chart and the list of places call the same days unknown.
 * Chamonix is a winter day of AROME Seamless without thermals, light from 9:00 to 16:00.
 */
class UnknownThermalsTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val chamonix = read("../app/src/fixtures/simulated/chamonix_arome_seamless_20261227.json")
    private val showcase = read("../app/src/main/assets/simulated/brauneck_showcase.json")

    @Test
    fun aromeSeamlessHasEverythingForAWinterDayWithoutThermals() {
        assertTrue(chamonix.hourlyPoints.all { hour -> hour.pressureLevels.count { !it.isSynthetic } == AROME_LEVELS })
        assertEquals(emptyList(), chamonix.chart().missingTimeSlots)
        assertNoThermals(chamonix)
    }

    @Test
    fun aDarkHourWithoutLevelsLeavesTheDayWithoutThermals() {
        val lateLevelsMissing = chamonix.change(hours = 22..22) { it.copy(pressureLevels = emptyList()) }

        assertEquals(listOf(22 * 60), lateLevelsMissing.chart().missingTimeSlots)
        assertNoThermals(lateLevelsMissing)
    }

    @Test
    fun aDaylightHourWithoutLevelsOrRadiationMakesItUnknown() {
        assertUnknown(chamonix.change(hours = 11..13) { it.copy(pressureLevels = emptyList()) })
        assertUnknown(chamonix.change { it.copy(shortwaveRadiationWm2 = null) })
    }

    @Test
    fun aDayWhoseGoodHoursAreUnknownIsNotWeak() {
        assertEquals(listOf(13), showcase.dayOf(ONE_GOOD_HOUR)?.goodHours?.map(GoodHour::hour))

        val withoutGoodHour = showcase.change(ONE_GOOD_HOUR, 12..14) { it.copy(pressureLevels = emptyList()) }
        assertNull(withoutGoodHour.dayOf(ONE_GOOD_HOUR))
    }

    @Test
    fun withoutRadiationNoThermalIsGuessed() {
        val day = THERMALS
        val noRadiation = showcase.change(day) { it.copy(shortwaveRadiationWm2 = null) }
        assertTrue(noRadiation.chart(day).isDataMissing)
        assertNull(noRadiation.dayOf(day))

        // One hour without radiation leaves the others as they are.
        val gap = showcase.change(day, 7..7) { it.copy(shortwaveRadiationWm2 = null) }.chart(day)
        val whole = showcase.chart(day)
        assertEquals(listOf(7 * 60), gap.missingTimeSlots)
        // The hour after the gap has no previous radiation to blend with.
        fun ThermicForecastChartUiModel.after() = cells.filter { it.startMinuteOfDayLocal > 8 * 60 }
        assertEquals(whole.after(), gap.after())
    }

    @Test
    fun anHourWithoutWindOrRainIsNotGood() {
        assertEquals(DayKind.FULL, showcase.dayOf(THERMALS)?.kind)

        assertNull(showcase.change(THERMALS) { it.copy(windSpeed10mKmh = null) }.dayOf(THERMALS))
        assertNull(showcase.change(THERMALS) { it.copy(precipitationMm = null) }.dayOf(THERMALS))
        assertEquals(
            DayKind.FULL,
            showcase.change(THERMALS) { it.copy(windGusts10mKmh = null) }.dayOf(THERMALS)?.kind,
        )
    }

    private fun assertNoThermals(data: HourlyForecastData) {
        assertTrue(data.chart().cells.isEmpty())
        assertFalse(data.chart().isDataMissing)
        assertEquals(NoFlyingReason.LOW, data.dayOf(CHAMONIX_DAY)?.reason)
    }

    private fun assertUnknown(data: HourlyForecastData) {
        assertTrue(data.chart().isDataMissing)
        assertNull(data.dayOf(CHAMONIX_DAY))
    }

    private fun HourlyForecastData.chart(date: String = CHAMONIX_DAY) =
        buildThermicChartFromData(this, dailyForecasts.indexOfFirst { it.date == date })

    private fun HourlyForecastData.dayOf(date: String) = summarizeForecast(this).days.find { it.date == date }

    private fun HourlyForecastData.change(
        date: String = CHAMONIX_DAY,
        hours: IntRange = 0..23,
        change: (HourlyPoint) -> HourlyPoint,
    ) = copy(hourlyPoints = hourlyPoints.map { if (it.date == date && it.hour in hours) change(it) else it })

    private fun read(path: String): HourlyForecastData = json.decodeFromString(
        OpenMeteoHourlyForecastResponse.serializer(),
        File(path).readText(),
    ).toHourlyForecastData()

    private companion object {
        const val CHAMONIX_DAY = "2026-12-27"
        const val THERMALS = "2026-07-01"
        const val ONE_GOOD_HOUR = "2026-07-05"
        const val AROME_LEVELS = 17
    }
}
