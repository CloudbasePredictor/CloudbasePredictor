package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.model.DailyForecast

internal object WebForecastTestData {
    /** 2026-07-11 12:00 UTC, the day of the sample data. */
    const val NOW_MILLIS = 1_783_771_200_000L

    fun sampleHourlyData(): HourlyForecastData {
        val pressureLevels = listOf(
            PressureLevelPoint(
                pressureHpa = 1000,
                temperatureC = 16.0,
                dewPointC = 10.0,
                windSpeedKmh = 12.0,
                windDirectionDeg = 220.0,
                geopotentialHeightM = 100.0,
            ),
            PressureLevelPoint(
                pressureHpa = 850,
                temperatureC = 7.0,
                dewPointC = 2.0,
                windSpeedKmh = 24.0,
                windDirectionDeg = 240.0,
                geopotentialHeightM = 1500.0,
            ),
        )
        return HourlyForecastData(
            latitude = 47.67,
            longitude = 11.56,
            elevation = 890.0,
            hourlyPoints = (6..20).map { hour ->
                HourlyPoint(
                    date = "2026-07-11",
                    hour = hour,
                    temperature2mC = 16.0,
                    dewPoint2mC = 10.0,
                    cloudCoverLowPercent = 20.0,
                    cloudCoverMidPercent = 10.0,
                    cloudCoverHighPercent = 5.0,
                    precipitationMm = 0.0,
                    precipitationProbabilityPercent = 5.0,
                    windSpeed10mKmh = 12.0,
                    windDirection10mDeg = 220.0,
                    capeJKg = 450.0,
                    freezingLevelHeightM = 3300.0,
                    pressureLevels = pressureLevels,
                )
            },
            dailyForecasts = listOf(
                DailyForecast("2026-07-11", 24.0, 12.0, 1),
            ),
        )
    }
}
