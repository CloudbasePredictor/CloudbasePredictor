package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.terrain.FLAT_TERRAIN_HEIGHTS
import com.cloudbasepredictor.domain.forecast.ProfileLevel
import com.cloudbasepredictor.domain.forecast.SurfaceHeatingInput
import com.cloudbasepredictor.domain.forecast.ThermalForecastEngine
import com.cloudbasepredictor.domain.forecast.ThermalForecastInput
import com.cloudbasepredictor.domain.forecast.ThermalForecastLayer
import com.cloudbasepredictor.domain.forecast.ThermalForecastResult
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import com.cloudbasepredictor.domain.forecast.estimateSurfacePressure
import com.cloudbasepredictor.domain.forecast.estimateThermalHeatingEstimate
import com.cloudbasepredictor.domain.forecast.isInHeatingWindow
import com.cloudbasepredictor.domain.forecast.solarHourOfDay

/** The thermals of one hour: what the engine gets and what it makes of it. */
class HourlyThermals(
    val point: HourlyPoint,
    /** Null when the hour lacks the 2 m air or the pressure levels. */
    val input: ThermalForecastInput?,
    /** Null when the hour lacks the data for the calculation. */
    val result: ThermalForecastResult?,
    private val canGroundHeat: Boolean,
) {
    /** The layers without negligible thermals (rounding artefacts). */
    val layers: List<ThermalForecastLayer> =
        result?.layers.orEmpty().filterNot { it.updraftNominalMps < MIN_THERMAL_STRENGTH_MPS }

    /** True when the ground can heat but the data is missing. Other hours without a result have no thermals. */
    val isUnknown: Boolean get() = result == null && canGroundHeat
}

/**
 * The thermals of the hours the charts show, with the terrain heights when they are known. The only way from a
 * forecast to the engine: the thermic chart and the list of places both use it, so they cannot contradict each other.
 */
fun HourlyForecastData.thermalsOfDay(dayIndex: Int): List<HourlyThermals> {
    val dayPoints = pointsOfDay(dayIndex)
    val daytimePoints = dayPoints.daytime()
    val pointsByHour = dayPoints.associateBy(HourlyPoint::hour)
    val terrain = thermalTerrain()
    val dayMaxTriggerExcessC = dayPoints
        .mapNotNull { estimateThermalHeatingEstimate(surfaceHeatingInput(it, pointsByHour))?.triggerExcessC }
        .maxOrNull()
    return daytimePoints.map { point ->
        val heatingInput = surfaceHeatingInput(point, pointsByHour)
        val input = thermalInput(point, heatingInput)
            ?.copy(terrain = terrain, dayMaxTriggerExcessC = dayMaxTriggerExcessC)
        HourlyThermals(
            point = point,
            input = input,
            result = input?.let { ThermalForecastEngine.analyze(it) },
            canGroundHeat = heatingInput.isInHeatingWindow(),
        )
    }
}

/** The points of one date; a date in the map always has some. */
internal fun HourlyForecastData.pointsOfDay(dayIndex: Int): List<HourlyPoint> {
    val pointsByDate = pointsByDate()
    val date = pointsByDate.keys.sorted().getOrNull(dayIndex) ?: throw IncompleteForecastDataException()
    return pointsByDate.getValue(date)
}

/** The hours the charts show, 6:00–22:00. */
internal fun List<HourlyPoint>.daytime(): List<HourlyPoint> =
    filter { it.hour in FIRST_FORECAST_HOUR..LAST_FORECAST_HOUR }.ifEmpty { throw IncompleteForecastDataException() }

private fun HourlyForecastData.surfaceHeatingInput(point: HourlyPoint, pointsByHour: Map<Int, HourlyPoint>) =
    SurfaceHeatingInput(
        solarHour = solarHourOfDay(point.hour, longitude, utcOffsetSeconds),
        shortwaveRadiationWm2 = point.shortwaveRadiationWm2?.toFloat(),
        previousShortwaveRadiationWm2 = pointsByHour[point.hour - 1]?.shortwaveRadiationWm2?.toFloat(),
        cloudCoverLowPercent = point.cloudCoverLowPercent?.toFloat(),
        cloudCoverMidPercent = point.cloudCoverMidPercent?.toFloat(),
        cloudCoverHighPercent = point.cloudCoverHighPercent?.toFloat(),
        precipitationMm = point.precipitationMm?.toFloat(),
        isDay = point.isDay?.let { it > IS_DAY_THRESHOLD },
    )

/** The terrain around the place; null when it is unknown, which is not the same to the engine as flat land. */
private fun HourlyForecastData.thermalTerrain(): ThermalTerrain? = terrainHeightsM?.let { heights ->
    if (heights == FLAT_TERRAIN_HEIGHTS) {
        ThermalTerrain(valleyDepthM = 0f, crestHeightM = 0f)
    } else {
        ThermalTerrain.fromHeights(
            pointHeightM = (elevation ?: heights.first()).toFloat(),
            heightsM = heights.map(Double::toFloat),
        )
    }
}

/** The input of one hour without what is the same for the whole day. */
private fun HourlyForecastData.thermalInput(
    point: HourlyPoint,
    heatingInput: SurfaceHeatingInput,
): ThermalForecastInput? {
    val surfaceTemperatureC = point.temperature2mC?.toFloat()
    val surfaceDewPointC = point.dewPoint2mC?.toFloat()
    val levels = point.pressureLevels.filter { it.geopotentialHeightM != null }
    if (surfaceTemperatureC == null || surfaceDewPointC == null || levels.isEmpty()) return null

    // Surface pressure: prefer model value, fall back to ISA estimate
    val surfacePressureHpa = point.surfacePressureHpa?.toFloat() ?: estimateSurfacePressure(elevation ?: 0.0)
    val elevationKm = (elevation ?: 0.0).toFloat() / 1000f
    // The model pressure levels plus an explicit local surface anchor, which goes first at equal pressure.
    val surface = ProfileLevel(
        pressureHpa = surfacePressureHpa,
        temperatureC = surfaceTemperatureC,
        dewPointC = surfaceDewPointC,
        heightKm = elevationKm,
        windSpeedKmh = point.windSpeed10mKmh?.toFloat(),
        isSynthetic = false,
    )
    val profile = listOf(surface) + levels.map { level ->
        ProfileLevel(
            pressureHpa = level.pressureHpa.toFloat(),
            temperatureC = level.temperatureC.toFloat(),
            dewPointC = level.dewPointC?.toFloat(),
            heightKm = (level.geopotentialHeightM!! / 1000.0).toFloat(),
            windSpeedKmh = level.windSpeedKmh?.toFloat(),
            isSynthetic = level.isSynthetic,
        )
    }
    return ThermalForecastInput(
        profile = profile.sortedByDescending { it.pressureHpa },
        surfaceTemperatureC = surfaceTemperatureC,
        surfaceDewPointC = surfaceDewPointC,
        surfacePressureHpa = surfacePressureHpa,
        elevationKm = elevationKm,
        heatingInput = heatingInput,
        modelCapeJKg = point.capeJKg?.toFloat(),
        modelCinJKg = point.convectiveInhibitionJKg?.toFloat(),
        liftedIndexC = point.liftedIndexC?.toFloat(),
        boundaryLayerHeightM = point.boundaryLayerHeightM?.toFloat(),
    )
}

private const val MIN_THERMAL_STRENGTH_MPS = 0.2f
private const val IS_DAY_THRESHOLD = 0.5
