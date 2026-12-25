package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnSector

/**
 * An invented pressure series for the simulated and fake data sources, so that screenshots and tests show every
 * level without a request. Today it rises from no foehn to strong foehn on the north side; tomorrow it falls back
 * through likely and possible; the day after has none; then north foehn for the south side; the last day has no
 * values from noon on. It is the same for every sector.
 */
fun simulatedFoehnPressureSeries(sector: FoehnSector, nowMillis: Long): FoehnPressureSeries {
    val today = foehnLocalEpochDay(nowMillis)
    val hours = (0 until FOEHN_FORECAST_DAYS).flatMap { dayIndex ->
        val date = isoDateOfEpochDay(today + dayIndex)
        (0 until HOURS_PER_DAY).map { hour ->
            val difference = SIMULATED_DIFFERENCES_HPA[dayIndex](hour)
            FoehnPressureHour(
                date = date,
                hour = hour,
                southHpa = difference?.let { MEAN_PRESSURE_HPA + it / 2 },
                northHpa = difference?.let { MEAN_PRESSURE_HPA - it / 2 },
            )
        }
    }
    return FoehnPressureSeries(sector.key, hours)
}

/** Lugano minus Zurich, or Bolzano minus Innsbruck, hPa, per hour of each day; null is a missing value. */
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

private const val HOURS_PER_DAY = 24
private const val MEAN_PRESSURE_HPA = 1013.0
