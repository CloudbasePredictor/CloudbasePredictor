package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.domain.foehn.FoehnPointValues
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.potentialTemperatureK
import kotlinx.serialization.Serializable

/**
 * The sea-level pressure, and where the rule needs it the 2 m temperature, at the fixed points of a [FoehnSector],
 * hour by hour in [FOEHN_TIME_ZONE]. It is the same for every place of the sector and is saved like a forecast.
 *
 * @property points the names of the points, in the order of [FoehnSector.points]; an answer saved before a point
 *   was added has other names and is asked for again
 * @property elevationsM the height of the model's answer for each point, metres
 */
@Serializable
data class FoehnPressureSeries(
    val sectorKey: String,
    val points: List<String> = emptyList(),
    val elevationsM: List<Double?> = emptyList(),
    val hours: List<FoehnPressureHour>,
) {
    /** The values of [hour] by point name, potential temperatures from the temperature and height of each point. */
    fun valuesAt(hour: FoehnPressureHour): FoehnPointValues {
        val pressure = mutableMapOf<String, Double>()
        val theta = mutableMapOf<String, Double>()
        points.forEachIndexed { index, name ->
            hour.pressureHpa.getOrNull(index)?.let { pressure[name] = it }
            val temperature = hour.temperatureC.getOrNull(index)
            val elevation = elevationsM.getOrNull(index)
            if (temperature != null && elevation != null) theta[name] = potentialTemperatureK(temperature, elevation)
        }
        return FoehnPointValues(pressure, theta)
    }

    /** True when this series answers for [sector] with its current points. */
    fun matches(sector: FoehnSector): Boolean = sectorKey == sector.key && points == sector.points.map { it.name }
}

/**
 * One hour: the local date (yyyy-MM-dd), the local hour, and per point of [FoehnPressureSeries.points] the pressure,
 * hPa, and the temperature, degrees C; null where the answer has none.
 */
@Serializable
data class FoehnPressureHour(
    val date: String,
    val hour: Int,
    val pressureHpa: List<Double?> = emptyList(),
    val temperatureC: List<Double?> = emptyList(),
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
        val temperatures = hourly.temperature2m
        if (sector.needsTemperature) {
            require(temperatures != null && temperatures.size == hourly.time.size) { "Temperatures missing" }
        }
        hourly.time.mapIndexed { index, time ->
            time to (hourly.pressureMsl[index] to temperatures?.getOrNull(index))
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
            temperatureC = if (sector.needsTemperature) {
                byPoint.map { it[time]?.second?.takeIf(Double::isFinite) }
            } else {
                emptyList()
            },
        )
    }
    return FoehnPressureSeries(
        sectorKey = sector.key,
        points = points.map { it.name },
        elevationsM = map { it.elevation?.takeIf(Double::isFinite) },
        hours = hours,
    )
}

private const val LAST_HOUR = 23
