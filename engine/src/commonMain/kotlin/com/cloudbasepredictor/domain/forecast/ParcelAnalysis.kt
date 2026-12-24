package com.cloudbasepredictor.domain.forecast

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * One level in the atmospheric profile used for parcel analysis.
 */
data class ProfileLevel(
    val pressureHpa: Float,
    val temperatureC: Float,
    val dewPointC: Float?,
    val heightKm: Float,
    val relativeHumidityPercent: Float? = null,
    val cloudCoverPercent: Float? = null,
    val windSpeedKmh: Float? = null,
    val isSynthetic: Boolean = false,
)

/**
 * Input parameters for surface heating estimation.
 */
data class SurfaceHeatingInput(
    /** Local solar time, hours: 12 when the sun is highest. See [solarHourOfDay]. */
    val solarHour: Float,
    val shortwaveRadiationWm2: Float?,
    val previousShortwaveRadiationWm2: Float? = null,
    val cloudCoverLowPercent: Float?,
    val cloudCoverMidPercent: Float?,
    val cloudCoverHighPercent: Float?,
    val precipitationMm: Float?,
    val isDay: Boolean?,
)

/**
 * Separates local trigger heating from the smaller excess that should be transported aloft.
 */
data class SurfaceHeatingEstimate(
    val triggerExcessC: Float,
    val conservativeDryTopExcessC: Float,
    val nominalDryTopExcessC: Float,
    val optimisticDryTopExcessC: Float,
    val effectiveRadiationWm2: Float?,
)

// ────────────────────────────────────────────────────────────────────
// Thermodynamic constants
// ────────────────────────────────────────────────────────────────────

/** Poisson constant R_d / C_pd for dry air. */
private const val KAPPA = 0.286f

/** Gravity, m/s². */
internal const val GRAVITY_MPS2 = 9.81f

/** 0 °C in kelvin. */
internal const val KELVIN_OFFSET = 273.15f

/** Specific gas constant for dry air, J/(kg·K). */
private const val RD = 287f

/** Specific heat of dry air at constant pressure, J/(kg·K). */
private const val CPD = 1004f

/** Ratio of gas constants Rd/Rv used in mixing-ratio formulas. */
private const val EPSILON = 0.622f

/** Cap for surface heating estimate, °C. */
private const val MAX_SURFACE_HEATING_C = 8f

/** Default conservative surface heating when no radiation data available, °C. */
private const val DEFAULT_SURFACE_HEATING_C = 2f

/** Minimum surface heating during daytime, °C. */
private const val MIN_DAYTIME_SURFACE_HEATING_C = 0.5f

private const val SOLAR_NOON_HOUR = 12f

/** The surface heats only within this many hours of solar noon: 15 forecast hours at most, usually 14. */
private const val HEATING_WINDOW_HALF_WIDTH_H = 7f

private const val SECONDS_PER_HOUR = 3600
private const val DEGREES_PER_HOUR = 15.0
private const val HOURS_PER_DAY = 24.0

/**
 * Maximum reference shortwave radiation for scaling, W/m².
 * A very sunny summer midday ~ 800–1000 W/m².
 */
private const val REFERENCE_RADIATION_WM2 = 900f

// ────────────────────────────────────────────────────────────────────
// Surface heating estimation
// ────────────────────────────────────────────────────────────────────

/**
 * Estimates convective surface heating above T2m based on radiation, clouds,
 * precipitation and local solar time. Returns °C offset.
 */
