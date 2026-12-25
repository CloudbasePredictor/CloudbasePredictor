package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.potentialTemperatureK

/**
 * An invented series for the simulated and fake data sources, so that screenshots and tests show every level without
 * a request. Today it rises from no foehn to strong foehn on the north side; tomorrow it falls back through likely
 * and possible; the day after has none; then north foehn for the south side; the last day has no values from noon
 * on. It is the same for every sector: the south point and every other point south of the ridge take the south
 * pressure, the north point and the rest the north one. The temperatures are those of a well-mixed atmosphere, so
 * the terms of temperature never stand against the foehn.
 */
fun simulatedFoehnPressureSeries(sector: FoehnSector, nowMillis: Long): FoehnPressureSeries {
    val today = foehnLocalEpochDay(nowMillis)
    val points = sector.points
    val elevations = points.map { SIMULATED_ELEVATIONS_M[it.name] ?: 0.0 }
    val southOfRidge = points.map { it.name in SIMULATED_SOUTH_POINTS || it == sector.south }
    val hours = (0 until FOEHN_FORECAST_DAYS).flatMap { dayIndex ->
        val date = isoDateOfEpochDay(today + dayIndex)
        (0 until HOURS_PER_DAY).map { hour ->
            val difference = SIMULATED_DIFFERENCES_HPA[dayIndex](hour)
            FoehnPressureHour(
                date = date,
                hour = hour,
                pressureHpa = southOfRidge.map { south ->
                    difference?.let { if (south) MEAN_PRESSURE_HPA + it / 2 else MEAN_PRESSURE_HPA - it / 2 }
                },
                temperatureC = if (sector.needsTemperature) {
                    elevations.map { elevation -> difference?.let { mixedTemperatureC(elevation) } }
                } else {
                    emptyList()
                },
            )
        }
    }
    return FoehnPressureSeries(sector.key, points.map { it.name }, elevations, hours)
}

/** The temperature at [elevationM] of air with [MIXED_THETA_K] everywhere. */
private fun mixedTemperatureC(elevationM: Double): Double =
    MIXED_THETA_K * (KELVIN_AT_ZERO_C + 1) / potentialTemperatureK(1.0, elevationM) - KELVIN_AT_ZERO_C

/** South minus north, hPa, per hour of each day; null is a missing value. */
@Suppress("MagicNumber")
private val SIMULATED_DIFFERENCES_HPA: List<(Int) -> Double?> = listOf(
    { hour ->
        when {
            hour < 9 -> 1.0
            hour < 11 -> 2.6
            hour < 15 -> 5.4
            else -> 9.4
        }
    },
    { hour ->
        when {
            hour < 6 -> 8.6
            hour < 11 -> 5.0
            hour < 16 -> 2.8
            else -> 0.8
        }
    },
    { _ -> -0.4 },
    { hour -> if (hour in 8..18) -6.5 else -2.5 },
    { hour -> if (hour < 12) 0.6 else null },
)

/** Points other than the sector's south point that lie south of the ridge. */
private val SIMULATED_SOUTH_POINTS = setOf("Merano")

/** About the heights of the model's answers. */
private val SIMULATED_ELEVATIONS_M = mapOf(
    "Bolzano" to 262.0,
    "Innsbruck" to 578.0,
    "Brenner" to 1_370.0,
    "Patscherkofel" to 2_246.0,
    "Landeck" to 816.0,
    "Merano" to 325.0,
)

private const val HOURS_PER_DAY = 24
private const val MEAN_PRESSURE_HPA = 1013.0
private const val MIXED_THETA_K = 290.0
private const val KELVIN_AT_ZERO_C = 273.15
