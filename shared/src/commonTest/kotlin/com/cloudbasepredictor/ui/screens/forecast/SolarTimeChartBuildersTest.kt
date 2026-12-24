package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The same weather every hour, so only the position of the sun can move the heating. */
class SolarTimeChartBuildersTest {

    @Test
    fun thermicChart_heatingPeaksAtSolarNoonOfTheForecastPlace() {
        assertEquals(12, thermicPeakHour(longitude = 0.0, offsetHours = 0.0))
        assertEquals(15, thermicPeakHour(longitude = 75.0, offsetHours = 8.0))
        assertEquals(10, thermicPeakHour(longitude = 30.0, offsetHours = 0.0))
        // Half-hour zone, where the values belong to UTC+5, and both sides of the date line.
        assertEquals(11, thermicPeakHour(longitude = 86.0, offsetHours = 5.5))
        assertEquals(12, thermicPeakHour(longitude = 180.0, offsetHours = 12.0))
        assertEquals(13, thermicPeakHour(longitude = -165.0, offsetHours = 14.0))
    }

    @Test
    fun thermicChart_showsThermalsInTheLastHoursWhenSolarNoonIsLate() {
        val chart = buildThermicChartFromData(constantWeather(longitude = 75.0, offsetHours = 8.0), dayIndex = 0)
        val hoursWithThermals = chart.cells.map { it.startMinuteOfDayLocal / 60 }.toSet()

        assertTrue(21 in hoursWithThermals, "Thermals at 21:00, six hours after solar noon: $hoursWithThermals")
        assertTrue(6 !in hoursWithThermals, "No thermals at 06:00, nine hours before solar noon: $hoursWithThermals")
        assertEquals((6..22).map { it * 60 }, chart.timeSlots)
    }

    @Test
    fun stuveChart_parcelStartIsWarmestAtSolarNoonOfTheForecastPlace() {
        val data = constantWeather(longitude = 75.0, offsetHours = 8.0)

        val startByHour = (6..22).associateWith { hour ->
            buildStuveChartFromData(data, dayIndex = 0, hour = hour).parcelAscentPath.first().temperatureC
        }

        assertEquals(15, startByHour.maxBy { it.value }.key)
        assertEquals(startByHour.getValue(12), startByHour.getValue(18), 0.001f)
    }

    private fun thermicPeakHour(longitude: Double, offsetHours: Double): Int =
        buildThermicChartFromData(constantWeather(longitude, offsetHours), dayIndex = 0)
            .slotDiagnostics
            .maxBy { it.triggerExcessC }
            .startMinuteOfDayLocal / 60

    private fun constantWeather(longitude: Double, offsetHours: Double) = HourlyForecastData(
        latitude = 40.0,
        longitude = longitude,
        elevation = 500.0,
        utcOffsetSeconds = (offsetHours * 3600).toInt(),
        dailyForecasts = emptyList(),
        hourlyPoints = (0..23).map { hour ->
            HourlyPoint(
                date = "2026-06-21",
                hour = hour,
                temperature2mC = 22.0,
                dewPoint2mC = 8.0,
                cloudCoverLowPercent = 0.0,
                cloudCoverMidPercent = 0.0,
                cloudCoverHighPercent = 0.0,
                precipitationMm = 0.0,
                precipitationProbabilityPercent = 0.0,
                windSpeed10mKmh = 5.0,
                windDirection10mDeg = 270.0,
                capeJKg = 200.0,
                freezingLevelHeightM = 3500.0,
                surfacePressureHpa = 955.0,
                shortwaveRadiationWm2 = 700.0,
                isDay = 1.0,
                pressureLevels = listOf(
                    PressureLevelPoint(900, 16.0, 5.0, 15.0, 280.0, 1000.0),
                    PressureLevelPoint(850, 12.5, 2.0, 20.0, 290.0, 1500.0),
                    PressureLevelPoint(800, 9.0, -1.0, 25.0, 300.0, 2000.0),
                    PressureLevelPoint(700, 1.0, -10.0, 30.0, 310.0, 3000.0),
                    PressureLevelPoint(600, -7.0, -18.0, 35.0, 320.0, 4200.0),
                ),
            )
        },
    )
}
