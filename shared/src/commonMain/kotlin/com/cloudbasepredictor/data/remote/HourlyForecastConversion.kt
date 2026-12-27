package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.DailyForecast
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.math.ln
import kotlin.math.pow

/**
 * Converts the hourly response into [HourlyForecastData] — an intermediate
 * domain model that the UI layer transforms into chart models.
 *
 * The conversion groups raw parallel arrays (one value per hourly time step)
 * into per-hour, per-pressure-level data points.
 */
fun OpenMeteoHourlyForecastResponse.toHourlyForecastData(): HourlyForecastData {
    val hourly = this.hourly
    val times = hourly.time  // ISO-8601 local, e.g. "2026-04-12T14:00"

    val tempByPressure = hourly.temperaturesByPressure().toMap()
    val dewByPressure = hourly.dewPointsByPressure().toMap()
    val relativeHumidityByPressure = hourly.relativeHumidityByPressure().toMap()
    val cloudCoverByPressure = hourly.cloudCoverByPressure().toMap()
    val windSpeedByPressure = hourly.windSpeedsByPressure().toMap()
    val windDirByPressure = hourly.windDirectionsByPressure().toMap()
    val geoHeightByPressure = hourly.geopotentialHeightsByPressure().toMap()

    val hourlyPoints = times.mapIndexedNotNull { i, isoTime ->
        val dateStr = isoTime.substringBefore("T")   // "2026-04-12"
        val hourStr = isoTime.substringAfter("T").substringBefore(":")
        // Skip malformed timestamps rather than silently mapping them to midnight.
        val hour = hourStr.toIntOrNull() ?: return@mapIndexedNotNull null

        val pressureLevelData = STANDARD_PRESSURE_LEVELS.mapNotNull { pHpa ->
            val temp = tempByPressure[pHpa]?.getOrNull(i)
            val dew = dewByPressure[pHpa]?.getOrNull(i)
            val relativeHumidity = relativeHumidityByPressure[pHpa]?.getOrNull(i)
            val cloudCover = cloudCoverByPressure[pHpa]?.getOrNull(i)
            val ws = windSpeedByPressure[pHpa]?.getOrNull(i)
            val wd = windDirByPressure[pHpa]?.getOrNull(i)
            val gh = geoHeightByPressure[pHpa]?.getOrNull(i)
            if (temp == null) return@mapNotNull null
            PressureLevelPoint(
                pressureHpa = pHpa,
                temperatureC = temp,
                dewPointC = dew,
                windSpeedKmh = ws,
                windDirectionDeg = wd,
                geopotentialHeightM = gh,
                relativeHumidityPercent = relativeHumidity,
                cloudCoverPercent = cloudCover,
            )
        }
        val completedPressureLevelData = completePressureLevels(pressureLevelData)

        HourlyPoint(
            date = dateStr,
            hour = hour,
            temperature2mC = hourly.temperature2m?.getOrNull(i),
            dewPoint2mC = hourly.dewPoint2m?.getOrNull(i),
            cloudCoverLowPercent = hourly.cloudCoverLow?.getOrNull(i),
            cloudCoverMidPercent = hourly.cloudCoverMid?.getOrNull(i),
            cloudCoverHighPercent = hourly.cloudCoverHigh?.getOrNull(i),
            precipitationMm = hourly.precipitation?.getOrNull(i),
            precipitationProbabilityPercent = hourly.precipitationProbability?.getOrNull(i),
            windSpeed10mKmh = hourly.windSpeed10m?.getOrNull(i),
            windDirection10mDeg = hourly.windDirection10m?.getOrNull(i),
            capeJKg = hourly.cape?.getOrNull(i),
            freezingLevelHeightM = hourly.freezingLevelHeight?.getOrNull(i),
            surfacePressureHpa = hourly.surfacePressure?.getOrNull(i),
            shortwaveRadiationWm2 = hourly.shortwaveRadiation?.getOrNull(i),
            sunshineDurationS = hourly.sunshineDuration?.getOrNull(i),
            isDay = hourly.isDay?.getOrNull(i),
            pressureLevels = completedPressureLevelData,
            liftedIndexC = hourly.liftedIndex?.getOrNull(i),
            convectiveInhibitionJKg = hourly.convectiveInhibition?.getOrNull(i),
            boundaryLayerHeightM = hourly.boundaryLayerHeight?.getOrNull(i),
            windGusts10mKmh = hourly.windGusts10m?.getOrNull(i),
        )
    }

    val dailyForecasts = daily?.let {
        OpenMeteoForecastResponse(daily = it).toDomainModels()
    } ?: emptyList()

    return HourlyForecastData(
        latitude = latitude,
        longitude = longitude,
        elevation = elevation,
        hourlyPoints = hourlyPoints,
        dailyForecasts = dailyForecasts,
        utcOffsetSeconds = utcOffsetSeconds,
        timezone = timezone,
    )
}

