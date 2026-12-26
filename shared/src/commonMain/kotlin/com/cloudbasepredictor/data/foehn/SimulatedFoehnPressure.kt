package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnSector

/**
 * An invented series for the simulated and fake data sources, so that screenshots and tests show every level without
 * a request. Today it rises from no foehn to dangerous foehn in the valleys north of the ridge; tomorrow it falls
 * back through likely and possible; the day after has none; then north foehn for the south side with dry air at the
 * south point; the last day has no values from noon on. It is the same for every sector.
 */
fun simulatedFoehnPressureSeries(sector: FoehnSector, nowMillis: Long): FoehnPressureSeries {
    val today = foehnLocalEpochDay(nowMillis)
    val points = sector.points
    val hours = (0 until FOEHN_FORECAST_DAYS).flatMap { dayIndex ->
        val date = isoDateOfEpochDay(today + dayIndex)
        (0 until HOURS_PER_DAY).map { hour ->
            val difference = SIMULATED_DIFFERENCES_HPA[dayIndex](hour)
            val dry = difference != null && difference < 0 && hour in DRY_HOURS
            FoehnPressureHour(
                date = date,
                hour = hour,
                pressureHpa = points.map { point ->
                    val south = point == sector.south
                    difference?.let { if (south) MEAN_PRESSURE_HPA + it / 2 else MEAN_PRESSURE_HPA - it / 2 }
                },
                humidityPercent = if (sector.needsHumidity) {
                    points.map { point ->
                        difference?.let { if (dry && point == sector.south) DRY_HUMIDITY else MOIST_HUMIDITY }
                    }
                } else {
                    emptyList()
                },
            )
        }
    }
    return FoehnPressureSeries(sector.key, points.map { it.name }, sector.needsHumidity, hours)
}

/** South minus north, hPa, per hour of each day; null is a missing value. */
@Suppress("MagicNumber")
private val SIMULATED_DIFFERENCES_HPA: List<(Int) -> Double?> = listOf(
    { hour ->
        when {
            hour < 9 -> 1.0
            hour < 11 -> 3.0
            hour < 15 -> 7.0
            else -> 9.4
        }
    },
    { hour ->
        when {
            hour < 6 -> 8.6
            hour < 11 -> 6.5
            hour < 16 -> 2.8
            else -> 0.8
        }
    },
    { _ -> -0.4 },
    { hour -> if (hour in 8..18) -7.5 else -2.5 },
    { hour -> if (hour < 12) 0.6 else null },
)

/** The hours of north foehn with dry air at the south point. */
private val DRY_HOURS = 8..18

private const val HOURS_PER_DAY = 24
private const val MEAN_PRESSURE_HPA = 1013.0
private const val DRY_HUMIDITY = 35.0
private const val MOIST_HUMIDITY = 70.0
