@file:Suppress("MagicNumber")

package com.cloudbasepredictor.data.datasource

import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.remote.PressureLevelPoint
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.SavedPlace
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Computes made-up weather for any place: [forecastDays] days, each one degree warmer than the day before. Today is
 * fair with a light west wind; the later days go through the kinds of [FakeDay], starting at another one for each
 * place, so that the list of places shows a varied week. [SimulatedForecastDataSource] replays recorded days instead.
 */
internal fun fakeForecastData(place: SavedPlace, forecastDays: Int, nowMillis: Long): HourlyForecastData {
    val zone = TimeZone.getDefault()
    val empty = HourlyForecastData(
        latitude = place.latitude,
        longitude = place.longitude,
        elevation = GROUND_M,
        hourlyPoints = emptyList(),
        dailyForecasts = emptyList(),
        utcOffsetSeconds = zone.getOffset(nowMillis) / 1_000,
        timezone = zone.id,
    )
    val firstEpochDay = requireNotNull(epochDayOfIsoDate(empty.localDateAt(nowMillis)))
    val days = List(forecastDays) { index ->
        DailyForecast(
            date = isoDateOfEpochDay(firstEpochDay + index),
            maxTemperatureCelsius = 18.0 + index,
            minTemperatureCelsius = 9.0 + index,
            weatherCode = 1,
        )
    }
    return empty.copy(
        dailyForecasts = days,
        hourlyPoints = days.flatMapIndexed { index, day ->
            val kind = fakeDayKind(place, index)
            List(24) { hour -> fakeHour(day, hour, kind) }
        },
    )
}

/** What a day of the fake forecast is like for flying. */
internal enum class FakeDay { FAIR, SHORT, RAIN, WIND, WEAK }

/** Today is fair everywhere; from tomorrow on the kinds follow one another from a start of the place. */
internal fun fakeDayKind(place: SavedPlace, dayIndex: Int): FakeDay {
    if (dayIndex == 0) return FakeDay.FAIR
    val start = (place.latitude * 10).roundToInt() + (place.longitude * 10).roundToInt()
    return FakeDay.entries[(start + dayIndex).mod(FakeDay.entries.size)]
}

private fun fakeHour(day: DailyForecast, hour: Int, kind: FakeDay): HourlyPoint {
    val meanC = (day.maxTemperatureCelsius + day.minTemperatureCelsius) / 2
    val amplitudeC = (day.maxTemperatureCelsius - day.minTemperatureCelsius) / 2
    val isDay = hour in 6..18
    val sun = sunShare(kind, hour)
    val raining = kind == FakeDay.RAIN && hour in 9..18
    val windKmh = if (kind == FakeDay.WIND) STRONG_WIND_KMH else SURFACE_WIND_KMH
    return HourlyPoint(
        date = day.date,
        hour = hour,
        // Warmest at 15:00.
        temperature2mC = meanC + amplitudeC * cos((hour - 15) * PI / 12),
        dewPoint2mC = day.minTemperatureCelsius - DEW_POINT_SPREAD_C,
        cloudCoverLowPercent = if (sun < 1.0) 90.0 else 20.0,
        cloudCoverMidPercent = if (sun < 1.0) 60.0 else 10.0,
        cloudCoverHighPercent = 0.0,
        precipitationMm = if (raining) RAIN_MM else 0.0,
        precipitationProbabilityPercent = if (raining) 90.0 else 0.0,
        windSpeed10mKmh = windKmh,
        windDirection10mDeg = WEST_DEG,
        capeJKg = 0.0,
        freezingLevelHeightM = GROUND_M + meanC / LAPSE_C_PER_M,
        surfacePressureHpa = 955.0,
        shortwaveRadiationWm2 = if (isDay) sun * 800.0 * sin((hour - 6) * PI / 12).coerceAtLeast(0.0) else 0.0,
        sunshineDurationS = if (isDay) sun * 3_000.0 else 0.0,
        isDay = if (isDay) 1.0 else 0.0,
        pressureLevels = PRESSURE_LEVELS_HPA.map { pressureHpa -> fakeLevel(pressureHpa, meanC, windKmh) },
        windGusts10mKmh = windKmh + SURFACE_GUST_KMH - SURFACE_WIND_KMH,
    )
}

/** The share of the sunshine of a fair day that reaches the ground. */
private fun sunShare(kind: FakeDay, hour: Int): Double = when (kind) {
    FakeDay.FAIR, FakeDay.WIND -> 1.0
    // Overcast but for two hours after noon.
    FakeDay.SHORT -> if (hour in 13..14) 1.0 else 0.2
    FakeDay.RAIN -> 0.2
    FakeDay.WEAK -> 0.45
}

/** The air above the ground stays the same all day, so that the sun lifts the thermals until the afternoon. */
private fun fakeLevel(pressureHpa: Int, groundTemperatureC: Double, surfaceWindKmh: Double): PressureLevelPoint {
    // The height of the pressure in the standard atmosphere.
    val heightM = 44_330.0 * (1 - (pressureHpa / 1013.25).pow(0.1903))
    val temperatureC = groundTemperatureC - (heightM - GROUND_M) * LAPSE_C_PER_M
    return PressureLevelPoint(
        pressureHpa = pressureHpa,
        temperatureC = temperatureC,
        dewPointC = temperatureC - 8.0,
        windSpeedKmh = surfaceWindKmh + (heightM - GROUND_M) / 200,
        windDirectionDeg = WEST_DEG,
        geopotentialHeightM = heightM,
    )
}

private const val GROUND_M = 500.0
private const val LAPSE_C_PER_M = 0.0065
private const val DEW_POINT_SPREAD_C = 1.0
private const val SURFACE_WIND_KMH = 8.0
private const val SURFACE_GUST_KMH = 18.0
private const val STRONG_WIND_KMH = 30.0
private const val RAIN_MM = 1.2
private const val WEST_DEG = 270.0
private val PRESSURE_LEVELS_HPA = listOf(950, 925, 900, 850, 800, 700, 600, 500, 400, 300, 250)