/**
 * Intermediate domain model holding all forecast data needed for chart construction.
 */
@Serializable
data class HourlyForecastData(
    val latitude: Double,
    val longitude: Double,
    val elevation: Double?,
    val hourlyPoints: List<HourlyPoint>,
    val dailyForecasts: List<DailyForecast>,
    val utcOffsetSeconds: Int = 0,
    val timezone: String? = null,
    /**
     * Terrain heights at the `terrainSamplePoints` of the place, metres ASL; `FLAT_TERRAIN_HEIGHTS` on flat land, null
     * while they are not known. They are kept by `TerrainHeightsRepository`, not with the forecast.
     */
    @Transient
    val terrainHeightsM: List<Double>? = null,
    /** True when the heights are not there because their download failed; it goes on being asked for. */
    @Transient
    val isTerrainMissing: Boolean = false,
) {
    /** Group hourly points by their date string (yyyy-MM-dd). */
    fun pointsByDate(): Map<String, List<HourlyPoint>> =
        hourlyPoints.groupBy { it.date }
}

/**
 * One hour of forecast data combining surface and pressure-level variables.
 */
@Serializable
data class HourlyPoint(
    /** Date in yyyy-MM-dd format. */
    val date: String,
    /** Local hour (0–23). */
    val hour: Int,
    /** Surface temperature at 2 m, °C. */
    val temperature2mC: Double?,
    /** Surface dewpoint at 2 m, °C. */
    val dewPoint2mC: Double?,
    /** Low cloud cover (0–3 km AGL), percent. */
    val cloudCoverLowPercent: Double?,
    /** Mid cloud cover (3–8 km AGL), percent. */
    val cloudCoverMidPercent: Double?,
    /** High cloud cover (>8 km AGL), percent. */
    val cloudCoverHighPercent: Double?,
    /** Precipitation in preceding hour, mm. */
    val precipitationMm: Double?,
    /** Precipitation probability, percent. */
    val precipitationProbabilityPercent: Double?,
    /** Surface wind speed at 10 m, km/h. */
    val windSpeed10mKmh: Double?,
    /** Surface wind direction at 10 m, degrees (meteorological). */
    val windDirection10mDeg: Double?,
    /** Convective Available Potential Energy, J/kg. */
    val capeJKg: Double?,
    /** Freezing level (0 °C isotherm) height, metres above sea level. */
    val freezingLevelHeightM: Double?,
    /** Surface pressure, hPa. Null if not available from model. */
    val surfacePressureHpa: Double? = null,
    /** Shortwave solar radiation (preceding hour mean), W/m². Null if not available. */
    val shortwaveRadiationWm2: Double? = null,
    /** Sunshine duration in the preceding hour, seconds (0–3600). Null if not available. */
    val sunshineDurationS: Double? = null,
    /** 1 if daytime, 0 if night. Null if not available. */
    val isDay: Double? = null,
    /** Data at each requested pressure level. */
    val pressureLevels: List<PressureLevelPoint>,
    /** Lifted index, °C. Negative values indicate increasing moist-convection potential. */
    val liftedIndexC: Double? = null,
    /** Model-supplied convective inhibition, J/kg. */
    val convectiveInhibitionJKg: Double? = null,
    /** Model-supplied boundary-layer height, metres above ground. */
    val boundaryLayerHeightM: Double? = null,
    /**
     * Strongest gust 10 m above the ground in the preceding hour, km/h. Null when the model gives none and in
     * forecasts saved before gusts were requested.
     */
    val windGusts10mKmh: Double? = null,
)

