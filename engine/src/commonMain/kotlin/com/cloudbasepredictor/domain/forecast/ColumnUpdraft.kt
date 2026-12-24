package com.cloudbasepredictor.domain.forecast

import kotlin.math.pow

/** Updraft of a thermal, the same at every height of its column, m/s. */
internal data class ColumnUpdraft(val lowMps: Float, val nominalMps: Float, val highMps: Float)

/**
 * Updraft from the convective velocity scale: it grows with the cube root of the sun's heat at the ground times the
 * depth of the thermals. Null without radiation data.
 */
internal fun columnUpdraft(
    input: ThermalForecastInput,
    effectiveRadiationWm2: Float?,
    depthM: Float,
): ColumnUpdraft? {
    val radiationWm2 = heatingRadiationWm2(input.heatingInput, effectiveRadiationWm2) ?: return null
    val nominal = UPDRAFT_PER_VELOCITY_SCALE *
        velocityScaleMps(radiationWm2, depthM, input.surfaceTemperatureC, input.surfacePressureHpa)
    return ColumnUpdraft(lowMps = nominal * LOW_SHARE, nominalMps = nominal, highMps = nominal * HIGH_SHARE)
}

/** The convective velocity scale (g/T * F * depth)^(1/3) if all the radiation became the heat flux F. */
private fun velocityScaleMps(radiationWm2: Float, depthM: Float, temperatureC: Float, pressureHpa: Float): Float {
    if (radiationWm2 <= 0f || depthM <= 0f) return 0f
    val temperatureK = temperatureC + KELVIN_OFFSET
    val airDensity = pressureHpa * PA_PER_HPA / (DRY_AIR_GAS_CONSTANT * temperatureK)
    val heatFlux = radiationWm2 / (airDensity * AIR_HEAT_CAPACITY)
    return (GRAVITY_MPS2 / temperatureK * heatFlux * depthM).pow(CUBE_ROOT)
}

/**
 * Updraft of the thermal a pilot circles in, per unit of the velocity scale. It also holds the share of the
 * radiation that becomes heat in the air. Fitted to lidar and flight measurements.
 */
private const val UPDRAFT_PER_VELOCITY_SCALE = 0.70f

/** Low and high value as shares of the nominal one. */
private const val LOW_SHARE = 0.75f
private const val HIGH_SHARE = 1.25f

private const val CUBE_ROOT = 1f / 3f
private const val GRAVITY_MPS2 = 9.81f
private const val KELVIN_OFFSET = 273.15f
private const val PA_PER_HPA = 100f

/** J/(kg K). */
private const val DRY_AIR_GAS_CONSTANT = 287.05f

/** J/(kg K) at constant pressure. */
private const val AIR_HEAT_CAPACITY = 1005f