fun estimateSurfaceHeating(input: SurfaceHeatingInput): Float {
    // Night time — no convective heating
    if (!input.isInHeatingWindow()) return 0f

    // If we have shortwave radiation, use it as primary driver
    val radiationFraction = input.shortwaveRadiationWm2?.let {
        (it / REFERENCE_RADIATION_WM2).coerceIn(0f, 1.2f)
    }

    val cloudPenalty = if (radiationFraction != null) {
        lowCloudHeatingPenalty(input)
    } else {
        val low = (input.cloudCoverLowPercent ?: 0f) / 100f
        val mid = (input.cloudCoverMidPercent ?: 0f) / 100f
        val high = (input.cloudCoverHighPercent ?: 0f) / 100f
        (low * 0.7f + mid * 0.4f + high * 0.15f).coerceIn(0f, 0.85f)
    }

    val precipPenalty = precipitationHeatingPenalty(input)

    val solarFactor = solarElevationFactor(input.hoursFromSolarNoon())

    val baseHeating = if (radiationFraction != null) {
        // Radiation-driven: up to ~MAX_SURFACE_HEATING_C at peak radiation
        radiationFraction * MAX_SURFACE_HEATING_C * solarFactor
    } else {
        // No radiation data: use conservative default with solar curve.
        // The cloud penalty is applied once below (shared with the radiation branch).
        DEFAULT_SURFACE_HEATING_C * solarFactor
    }

    val heating = baseHeating * (1f - cloudPenalty) * (1f - precipPenalty)
    return heating.coerceIn(MIN_DAYTIME_SURFACE_HEATING_C, MAX_SURFACE_HEATING_C)
}

/**
 * Estimates thermal-trigger excess and the smaller entrainment-aware excess used for dry-top.
 *
 * Open-Meteo shortwave radiation is an hourly mean for the preceding hour. Blend the current
 * and previous values lightly so a single timestamp is not treated as an instantaneous flux.
 */
fun estimateThermalHeatingEstimate(input: SurfaceHeatingInput): SurfaceHeatingEstimate {
    val effectiveRadiation = when {
        input.shortwaveRadiationWm2 != null && input.previousShortwaveRadiationWm2 != null ->
            (input.shortwaveRadiationWm2 * 0.65f) + (input.previousShortwaveRadiationWm2 * 0.35f)
        else -> input.shortwaveRadiationWm2
    }
    val triggerExcess = estimateSurfaceHeating(
        input.copy(shortwaveRadiationWm2 = effectiveRadiation),
    )
    val precipitation = input.precipitationMm ?: 0f
    val lowCloud = input.cloudCoverLowPercent ?: 100f
    val optimisticAllowed = precipitation <= 0.1f && lowCloud < 40f
    val optimisticExcess = if (optimisticAllowed) {
        (triggerExcess * 0.80f).coerceAtMost(5f)
    } else {
        (triggerExcess * 0.55f).coerceAtMost(3f)
    }
    return SurfaceHeatingEstimate(
        triggerExcessC = triggerExcess,
        conservativeDryTopExcessC = (triggerExcess * 0.35f).coerceAtMost(2f),
        nominalDryTopExcessC = (triggerExcess * 0.55f).coerceAtMost(3f),
        optimisticDryTopExcessC = optimisticExcess,
        effectiveRadiationWm2 = effectiveRadiation,
    )
}

/**
 * The part of [effectiveRadiationWm2] that heats the ground after the low cloud and rain penalties, W/m²; 0 at night,
 * null without radiation data.
 */
internal fun heatingRadiationWm2(input: SurfaceHeatingInput, effectiveRadiationWm2: Float?): Float? = when {
    effectiveRadiationWm2 == null -> null
    !input.isInHeatingWindow() -> 0f
    else -> effectiveRadiationWm2.coerceAtLeast(0f) *
        (1f - lowCloudHeatingPenalty(input)) * (1f - precipitationHeatingPenalty(input))
}

private fun SurfaceHeatingInput.hoursFromSolarNoon(): Float = abs(solarHour - SOLAR_NOON_HOUR)

private fun SurfaceHeatingInput.isInHeatingWindow(): Boolean =
    isDay != false && hoursFromSolarNoon() <= HEATING_WINDOW_HALF_WIDTH_H

/** Radiation data already hold most of the shade; this is the rest that thick low cloud takes away. */
private fun lowCloudHeatingPenalty(input: SurfaceHeatingInput): Float {
    val low = input.cloudCoverLowPercent ?: 0f
    return LOW_CLOUD_HEATING_PENALTIES.firstOrNull { (coverPercent, _) -> low >= coverPercent }?.second ?: 0f
}