/**
 * Atmospheric data at a single pressure level for one hour.
 */
@Serializable
data class PressureLevelPoint(
    /** Pressure level, hPa. */
    val pressureHpa: Int,
    /** Temperature, °C. */
    val temperatureC: Double,
    /** Dewpoint temperature, °C. Null if not available. */
    val dewPointC: Double?,
    /** Wind speed, km/h. */
    val windSpeedKmh: Double?,
    /** Wind direction, degrees (meteorological). */
    val windDirectionDeg: Double?,
    /** Geopotential height, metres above sea level. */
    val geopotentialHeightM: Double?,
    /** Relative humidity at this pressure level, percent. Null if unavailable. */
    val relativeHumidityPercent: Double? = null,
    /** Cloud cover at this pressure level, percent. Null if unavailable. */
    val cloudCoverPercent: Double? = null,
    /** True when this level was synthesized by interpolation/extrapolation, not returned directly. */
    val isSynthetic: Boolean = false,
)

internal val STANDARD_PRESSURE_LEVELS = listOf(
    1000, 975, 950, 925, 900, 875, 850, 800, 750, 700,
    650, 600, 550, 500, 450, 400, 350, 300, 250,
)

private const val MIN_DEWPOINT_SPREAD_C = 1.5
private const val MAX_SYNTHETIC_WIND_SPEED_KMH = 180.0
private const val EXTRAPOLATION_LEVELS = 4
private const val FULL_CIRCLE_DEG = 360.0

/**
 * Fills the standard levels the model did not deliver, each from the delivered levels only. Between two of them every
 * value, the height included, is linear in the logarithm of the pressure. Outside them, or where a value is known on
 * one side only, the nearest levels are extended to the height the filled level gets.
 */
private fun completePressureLevels(
    realLevels: List<PressureLevelPoint>,
): List<PressureLevelPoint> {
    if (realLevels.isEmpty()) return emptyList()

    val sorted = realLevels.sortedByDescending { it.pressureHpa }
    val filled = (STANDARD_PRESSURE_LEVELS - sorted.map { it.pressureHpa }.toSet())
        .mapNotNull { pressure -> fillPressureLevel(pressure, sorted) }
    return (sorted + filled).sortedByDescending { it.pressureHpa }
}

private fun fillPressureLevel(
    pressureHpa: Int,
    realLevels: List<PressureLevelPoint>,
): PressureLevelPoint? {
    val heights = realLevels.samples { it.geopotentialHeightM }
    val heightM = heights.interpolate(pressureHpa) ?: extrapolateHeight(pressureHpa, heights)
    val temperatures = realLevels.samples { it.temperatureC }
    val temperatureC = temperatures.interpolate(pressureHpa)
        ?: temperatures.extrapolate(pressureHpa, heightM)
        ?: return null
    val dewPoints = realLevels.samples { it.dewPointC }
    val windSpeeds = realLevels.samples { it.windSpeedKmh }
    // Speed and direction apart: the mean of two wind vectors is slower than the wind that turns between them.
    val windDirections = realLevels.samples { it.windDirectionDeg }.unwrapAngles()

    return PressureLevelPoint(
        pressureHpa = pressureHpa,
        temperatureC = temperatureC,
        dewPointC = dewPoints.interpolate(pressureHpa)?.coerceAtMost(temperatureC)
            ?: dewPoints.extrapolate(pressureHpa, heightM)?.coerceAtMost(temperatureC - MIN_DEWPOINT_SPREAD_C),
        windSpeedKmh = windSpeeds.interpolate(pressureHpa)
            ?: windSpeeds.extrapolate(pressureHpa, heightM)?.coerceIn(0.0, MAX_SYNTHETIC_WIND_SPEED_KMH),
        windDirectionDeg = (
            windDirections.interpolate(pressureHpa) ?: windDirections.extrapolate(pressureHpa, heightM)
            )?.mod(FULL_CIRCLE_DEG),
        geopotentialHeightM = heightM,
        isSynthetic = true,
    )
}

