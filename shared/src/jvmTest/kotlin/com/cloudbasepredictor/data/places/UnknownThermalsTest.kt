package com.cloudbasepredictor.data.places

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.ui.screens.forecast.StuveForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.buildRenderableParcelPressures
import com.cloudbasepredictor.ui.screens.forecast.buildStuveChartFromData
import com.cloudbasepredictor.ui.screens.forecast.buildThermicChartFromData
import com.cloudbasepredictor.ui.screens.forecast.views.buildInteractiveParcelFromSurface
import com.cloudbasepredictor.ui.screens.forecast.views.buildMinimalProfileLevels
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
    fun aLightHourTooLateForTheGroundToHeatLeavesTheDayWithoutThermals() {
        // At 21:00 the sun is 8.5 hours past noon; at 19:00 the ground could still heat.
        val light = chamonix.change { it.copy(isDay = 1.0) }

        assertNoThermals(light.change(hours = 21..21) { it.copy(pressureLevels = emptyList()) })
        assertUnknown(light.change(hours = 19..19) { it.copy(pressureLevels = emptyList()) })
    }

    @Test
    fun rainOrWindNamesADayWithUnknownHoursOnlyFromMoreThanHalfOfTheDaylight() {
        // Light from 9:00 to 16:00: eight hours.
        fun rainUntil(hour: Int) = chamonix
            .change(hours = 9..hour) { it.copy(precipitationMm = 1.0) }
            .change(hours = 14..14) { it.copy(pressureLevels = emptyList()) }

        assertNull(rainUntil(10).dayOf(CHAMONIX_DAY))
        assertNull(rainUntil(12).dayOf(CHAMONIX_DAY))
        assertEquals(NoFlyingReason.RAIN, rainUntil(13).dayOf(CHAMONIX_DAY)?.reason)

        val wind = chamonix.change(hours = 9..13) { it.copy(windSpeed10mKmh = 40.0) }
            .change(hours = 14..16) { it.copy(shortwaveRadiationWm2 = null) }
        assertEquals(NoFlyingReason.WIND, wind.dayOf(CHAMONIX_DAY)?.reason)
    }

    @Test
    fun withoutRadiationTheStuveDiagramHasNoParcelLineUntilOneIsDragged() {
        val dayIndex = showcase.dailyForecasts.indexOfFirst { it.date == THERMALS }
        val whole = buildStuveChartFromData(showcase, dayIndex, hour = 13)
        val chart = buildStuveChartFromData(
            showcase.change(THERMALS, 13..13) { it.copy(shortwaveRadiationWm2 = null) },
            dayIndex,
            hour = 13,
        )

        assertTrue(whole.parcelAscentPath.isNotEmpty())
        assertEquals(whole.copy(parcelAscentPath = emptyList()), chart)

        fun dragged(chart: StuveForecastChartUiModel) = buildInteractiveParcelFromSurface(
            parcelStartTempC = 25f,
            chart = chart,
            profileLevels = buildMinimalProfileLevels(chart),
            parcelPressures = buildRenderableParcelPressures(chart.surfacePressureHpa, chart.pressureLevels),
        )
        assertTrue(dragged(chart).isNotEmpty())
        assertEquals(dragged(whole), dragged(chart))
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