/** Low cloud cover from which a penalty applies, %, and the share of the heating it takes away. */
private val LOW_CLOUD_HEATING_PENALTIES = listOf(85f to 0.60f, 70f to 0.40f, 50f to 0.20f)

/** Precipitation suppresses thermals. */
private fun precipitationHeatingPenalty(input: SurfaceHeatingInput): Float =
    if ((input.precipitationMm ?: 0f) > MIN_PRECIPITATION_MM) PRECIPITATION_HEATING_PENALTY else 0f

private const val MIN_PRECIPITATION_MM = 0.1f
private const val PRECIPITATION_HEATING_PENALTY = 0.6f

/** Simple solar elevation factor: 1 at solar noon, falling linearly to 0 eight hours away. */
private fun solarElevationFactor(hoursFromSolarNoon: Float): Float =
    (1f - hoursFromSolarNoon / 8f).coerceIn(0f, 1f)

/**
 * Mean local solar time of the values an Open-Meteo forecast gives for [clockHour], in hours from 0 to 24.
 *
 * [utcOffsetSeconds] is the offset of the forecast answer, which includes daylight saving time. Its fraction
 * of an hour is dropped on purpose: Open-Meteo labels the hours with the full offset, but the values are those
 * of whole UTC hours, shifted by the offset truncated toward zero. Answers for timezone=auto and timezone=GMT
 * match with a shift of exactly 5 h at +5:30 and +5:45, -3 h at -3:30 and -9 h at -9:30.
 *
 * The result wraps around the day because clocks near the date line
 * can be a whole day away from the longitude.
 *
 * The equation of time is left out: it moves solar noon by at most 16 minutes, which changes the solar
 * factor by at most 0.034, far less than the triangle itself differs from the real sun.
 */
fun solarHourOfDay(clockHour: Int, longitudeDeg: Double, utcOffsetSeconds: Int): Float =
    (clockHour - wholeOffsetHours(utcOffsetSeconds) + longitudeDeg / DEGREES_PER_HOUR).mod(HOURS_PER_DAY).toFloat()

/** Integer division truncates toward zero, as the forecast service does for negative offsets too. */
private fun wholeOffsetHours(utcOffsetSeconds: Int): Int = utcOffsetSeconds / SECONDS_PER_HOUR

// ────────────────────────────────────────────────────────────────────
// Thermodynamic helpers (pure functions)
// ────────────────────────────────────────────────────────────────────

/** Potential temperature θ (K) from temperature (°C) and pressure (hPa). */
fun potentialTemperatureK(temperatureC: Float, pressureHpa: Float): Float {
    return (temperatureC + KELVIN_OFFSET) * (1000f / pressureHpa).pow(KAPPA)
}

/** Temperature (°C) from potential temperature θ (K) at a given pressure. */
fun dryAdiabatTempC(thetaK: Float, pressureHpa: Float): Float {
    return thetaK * (pressureHpa / 1000f).pow(KAPPA) - KELVIN_OFFSET
}

/** Saturation mixing ratio (g/kg) at given temperature and pressure. */
fun satMixingRatioGKg(temperatureC: Float, pressureHpa: Float): Float {
    val es = satVaporPressureHpa(temperatureC)
    val denom = pressureHpa - es
    return if (denom > 0.01f) 622f * es / denom else 622f * es / 0.01f
}

/**
 * Integrates a saturated parcel from one known point to another pressure level.
 *
 * This is the path that parcel guides and parcel analysis should follow above the LCL. Using the
 * dry parcel theta as a proxy here keeps the path too close to a dry adiabat, which is exactly
 * the regression reported on the Stuve interaction.
 *
 * Public because the Stuve chart UI renders parcel guide curves with the same integration.
 */
