package com.cloudbasepredictor.domain.forecast

/**
 * The air a thermal starts with when the terrain around the place is known.
 *
 * On flat land the thermal starts from the 2 m air with a small capped excess. In a valley and on a crest the 2 m air
 * differs from the air the slopes feed into the thermals, so there the start follows the free air at slope height.
 */
internal class ThermalStart(
    private val input: ThermalForecastInput,
    private val profile: List<ProfileLevel>,
    private val terrain: ThermalTerrain,
    private val triggerExcessC: Float,
) {
    private val valleyWeight = terrain.valleyWeight
    private val crestWeight = terrain.crestWeight
    private val followsTerrain = triggerExcessC > 0f && (valleyWeight > 0f || crestWeight > 0f)

    /** Height where the slopes feed the thermals, km ASL: up to the slope height in a valley, else the place. */
    private val sourceKm = input.elevationKm + valleyWeight * terrain.valleyDepthM / METERS_PER_KM

    /** Free air at the height of a crest, °C; null where the place is no crest or nothing heats the ground. */
    val crestFreeAirC: Float? = if (followsTerrain && crestWeight > 0f) {
        freeAirAtSurfacePressureC(input.elevationKm, useSurface = false)
    } else {
        null
    }

    private val slopeStartIsOpen = followsTerrain && valleyWeight > 0f &&
        (triggerExcessC >= SLOPE_START_TRIGGER_C || isMorningOfSunnyDay())

    private fun isMorningOfSunnyDay(): Boolean =
        (input.dayMaxTriggerExcessC ?: 0f) >= SUNNY_DAY_TRIGGER_C && triggerExcessC >= SLOPE_START_MORNING_TRIGGER_C

    /**
     * Excess over the 2 m air of the thermal that rises from the place, °C. [lineScale] is the share of the nominal
     * excess for the low or high line. [excessWithoutTerrainC] limits the warming at a valley floor.
     */
    fun excessC(lineScale: Float, excessWithoutTerrainC: Float): Float {
        val plainExcessC = (triggerExcessC * EXCESS_SHARE).coerceAtMost(MAX_EXCESS_C) * lineScale
        if (!followsTerrain) return plainExcessC
        val slopeExcessC = slopeExcessC(lineScale)
        val slopeThermalC = freeAirAtSurfacePressureC(sourceKm, useSurface = crestWeight == 0f) + slopeExcessC
        val lowest = plainExcessC - crestWeight * (plainExcessC + MAX_CREST_COOLING_C)
        val highest = plainExcessC + valleyWeight * (excessWithoutTerrainC - plainExcessC).coerceAtLeast(0f)
        return (slopeThermalC - input.surfaceTemperatureC).coerceIn(lowest, highest)
            .coerceAtMost(highestCrestExcessC(slopeExcessC))
    }

    /** Keeps the thermal of a crest close to the free air there; a crest that is also a valley floor less so. */
    private fun highestCrestExcessC(slopeExcessC: Float): Float {
        val pureCrestWeight = crestWeight * (1f - valleyWeight)
        if (crestFreeAirC == null || pureCrestWeight <= 0f) return Float.POSITIVE_INFINITY
        val warmestC = crestFreeAirC + slopeExcessC + CREST_WARM_LIMIT_C / pureCrestWeight
        return warmestC - input.surfaceTemperatureC
    }

    /**
     * The top of a thermal that leaves the slopes above a valley floor, or null when the slopes do not work yet, when
     * the valley air is far colder than the slope air, or when the place is no valley floor.
     */
    fun slopeStartTop(lineScale: Float): ThermalTop? {
        val slopeExcessC = slopeExcessC(lineScale)
        val slopeAirC = freeAirAtSurfacePressureC(sourceKm, useSurface = true)
        val valleyDeficitC = slopeAirC - input.surfaceTemperatureC
        return if (slopeStartIsOpen && valleyDeficitC <= MAX_VALLEY_DEFICIT_C) {
            topFromSlope(slopeAirC + slopeExcessC, slopeExcessC)
        } else {
            null
        }
    }

    private fun topFromSlope(thermalC: Float, slopeExcessC: Float): ThermalTop {
        val thetaK = potentialTemperatureK(thermalC, input.surfacePressureHpa)
        val startExcessC = thermalC - input.surfaceTemperatureC
        val realLevels = profile.drop(1).filter { !it.isSynthetic }
        var below = realLevels.lastOrNull { it.heightKm <= sourceKm } ?: profile.first()
        var belowKm = sourceKm
        var belowDiffC = slopeExcessC
        for (level in realLevels.filter { it.heightKm > sourceKm }) {
            val diffC = dryAdiabatTempC(thetaK, level.pressureHpa) - level.temperatureC
            if (diffC <= 0f) {
                val fraction = crossingFraction(belowDiffC, diffC)
                val topKm = belowKm + fraction * (level.heightKm - belowKm)
                return ThermalTop(topKm, below, level, profileTopLimited = false, startExcessC = startExcessC)
            }
            below = level
            belowKm = level.heightKm
            belowDiffC = diffC
        }
        return ThermalTop(
            topKm = profile.last().heightKm,
            bracketLower = profile.getOrNull(profile.lastIndex - 1),
            bracketUpper = profile.last(),
            profileTopLimited = true,
            startExcessC = startExcessC,
        )
    }

    private fun slopeExcessC(lineScale: Float): Float =
        (triggerExcessC * EXCESS_SHARE).coerceAtMost(MAX_SLOPE_EXCESS_C) * lineScale

    private fun freeAirAtSurfacePressureC(heightKm: Float, useSurface: Boolean): Float =
        dryAdiabatTempC(freeAirThetaK(heightKm, useSurface), input.surfacePressureHpa)

    /**
     * Potential temperature of the free air, linear in height between the levels of the model. Below the lowest level
     * it follows the line from the 2 m air to that level or, without [useSurface], the two lowest levels.
     */
    private fun freeAirThetaK(heightKm: Float, useSurface: Boolean): Float {
        val surface = profile.first()
        val levels = profile.drop(1).filter { !it.isSynthetic }
        val first = levels.firstOrNull() ?: return surface.thetaK()
        val upperIndex = levels.indexOfFirst { heightKm <= it.heightKm }
        return when {
            upperIndex < 0 -> levels.last().thetaK()
            upperIndex > 0 -> thetaBetween(levels[upperIndex - 1], levels[upperIndex], heightKm)
            useSurface || levels.size < 2 -> thetaBetween(surface, first, heightKm)
            else -> {
                val second = levels[1]
                val gradient = (second.thetaK() - first.thetaK()) /
                    (second.heightKm - first.heightKm).coerceAtLeast(MIN_LEVEL_SPACING_KM)
                first.thetaK() - gradient * (first.heightKm - heightKm)
            }
        }
    }

    private fun thetaBetween(lower: ProfileLevel, upper: ProfileLevel, heightKm: Float): Float {
        val spanKm = (upper.heightKm - lower.heightKm).coerceAtLeast(MIN_LEVEL_SPACING_KM)
        return lower.thetaK() + (upper.thetaK() - lower.thetaK()) * (heightKm - lower.heightKm) / spanKm
    }

    private fun ProfileLevel.thetaK(): Float = potentialTemperatureK(temperatureC, pressureHpa)

    companion object {
        /** Excess of the thermal over the air it starts from, as a share of the heating at the ground. */
        private const val EXCESS_SHARE = 0.55f

        /** Highest nominal excess of a thermal over the 2 m air, °C. */
        private const val MAX_EXCESS_C = 1f

        /** Highest nominal excess of a thermal over the free air at slope height, °C. */
        private const val MAX_SLOPE_EXCESS_C = 1.5f

        /** Excess of the low and the high line as a share of the nominal one. */
        const val LOW_LINE_SCALE = 0.35f / 0.55f
        const val HIGH_LINE_SCALE = 0.80f / 0.55f

        /** On a crest the thermal may start at most this much colder than the 2 m air, °C. */
        private const val MAX_CREST_COOLING_C = 3f

        /** On a crest the thermal is at most this much warmer than a slope thermal in the free air, °C. */
        private const val CREST_WARM_LIMIT_C = 1f

        /** Heating at the ground from which thermals leave the slopes above a valley floor, °C. */
        private const val SLOPE_START_TRIGGER_C = 5f

        /** The same in the morning of a day whose largest heating reaches [SUNNY_DAY_TRIGGER_C], °C. */
        private const val SLOPE_START_MORNING_TRIGGER_C = 2f
        private const val SUNNY_DAY_TRIGGER_C = 6f

        /** With a valley air colder than the slope air by more than this the slope start is not used, °C. */
        private const val MAX_VALLEY_DEFICIT_C = 6f

        private const val MIN_LEVEL_SPACING_KM = 0.001f
        private const val METERS_PER_KM = 1000f
    }
}

/** A thermal top, km ASL, with the profile levels around it and the excess of its air over the 2 m air. */
internal data class ThermalTop(
    val topKm: Float,
    val bracketLower: ProfileLevel?,
    val bracketUpper: ProfileLevel?,
    val profileTopLimited: Boolean,
    val startExcessC: Float,
) {
    val bracketDepthKm: Float
        get() = if (bracketLower != null && bracketUpper != null) {
            kotlin.math.abs(bracketUpper.heightKm - bracketLower.heightKm)
        } else {
            0f
        }
}

/** Where the warmth of a thermal over the air around it reaches zero between two heights, as a share of the way. */
internal fun crossingFraction(lowerDiffC: Float, upperDiffC: Float): Float =
    (if (lowerDiffC - upperDiffC > MIN_DIFF_CHANGE_C) lowerDiffC / (lowerDiffC - upperDiffC) else UNKNOWN_CROSSING)
        .coerceIn(0f, 1f)

private const val MIN_DIFF_CHANGE_C = 0.001f
private const val UNKNOWN_CROSSING = 0.5f
