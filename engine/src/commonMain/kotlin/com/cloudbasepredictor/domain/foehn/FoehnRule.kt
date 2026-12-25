package com.cloudbasepredictor.domain.foehn

import kotlin.math.pow

/** What the app shows for one hour. [NO_DATA] when a value the rule needs is missing. */
enum class FoehnSignal { NONE, POSSIBLE, LIKELY, STRONG, NO_DATA }

/**
 * Limits on the size of the pressure difference, hPa, from which a level holds. A null [possibleHpa] means the zone
 * has no step "possible". [likelyWinterHpa] replaces [likelyHpa] from November to February.
 */
data class FoehnLimits(
    val possibleHpa: Double?,
    val likelyHpa: Double,
    val likelyWinterHpa: Double,
    val strongHpa: Double,
)

/**
 * The values at the fixed points of a sector in one hour, by [FoehnPressurePoint.name]; a missing value has no
 * entry.
 *
 * @property pressureHpa sea-level pressure, hPa
 * @property potentialTemperatureK potential temperature of the air at 2 m, K, see [potentialTemperatureK]
 */
data class FoehnPointValues(
    val pressureHpa: Map<String, Double> = emptyMap(),
    val potentialTemperatureK: Map<String, Double> = emptyMap(),
) {
    /** Pressure at [first] minus pressure at [second], or null when one is missing. */
    fun pressureDifferenceHpa(first: FoehnPressurePoint, second: FoehnPressurePoint): Double? =
        pressureHpa.difference(first, second)

    /** Potential temperature at [first] minus at [second], or null when one is missing. */
    fun potentialTemperatureDifferenceK(first: FoehnPressurePoint, second: FoehnPressurePoint): Double? =
        potentialTemperatureK.difference(first, second)

    private fun Map<String, Double>.difference(first: FoehnPressurePoint, second: FoehnPressurePoint): Double? {
        val a = get(first.name)
        val b = get(second.name)
        return if (a != null && b != null) a - b else null
    }
}

/**
 * The model's weather at the user's point in one hour, from the forecast of the place.
 *
 * @property gustKmh strongest gust 10 m above the ground, km/h
 * @property relativeHumidityPercent relative humidity at 2 m, percent
 * @property windDirectionDeg direction the 10 m wind comes from, degrees
 */
data class FoehnPlaceHour(
    val gustKmh: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val windDirectionDeg: Double? = null,
)

/**
 * What the rule knows about one hour.
 *
 * @property pressureDifferenceHpa sea-level pressure at [FoehnSector.south] minus [FoehnSector.north], hPa
 * @property month month of the hour at the place, 1 to 12
 * @property dayIndex 0 for today, 1 for tomorrow and so on
 * @property points the values at all fixed points of the sector, for rules that need more than the pair
 * @property placeHour the model's weather at the place, null when the forecast of the place has no such hour
 * @property placeElevationM height of the place, metres above sea level, null when not known
 */
data class FoehnHourInput(
    val pressureDifferenceHpa: Double?,
    val month: Int,
    val dayIndex: Int,
    val points: FoehnPointValues = FoehnPointValues(),
    val placeHour: FoehnPlaceHour? = null,
    val placeElevationM: Double? = null,
) {
    val day: FoehnDayInput get() = FoehnDayInput(month, dayIndex, placeElevationM)
}

/** What decides whether a day has levels at a place, and which limits the sheet draws. */
data class FoehnDayInput(val month: Int, val dayIndex: Int, val placeElevationM: Double? = null)

/**
 * The pressure curve of the sheet for a place on a day: [south] minus [north], with the limits of the levels in hPa
 * towards the place. A null limit is a level that this place cannot reach by the pressure alone, so it gets no band.
 */
data class FoehnChart(
    val south: FoehnPressurePoint,
    val north: FoehnPressurePoint,
    val possibleHpa: Double?,
    val likelyHpa: Double?,
    val strongHpa: Double?,
)