/** The levels that have the value, in the order of the receiver: highest pressure first. */
private fun List<PressureLevelPoint>.samples(
    valueSelector: (PressureLevelPoint) -> Double?,
): List<AtmosphericSample> = mapNotNull { level ->
    valueSelector(level)?.let { value ->
        AtmosphericSample(
            pressureHpa = level.pressureHpa,
            heightMeters = level.geopotentialHeightM ?: approxHeightForPressureHpa(level.pressureHpa),
            value = value,
        )
    }
}

/** Null unless the value is known on both sides of the pressure. */
private fun List<AtmosphericSample>.interpolate(pressureHpa: Int): Double? {
    val lower = lastOrNull { it.pressureHpa > pressureHpa }
    val upper = firstOrNull { it.pressureHpa < pressureHpa }
    if (lower == null || upper == null) return null
    val share = ln(lower.pressureHpa.toDouble() / pressureHpa) /
        ln(lower.pressureHpa.toDouble() / upper.pressureHpa)
    return lower.value + share * (upper.value - lower.value)
}

/** Value at a height on the straight line fitted to the samples closest to the pressure. */
private fun List<AtmosphericSample>.extrapolate(pressureHpa: Int, heightM: Double): Double? {
    val samples = nearestTo(pressureHpa)
    if (samples.isEmpty()) return null

    val meanX = samples.map { it.heightMeters }.average()
    val meanY = samples.map { it.value }.average()
    val denominator = samples.sumOf { (it.heightMeters - meanX) * (it.heightMeters - meanX) }
    val slope = if (denominator < 1e-6) {
        0.0
    } else {
        samples.sumOf { (it.heightMeters - meanX) * (it.value - meanY) } / denominator
    }
    return meanY + slope * (heightM - meanX)
}

/** Height in the standard atmosphere, moved by what the nearest levels differ from it. */
private fun extrapolateHeight(pressureHpa: Int, heights: List<AtmosphericSample>): Double {
    val offsets = heights.nearestTo(pressureHpa).map { it.value - approxHeightForPressureHpa(it.pressureHpa) }
    val offsetM = if (offsets.isEmpty()) 0.0 else offsets.average()
    return approxHeightForPressureHpa(pressureHpa) + offsetM
}

/** The closest samples to a pressure outside their range. */
private fun List<AtmosphericSample>.nearestTo(pressureHpa: Int): List<AtmosphericSample> =
    if (none { it.pressureHpa < pressureHpa }) takeLast(EXTRAPOLATION_LEVELS) else take(EXTRAPOLATION_LEVELS)

private fun approxHeightForPressureHpa(pressureHpa: Int): Double {
    return 44330.0 * (1.0 - (pressureHpa / 1013.25).pow(0.1903))
}

/** Directions in degrees such that each step to the next level turns the short way. */
private fun List<AtmosphericSample>.unwrapAngles(): List<AtmosphericSample> {
    if (isEmpty()) return this
    return drop(1).runningFold(first()) { previous, sample ->
        val turn = (sample.value - previous.value).mod(FULL_CIRCLE_DEG)
        sample.copy(value = previous.value + if (turn > FULL_CIRCLE_DEG / 2) turn - FULL_CIRCLE_DEG else turn)
    }
}

private data class AtmosphericSample(
    val pressureHpa: Int,
    val heightMeters: Double,
    val value: Double,
)
