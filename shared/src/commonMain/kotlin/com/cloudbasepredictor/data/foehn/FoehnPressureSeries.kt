package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.domain.foehn.FoehnSector
import kotlinx.serialization.Serializable

/**
 * The sea-level pressure at the two points of a [FoehnSector], hour by hour in [FOEHN_TIME_ZONE]. It is the same for
 * every place of the sector and is saved like a forecast.
 */
@Serializable
data class FoehnPressureSeries(
    val sectorKey: String,
    val hours: List<FoehnPressureHour>,
)

/** One hour: the local date (yyyy-MM-dd), the local hour and the pressure at the south and the north point, hPa. */
@Serializable
data class FoehnPressureHour(
    val date: String,
    val hour: Int,
    val southHpa: Double? = null,
    val northHpa: Double? = null,
) {
    /** South minus north, or null when one of them is missing. */
    val differenceHpa: Double?
        get() = if (southHpa != null && northHpa != null) southHpa - northHpa else null
}

/**
 * All places of the region keep the clocks of Central Europe, so the hours of the pressure match the hours of their
 * forecasts.
 */
const val FOEHN_TIME_ZONE = "Europe/Zurich"

/**
 * Pairs the answers for the south and the north point of [sector] by their times. An hour that only one of them has
 * keeps a missing value for the other.
 *
 * @throws IllegalArgumentException when the answer does not have that shape
 */
internal fun List<OpenMeteoPressureResponse>.toFoehnPressureSeries(sector: FoehnSector): FoehnPressureSeries {
    require(size == 2) { "Expected answers for 2 points, got $size" }
    val (south, north) = map { answer ->
        val hourly = answer.hourly
        require(hourly.time.size == hourly.pressureMsl.size) { "Times and values differ in length" }
        hourly.time.zip(hourly.pressureMsl).toMap()
    }
    val hours = (south.keys + north.keys).sorted().map { time ->
        val (date, clock) = time.split('T').takeIf { it.size == 2 }
            ?: throw IllegalArgumentException("Unexpected time $time")
        val hour = clock.substringBefore(':').toIntOrNull()?.takeIf { it in 0..LAST_HOUR }
            ?: throw IllegalArgumentException("Unexpected time $time")
        FoehnPressureHour(date, hour, south[time]?.takeIf(Double::isFinite), north[time]?.takeIf(Double::isFinite))
    }
    return FoehnPressureSeries(sector.key, hours)
}

private const val LAST_HOUR = 23