/**
 * A foehn rule turns the inputs of one hour into a signal for a place. Terms beyond the pressure difference, such as
 * temperatures at fixed points or the gust and humidity at the place, come in through [FoehnHourInput].
 */
interface FoehnRule {
    /** The signal of one hour; called only on days for which [hasLevels] holds. */
    fun signal(place: FoehnPlace, hour: FoehnHourInput): FoehnSignal

    /** False on a day the rule gives no level for, not even "no data": that day has no strip and no mark. */
    fun hasLevels(place: FoehnPlace, day: FoehnDayInput): Boolean = day.dayIndex < FOEHN_FORECAST_DAYS

    /** The curve and the limits the sheet shows for the place on a day. */
    fun chart(place: FoehnPlace, day: FoehnDayInput): FoehnChart
}

/** The days with levels: today and the next 4. Later days found too few foehn days. */
const val FOEHN_FORECAST_DAYS = 5

/** November to February. */
val FOEHN_WINTER_MONTHS: Set<Int> = setOf(11, 12, 1, 2)

/**
 * The calibrated rule: the pressure difference across the ridge against the limits of the zone of the place.
 * North of the ridge a positive difference means south foehn; south of it a negative one means north foehn.
 */
object PressureDifferenceFoehnRule : FoehnRule {
    override fun signal(place: FoehnPlace, hour: FoehnHourInput): FoehnSignal {
        val difference = hour.pressureDifferenceHpa?.takeIf(Double::isFinite) ?: return FoehnSignal.NO_DATA
        val towardsPlace = if (place.zone.side == RidgeSide.NORTH) difference else -difference
        val limits = place.zone.requiredLimits
        val likely = if (hour.month in WINTER_MONTHS) limits.likelyWinterHpa else limits.likelyHpa
        val possible = limits.possibleHpa
        return when {
            towardsPlace >= limits.strongHpa -> FoehnSignal.STRONG
            towardsPlace >= likely -> FoehnSignal.LIKELY
            possible != null && towardsPlace >= possible -> FoehnSignal.POSSIBLE
            else -> FoehnSignal.NONE
        }
    }

    override fun chart(place: FoehnPlace, day: FoehnDayInput): FoehnChart {
        val limits = place.zone.requiredLimits
        return FoehnChart(
            south = place.sector.south,
            north = place.sector.north,
            possibleHpa = limits.possibleHpa,
            likelyHpa = if (day.month in WINTER_MONTHS) limits.likelyWinterHpa else limits.likelyHpa,
            strongHpa = limits.strongHpa,
        )
    }

    /** November to February. */
    val WINTER_MONTHS: Set<Int> = FOEHN_WINTER_MONTHS

    private val FoehnZone.requiredLimits: FoehnLimits
        get() = requireNotNull(limits) { "$name has no pressure limits of its own" }
}

/**
 * The potential temperature of air at 2 m, K: the temperature brought down or up to 1000 hPa without exchange of
 * heat. The pressure is the standard atmosphere's at [elevationM], the height of the model's answer for the point.
 */
fun potentialTemperatureK(temperatureC: Double, elevationM: Double): Double {
    val pressureHpa = STANDARD_SEA_LEVEL_HPA * (1 - STANDARD_LAPSE_PER_M * elevationM).pow(STANDARD_PRESSURE_EXPONENT)
    return (temperatureC + KELVIN_AT_ZERO_C) * (REFERENCE_PRESSURE_HPA / pressureHpa).pow(POISSON_EXPONENT)
}

private const val STANDARD_SEA_LEVEL_HPA = 1013.25
private const val STANDARD_LAPSE_PER_M = 2.25577e-5
private const val STANDARD_PRESSURE_EXPONENT = 5.25588
private const val KELVIN_AT_ZERO_C = 273.15
private const val REFERENCE_PRESSURE_HPA = 1000.0
private const val POISSON_EXPONENT = 0.2857