fun moistAdiabatTempFromPointC(
    startTemperatureC: Float,
    startPressureHpa: Float,
    targetPressureHpa: Float,
    stepHpa: Float = 2f,
): Float {
    if (abs(targetPressureHpa - startPressureHpa) < 0.01f) return startTemperatureC

    var temperatureK = startTemperatureC + KELVIN_OFFSET
    var pressureHpa = startPressureHpa
    val direction = if (targetPressureHpa < startPressureHpa) -1f else 1f
    val step = stepHpa * direction

    while (
        (direction < 0f && pressureHpa > targetPressureHpa + 0.01f) ||
            (direction > 0f && pressureHpa < targetPressureHpa - 0.01f)
    ) {
        val nextPressureHpa = if (abs(targetPressureHpa - pressureHpa) <= abs(step)) {
            targetPressureHpa
        } else {
            pressureHpa + step
        }
        val midpointPressureHpa = (pressureHpa + nextPressureHpa) / 2f
        val temperatureC = temperatureK - KELVIN_OFFSET
        val saturationVaporPressureHpa = satVaporPressureHpa(temperatureC)
        val saturationMixingRatioKgKg = EPSILON * saturationVaporPressureHpa /
            (midpointPressureHpa - saturationVaporPressureHpa).coerceAtLeast(0.01f)
        val latentHeatJKg = 2.501e6f - 2370f * temperatureC
        val moistLapseRateKPerM = GRAVITY_MPS2 * (
            1f + (latentHeatJKg * saturationMixingRatioKgKg) / (RD * temperatureK)
            ) / (
            CPD + (latentHeatJKg * latentHeatJKg * saturationMixingRatioKgKg * EPSILON) /
                (RD * temperatureK * temperatureK)
            )
        val virtualTemperatureK = temperatureK * (1f + 0.61f * saturationMixingRatioKgKg)
        val dTemperatureDpHpa = moistLapseRateKPerM * RD * virtualTemperatureK / (GRAVITY_MPS2 * midpointPressureHpa)

        temperatureK += dTemperatureDpHpa * (nextPressureHpa - pressureHpa)
        pressureHpa = nextPressureHpa
    }

    return temperatureK - KELVIN_OFFSET
}

/** Tetens formula: saturation vapor pressure (hPa) from temperature (°C). */
fun satVaporPressureHpa(temperatureC: Float): Float {
    return 6.112f * exp(17.67f * temperatureC / (temperatureC + 243.5f))
}

/** Relative humidity as fraction 0..1 from temperature and dew point. */
fun relativeHumidityFraction(temperatureC: Float, dewPointC: Float): Float {
    val saturationAtTemp = satVaporPressureHpa(temperatureC)
    val saturationAtDewPoint = satVaporPressureHpa(dewPointC)
    return (saturationAtDewPoint / saturationAtTemp).coerceIn(0f, 1f)
}

/** Temperature (°C) of a mixing-ratio line at a given pressure. */
fun mixingRatioTemperatureC(mixingRatioGKg: Float, pressureHpa: Float): Float {
    val vaporPressure = mixingRatioGKg * pressureHpa / (622f + mixingRatioGKg)
    val lnRatio = ln(vaporPressure / 6.112f)
    return (243.5f * lnRatio) / (17.67f - lnRatio)
}

/** Estimate surface pressure (hPa) from elevation (m) using ISA barometric formula. */
fun estimateSurfacePressure(elevationM: Double): Float {
    return (1013.25 * (1.0 - 0.0065 * elevationM / 288.15).pow(5.2561)).toFloat()
}

/** Linear interpolation of environmental height by pressure. */
fun interpolateHeightKmAtPressure(
    profile: List<ProfileLevel>,
    pressureHpa: Float,
): Float? {
    val sorted = profile.sortedByDescending { it.pressureHpa }
    if (sorted.isEmpty()) return null
    sorted.firstOrNull { it.pressureHpa == pressureHpa }?.let { return it.heightKm }
    for (i in 0 until sorted.size - 1) {
        val lower = sorted[i]
        val upper = sorted[i + 1]
        if (pressureHpa <= lower.pressureHpa && pressureHpa >= upper.pressureHpa) {
            val fraction = (lower.pressureHpa - pressureHpa) / (lower.pressureHpa - upper.pressureHpa)
            return lower.heightKm + fraction * (upper.heightKm - lower.heightKm)
        }
    }
    return null
}
