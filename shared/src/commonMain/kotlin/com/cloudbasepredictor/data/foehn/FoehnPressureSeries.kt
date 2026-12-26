package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.domain.foehn.FoehnPointValues
import com.cloudbasepredictor.domain.foehn.FoehnSector
import kotlinx.serialization.Serializable

/**
 * The sea-level pressure and, for the dry-air step, the relative humidity at the fixed points of a [FoehnSector],
 * hour by hour in [FOEHN_TIME_ZONE]. It is the same for every place of the sector and is saved like a forecast.
 *
 * @property points the names of the points, in the order of [FoehnSector.points]; an answer saved with other points
 *   is asked for again
 * @property withHumidity the answer has the humidity; one saved without it is asked for again while the rule needs it
 * @property ruleDates for a date whose month and clock the rule takes from another date, that date: the recorded
 *   days of the simulated data keep the season they were recorded in. Empty for a real answer.
 */
@Serializable
data class FoehnPressureSeries(
    val sectorKey: String,
    val points: List<String> = emptyList(),
    val withHumidity: Boolean = false,
    val hours: List<FoehnPressureHour>,
    val ruleDates: Map<String, String> = emptyMap(),
) {
    /** The values of [hour] by point name. */
    fun valuesAt(hour: FoehnPressureHour): FoehnPointValues {
        val pressure = mutableMapOf<String, Double>()
        val humidity = mutableMapOf<String, Double>()
        points.forEachIndexed { index, name ->
            hour.pressureHpa.getOrNull(index)?.let { pressure[name] = it }
            hour.humidityPercent.getOrNull(index)?.let { humidity[name] = it }
        }
        return FoehnPointValues(pressure, humidity)
    }

    /** True when this series answers for [sector] with its current points and variables. */
    fun matches(sector: FoehnSector): Boolean = sectorKey == sector.key &&
        points == sector.points.map { it.name } &&
        withHumidity == sector.needsHumidity
}

/**
 * One hour: the local date (yyyy-MM-dd), the local hour, and per point of [FoehnPressureSeries.points] the pressure,
 * hPa, and the relative humidity, percent; null where the answer has none.
 */
@Serializable
data class FoehnPressureHour(
    val date: String,
    val hour: Int,
    val pressureHpa: List<Double?> = emptyList(),
    val humidityPercent: List<Double?> = emptyList(),
)

/** The difference of the pair of the sector, south minus north, hPa, or null when one of them is missing. */
fun FoehnPointValues.sectorDifferenceHpa(sector: FoehnSector): Double? =
    pressureDifferenceHpa(sector.south, sector.north)

/**
 * All places of the region keep the clocks of Central Europe, so the hours of the pressure match the hours of their
 * forecasts.
 */
const val FOEHN_TIME_ZONE = "Europe/Zurich"

/**
 * Joins the answers for the points of [sector] by their times. An hour that only some of them have keeps missing
 * values for the others.
 *
 * @throws IllegalArgumentException when the answer does not have that shape
 */
internal fun List<OpenMeteoPressureResponse>.toFoehnPressureSeries(sector: FoehnSector): FoehnPressureSeries {
    val points = sector.points
    require(size == points.size) { "Expected answers for ${points.size} points, got $size" }
    val byPoint = map { answer ->
        val hourly = answer.hourly
        require(hourly.time.size == hourly.pressureMsl.size) { "Times and values differ in length" }
        val humidities = hourly.relativeHumidity2m
        if (sector.needsHumidity) {
            require(humidities != null && humidities.size == hourly.time.size) { "Humidity missing" }
        }
        hourly.time.mapIndexed { index, time ->
            time to (hourly.pressureMsl[index] to humidities?.getOrNull(index))
        }.toMap()
    }
    val times = byPoint.flatMap { it.keys }.distinct().sorted()
    val hours = times.map { time ->
        val (date, clock) = time.split('T').takeIf { it.size == 2 }
            ?: throw IllegalArgumentException("Unexpected time $time")
        val hour = clock.substringBefore(':').toIntOrNull()?.takeIf { it in 0..LAST_HOUR }
            ?: throw IllegalArgumentException("Unexpected time $time")
        FoehnPressureHour(
            date = date,
            hour = hour,
            pressureHpa = byPoint.map { it[time]?.first?.takeIf(Double::isFinite) },
            humidityPercent = if (sector.needsHumidity) {
                byPoint.map { it[time]?.second?.takeIf(Double::isFinite) }
            } else {
                emptyList()
            },
        )
    }
    return FoehnPressureSeries(
        sectorKey = sector.key,
        points = points.map { it.name },
        withHumidity = sector.needsHumidity,
        hours = hours,
    )
}

private const val LAST_HOUR = 23
