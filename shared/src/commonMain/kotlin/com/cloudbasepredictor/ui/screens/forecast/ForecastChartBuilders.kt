@file:Suppress("CyclomaticComplexMethod", "LongMethod", "MagicNumber", "ReturnCount")

package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.data.terrain.FLAT_TERRAIN_HEIGHTS
import com.cloudbasepredictor.domain.forecast.CclHourlyInput
import com.cloudbasepredictor.domain.forecast.CclHourlyResult
import com.cloudbasepredictor.domain.forecast.CclPressureLevel
import com.cloudbasepredictor.domain.forecast.ProfileLevel
import com.cloudbasepredictor.domain.forecast.SurfaceHeatingInput
import com.cloudbasepredictor.domain.forecast.ThermalForecastEngine
import com.cloudbasepredictor.domain.forecast.ThermalForecastInput
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import com.cloudbasepredictor.domain.forecast.analyzeCclHourly
import com.cloudbasepredictor.domain.forecast.estimateSurfaceHeating
import com.cloudbasepredictor.domain.forecast.estimateSurfacePressure
import com.cloudbasepredictor.domain.forecast.estimateThermalHeatingEstimate
import com.cloudbasepredictor.domain.forecast.primaryCclResult
import com.cloudbasepredictor.domain.forecast.solarHourOfDay
import com.cloudbasepredictor.util.toFixedDecimalString

/**
 * Builds chart UI models from real [HourlyForecastData] returned by the backend.
 * Throws [IncompleteForecastDataException] when the hourly data the chart needs is missing.
 */

private const val THERMIC_MIN_DISPLAY_STRENGTH_MPS = 0.2f

/** The points of one date; a date in the map always has some. */
private fun HourlyForecastData.pointsOfDay(dayIndex: Int): List<HourlyPoint> {
    val pointsByDate = pointsByDate()
    val date = pointsByDate.keys.sorted().getOrNull(dayIndex) ?: throw IncompleteForecastDataException()
    return pointsByDate.getValue(date)
}

/** The hours the charts show, 6:00–22:00. */
private fun List<HourlyPoint>.daytime(): List<HourlyPoint> =
    filter { it.hour in 6..22 }.ifEmpty { throw IncompleteForecastDataException() }

// --- Stüve chart from real data ---

fun buildStuveChartFromData(
    hourlyData: HourlyForecastData,
    dayIndex: Int,
    hour: Int,
): StuveForecastChartUiModel {
    val dayPoints = hourlyData.pointsOfDay(dayIndex)

    val hourPoint = dayPoints.firstOrNull { it.hour == hour }
        ?: dayPoints.minBy { kotlin.math.abs(it.hour - hour) }

    val pressureLevels = hourPoint.pressureLevels.sortedByDescending { it.pressureHpa }
    val surfacePressure = hourPoint.surfacePressureHpa?.toFloat()
        ?: estimateSurfacePressure(hourlyData.elevation ?: 0.0)
    val surfaceHeightMeters = hourlyData.elevation?.toFloat()
        ?: pressureToApproxHeightMeters(surfacePressure).toFloat()
    val surfaceTemperatureC = hourPoint.temperature2mC?.toFloat()
        ?: throw IncompleteForecastDataException()
    val surfaceDewPointC = hourPoint.dewPoint2mC?.toFloat()
        ?: throw IncompleteForecastDataException()

    val temperatureProfile = buildList {
        add(
            StuveProfilePoint(
                pressureHpa = surfacePressure,
                temperatureC = surfaceTemperatureC,
                heightMeters = surfaceHeightMeters,
                isRealData = true,
            ),
        )
        pressureLevels
            .filter { it.pressureHpa.toFloat() < surfacePressure }
            .forEach { pl ->
                add(
                    StuveProfilePoint(
                        pressureHpa = pl.pressureHpa.toFloat(),
                        temperatureC = pl.temperatureC.toFloat(),
                        heightMeters = pl.geopotentialHeightM?.toFloat()
                            ?: pressureToApproxHeightMeters(pl.pressureHpa.toFloat()).toFloat(),
                        isRealData = true,
                    ),
                )
            }
    }

    val dewpointProfile = buildList {
        add(
            StuveProfilePoint(
                pressureHpa = surfacePressure,
                temperatureC = surfaceDewPointC,
                heightMeters = surfaceHeightMeters,
                isRealData = true,
            ),
        )
        pressureLevels
            .filter { it.pressureHpa.toFloat() < surfacePressure }
            .forEach { pl ->
                pl.dewPointC?.let { dew ->
                    add(
                        StuveProfilePoint(
                            pressureHpa = pl.pressureHpa.toFloat(),
                            temperatureC = dew.toFloat(),
                            heightMeters = pl.geopotentialHeightM?.toFloat()
                                ?: pressureToApproxHeightMeters(pl.pressureHpa.toFloat()).toFloat(),
                            isRealData = true,
                        ),
                    )
                }
            }
    }

    val profileLevels = buildList {
        add(
            ProfileLevel(
                pressureHpa = surfacePressure,
                temperatureC = surfaceTemperatureC,
                dewPointC = surfaceDewPointC,
                heightKm = surfaceHeightMeters / 1000f,
            ),
        )
        addAll(
            pressureLevels
                .filter { it.pressureHpa.toFloat() < surfacePressure }
                .map { pressureLevel ->
                    ProfileLevel(
                        pressureHpa = pressureLevel.pressureHpa.toFloat(),
                        temperatureC = pressureLevel.temperatureC.toFloat(),
                        dewPointC = pressureLevel.dewPointC?.toFloat(),
                        heightKm = (
                            pressureLevel.geopotentialHeightM?.toFloat()
                                ?: pressureToApproxHeightMeters(pressureLevel.pressureHpa.toFloat()).toFloat()
                            ) / 1000f,
                    )
                },
        )
    }

    val heatingInput = SurfaceHeatingInput(
        solarHour = solarHourOfDay(hourPoint.hour, hourlyData.longitude, hourlyData.utcOffsetSeconds),
        shortwaveRadiationWm2 = hourPoint.shortwaveRadiationWm2?.toFloat(),
        previousShortwaveRadiationWm2 = dayPoints
            .firstOrNull { it.hour == hourPoint.hour - 1 }
            ?.shortwaveRadiationWm2
            ?.toFloat(),
        cloudCoverLowPercent = hourPoint.cloudCoverLowPercent?.toFloat(),
        cloudCoverMidPercent = hourPoint.cloudCoverMidPercent?.toFloat(),
        cloudCoverHighPercent = hourPoint.cloudCoverHighPercent?.toFloat(),
        precipitationMm = hourPoint.precipitationMm?.toFloat(),
        isDay = hourPoint.isDay?.let { it > 0.5 },
    )
    val surfaceHeatingC = estimateSurfaceHeating(heatingInput)
    val cclResults = hourPoint.analyzeCclForForecast(surfaceHeightMeters)
    val primaryCcl = cclResults.primaryCclResult()

    val parcelPath = buildParcelAscentPath(
        pressures = buildRenderableParcelPressures(
            surfacePressureHpa = surfacePressure,
            profilePressures = profileLevels.map { it.pressureHpa },
        ),
        profile = profileLevels,
        surfaceTemperatureC = surfaceTemperatureC,
        surfaceDewPointC = surfaceDewPointC,
        surfacePressureHpa = surfacePressure,
        surfaceHeatingC = surfaceHeatingC,
    )

    val windBarbs = pressureLevels.mapNotNull { pl ->
        val speed = pl.windSpeedKmh ?: return@mapNotNull null
        val dir = pl.windDirectionDeg ?: return@mapNotNull null
        StuveWindBarb(
            pressureHpa = pl.pressureHpa.toFloat(),
            speedKmh = speed.toFloat(),
            directionDeg = dir.toFloat(),
        )
    }

    return StuveForecastChartUiModel(
        pressureLevels = STUVE_PRESSURE_LEVELS,
        temperatureProfile = temperatureProfile,
        dewpointProfile = dewpointProfile,
        parcelAscentPath = parcelPath,
        windBarbs = windBarbs,
        cclPressureHpa = primaryCcl?.cclPressureHpa,
        tconC = primaryCcl?.convectiveTemperatureC,
        cclResults = cclResults,
        moistureBands = buildMoistureBands(temperatureProfile, dewpointProfile),
        selectedHour = hour,
        surfacePressureHpa = surfacePressure,
    )
}

// --- Thermic chart from real data ---

private fun HourlyPoint.surfaceHeatingInput(
    hourlyData: HourlyForecastData,
    dayPointsByHour: Map<Int, HourlyPoint>,
) = SurfaceHeatingInput(
    solarHour = solarHourOfDay(hour, hourlyData.longitude, hourlyData.utcOffsetSeconds),
    shortwaveRadiationWm2 = shortwaveRadiationWm2?.toFloat(),
    previousShortwaveRadiationWm2 = dayPointsByHour[hour - 1]?.shortwaveRadiationWm2?.toFloat(),
    cloudCoverLowPercent = cloudCoverLowPercent?.toFloat(),
    cloudCoverMidPercent = cloudCoverMidPercent?.toFloat(),
    cloudCoverHighPercent = cloudCoverHighPercent?.toFloat(),
    precipitationMm = precipitationMm?.toFloat(),
    isDay = isDay?.let { it > 0.5 },
)

/** An hour that the forecast does not mark counts as day. */
internal val HourlyPoint.isDaylight: Boolean get() = isDay?.let { it > 0.5 } != false

/** False when the heating of the ground, which daylight thermals depend on, would be a guess. */
private val HourlyPoint.isHeatingKnown: Boolean get() = shortwaveRadiationWm2 != null || !isDaylight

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

fun buildThermicChartFromData(
    hourlyData: HourlyForecastData,
    dayIndex: Int,
): ThermicForecastChartUiModel {
    val dayPoints = hourlyData.pointsOfDay(dayIndex)

    val daytimePoints = dayPoints.daytime()

    val timeSlots = daytimePoints.map { it.hour * 60 }

    val elevation = hourlyData.elevation ?: 0.0
    val elevationKm = elevation.toFloat() / 1000f

    val cells = mutableListOf<ThermicForecastCellUiModel>()
    val cloudMarkers = mutableListOf<ThermicForecastCloudMarkerUiModel>()
    val diagnostics = mutableListOf<ThermicSlotDiagnostics>()
    val pressureLevelAltitudesKm = mutableSetOf<Float>()
    val dayPointsByHour = dayPoints.associateBy { it.hour }

    val terrain = hourlyData.thermalTerrain()
    val dayMaxTriggerExcessC = dayPoints.filter { it.isHeatingKnown }.maxOfOrNull { hp ->
        estimateThermalHeatingEstimate(hp.surfaceHeatingInput(hourlyData, dayPointsByHour)).triggerExcessC
    }

    daytimePoints.filter { it.isHeatingKnown }.forEach { hp ->
        val startMinute = hp.hour * 60
        val surfaceTemp = hp.temperature2mC?.toFloat() ?: return@forEach
        val surfaceDew = hp.dewPoint2mC?.toFloat() ?: return@forEach

        // Surface pressure: prefer model value, fall back to ISA estimate
        val surfacePressure = hp.surfacePressureHpa?.toFloat()
            ?: estimateSurfacePressure(elevation)

        // Build the thermic profile from model pressure levels plus an explicit local surface anchor.
        val pressureProfile = hp.pressureLevels
            .filter { it.geopotentialHeightM != null }
            .map { pl ->
                ProfileLevel(
                    pressureHpa = pl.pressureHpa.toFloat(),
                    temperatureC = pl.temperatureC.toFloat(),
                    dewPointC = pl.dewPointC?.toFloat(),
                    heightKm = (pl.geopotentialHeightM!! / 1000.0).toFloat(),
                    relativeHumidityPercent = pl.relativeHumidityPercent?.toFloat(),
                    cloudCoverPercent = pl.cloudCoverPercent?.toFloat(),
                    windSpeedKmh = pl.windSpeedKmh?.toFloat(),
                    isSynthetic = pl.isSynthetic,
                )
            }
            .sortedByDescending { it.pressureHpa }

        val profile = buildList {
            add(
                ProfileLevel(
                    pressureHpa = surfacePressure,
                    temperatureC = surfaceTemp,
                    dewPointC = surfaceDew,
                    heightKm = elevationKm,
                    windSpeedKmh = hp.windSpeed10mKmh?.toFloat(),
                    isSynthetic = false,
                ),
            )
            addAll(pressureProfile)
        }.sortedByDescending { it.pressureHpa }

        if (profile.size < 2) return@forEach
        pressureProfile
            .filter { it.heightKm >= elevationKm - 0.01f && !it.isSynthetic }
            .forEach { pressureLevelAltitudesKm += it.heightKm }

        val forecast = ThermalForecastEngine.analyze(
            ThermalForecastInput(
                profile = profile,
                surfaceTemperatureC = surfaceTemp,
                surfaceDewPointC = surfaceDew,
                surfacePressureHpa = surfacePressure,
                elevationKm = elevationKm,
                heatingInput = hp.surfaceHeatingInput(hourlyData, dayPointsByHour),
                modelCapeJKg = hp.capeJKg?.toFloat(),
                modelCinJKg = hp.convectiveInhibitionJKg?.toFloat(),
                liftedIndexC = hp.liftedIndexC?.toFloat(),
                boundaryLayerHeightM = hp.boundaryLayerHeightM?.toFloat(),
                terrain = terrain,
                dayMaxTriggerExcessC = dayMaxTriggerExcessC,
            ),
        ) ?: return@forEach

        forecast.layers.forEach { layer ->
            val confidence = if (forecast.confidence.ordinal >= layer.confidence.ordinal) {
                forecast.confidence
            } else {
                layer.confidence
            }
            cells += ThermicForecastCellUiModel(
                startMinuteOfDayLocal = startMinute,
                startAltitudeKm = layer.startAltitudeKm,
                endAltitudeKm = layer.endAltitudeKm,
                strengthMps = layer.updraftNominalMps,
                updraftLowMps = layer.updraftLowMps,
                updraftNominalMps = layer.updraftNominalMps,
                updraftHighMps = layer.updraftHighMps,
                confidence = confidence,
                visualDepthM = layer.visualDepthM,
                effectiveDepthM = layer.effectiveDepthM,
                pressureBottomHpa = layer.pressureBottomHpa,
                pressureTopHpa = layer.pressureTopHpa,
                sourceQuality = layer.sourceQuality,
                warnings = layer.warnings,
            )
        }

        diagnostics += ThermicSlotDiagnostics(
            startMinuteOfDayLocal = startMinute,
            topLowKm = forecast.topLowKm,
            topNominalKm = forecast.topNominalKm,
            topHighKm = forecast.topHighKm,
            updraftLowMps = forecast.updraftLowMps,
            updraftNominalMps = forecast.updraftNominalMps,
            updraftHighMps = forecast.updraftHighMps,
            confidence = forecast.confidence,
            limitingReason = forecast.limitingReason,
            topLowerPressureHpa = forecast.lowerSourceLevel?.pressureHpa,
            topUpperPressureHpa = forecast.upperSourceLevel?.pressureHpa,
            cloudBaseKm = forecast.cloudBaseKm,
            moistEquilibriumTopKm = forecast.moistEquilibriumTopKm,
            cumulusPossibleKm = forecast.cumulusPossibleKm,
            modelCapeJKg = forecast.modelCapeJKg,
            modelCinJKg = forecast.modelCinJKg,
            normalizedCinJKg = forecast.normalizedCinJKg,
            liftedIndexC = forecast.liftedIndexC,
            boundaryLayerHeightM = forecast.boundaryLayerHeightM,
            triggerExcessC = forecast.triggerExcessC,
            dryTopExcessC = forecast.dryTopExcessC,
            effectiveRadiationWm2 = forecast.effectiveRadiationWm2,
            surfaceTemperatureC = forecast.surfaceTemperatureC,
            surfacePressureHpa = forecast.surfacePressureHpa,
            elevationKm = forecast.elevationKm,
            parcelStartTemperatureC = forecast.parcelStartTemperatureC,
            dryTopAglM = forecast.dryTopAglM,
            computedCinJKg = forecast.computedCinJKg,
            lclKm = forecast.lclKm,
            cclKm = forecast.cclKm,
            cloudBaseStatus = forecast.cloudBaseStatus,
            warnings = forecast.warnings,
            usedPressureLevels = forecast.usedPressureLevels,
        )
    }

    // Drop negligible thermals (rounding artefacts)
    cells.removeAll { it.strengthMps < THERMIC_MIN_DISPLAY_STRENGTH_MPS }

    // Every hour that could be calculated has diagnostics, also one without thermals.
    val missingTimeSlots = timeSlots - diagnostics.map { it.startMinuteOfDayLocal }.toSet()

    return ThermicForecastChartUiModel(
        timeSlots = timeSlots,
        cells = cells,
        cloudMarkers = cloudMarkers,
        slotDiagnostics = diagnostics,
        pressureLevelAltitudesKm = pressureLevelAltitudesKm.toList().sorted(),
        missingTimeSlots = missingTimeSlots,
        missingDaylightSlots = missingTimeSlots.filter { dayPointsByHour[it / 60]?.isDaylight != false },
    )
}

// --- Wind chart from real data ---

fun buildWindChartFromData(
    hourlyData: HourlyForecastData,
    dayIndex: Int,
    maxAltitudeKm: Float,
): WindForecastChartUiModel {
    val daytimePoints = hourlyData.pointsOfDay(dayIndex).daytime()

    val elevation = hourlyData.elevation ?: 0.0
    val elevationKm = elevation.toFloat() / 1000f
    val hours = daytimePoints.map { it.hour }

    // Collect direct model levels only. Missing pressure levels may have been synthesized by the
    // response converter for thermodynamic calculations; the wind chart instead interpolates from
    // real model samples so its right-edge markers retain an unambiguous meaning.
    val altitudeSet = mutableSetOf<Float>()
    val cellList = mutableListOf<WindForecastCellUiModel>()
    val pressureSamples = mutableListOf<WindPressureSample>()
    val hoursWithSurfaceWind = mutableSetOf<Int>()
    val hoursWithWindAloft = mutableSetOf<Int>()

    daytimePoints.forEach { hp ->
        // Surface wind
        val surfWindSpeed = hp.windSpeed10mKmh
        val surfWindDir = hp.windDirection10mDeg
        if (surfWindSpeed != null && surfWindDir != null) {
            val surfAlt = elevationKm + 0.01f // ~10m above terrain, ASL
            altitudeSet.add(surfAlt)
            hoursWithSurfaceWind += hp.hour
            cellList += WindForecastCellUiModel(
                hour = hp.hour,
                altitudeKm = surfAlt,
                speedKmh = surfWindSpeed.toFloat(),
                directionDeg = surfWindDir.toFloat(),
            )
        }

        hp.pressureLevels.forEach pressureLevel@{ pl ->
            if (pl.isSynthetic) return@pressureLevel
            val rawHeightAsl = (pl.geopotentialHeightM ?: return@pressureLevel).toFloat() / 1000f
            val speed = pl.windSpeedKmh ?: return@pressureLevel
            val dir = pl.windDirectionDeg ?: return@pressureLevel
            pressureSamples += WindPressureSample(
                hour = hp.hour,
                pressureHpa = pl.pressureHpa,
                heightAslKm = rawHeightAsl,
                speedKmh = speed.toFloat(),
                directionDeg = dir.toFloat(),
            )
        }
    }

    val representativeAltitudeByPressure = pressureSamples
        .groupBy { it.pressureHpa }
        .mapValues { (_, samples) ->
            // Use one altitude per pressure level for the whole day. Open-Meteo geopotential
            // heights vary slightly by hour; using those raw per-hour heights as cell keys
            // creates sparse rows and leaves unpainted holes in the wind chart.
            val averageHeightKm = samples.map { it.heightAslKm }.average().toFloat()
            kotlin.math.round(averageHeightKm * 20f) / 20f
        }

    val visibleAltitudes = elevationKm..(elevationKm + maxAltitudeKm)
    pressureSamples.groupBy { it.hour }.forEach { (hour, samples) ->
        val hourlyCells = samples.map { sample ->
            WindForecastCellUiModel(
                hour = sample.hour,
                altitudeKm = representativeAltitudeByPressure.getValue(sample.pressureHpa),
                speedKmh = sample.speedKmh,
                directionDeg = sample.directionDeg,
            )
        }.sortedBy { it.altitudeKm }

        val cellsInView = hourlyCells.filter { it.altitudeKm in visibleAltitudes }
        cellsInView.forEach { altitudeSet.add(it.altitudeKm) }
        cellList += cellsInView
        if (hourlyCells.any { it.altitudeKm >= elevationKm }) hoursWithWindAloft += hour

        // Keep the closest real sample above the ceiling to interpolate up to it from a sample in
        // view of the same hour. Levels below the terrain are model extrapolation and are never used.
        if (cellsInView.isNotEmpty() || hour in hoursWithSurfaceWind) {
            hourlyCells.firstOrNull { it.altitudeKm > visibleAltitudes.endInclusive }?.let(cellList::add)
        }
    }

    // Freezing level (0 °C isotherm) — from API, ASL
    val freezingLevelMarkers = daytimePoints.mapNotNull { hp ->
        val flAsl = hp.freezingLevelHeightM ?: return@mapNotNull null
        val flAslKm = (flAsl / 1000.0).toFloat()
        if (flAslKm < elevationKm) return@mapNotNull null
        WindLevelMarker(hour = hp.hour, altitudeKm = flAslKm)
    }

    val cclResultsByHour = daytimePoints.associate { hp ->
        hp.hour to hp.analyzeCclForForecast(elevation.toFloat())
    }
    val cclMarkers = daytimePoints.mapNotNull { hp ->
        val primaryCcl = cclResultsByHour[hp.hour].orEmpty().primaryCclResult()
            ?: return@mapNotNull null
        val cclMslM = primaryCcl.cclHeightMslM ?: return@mapNotNull null
        if (!primaryCcl.reachable) return@mapNotNull null
        val cclMslKm = cclMslM / 1000f
        if (cclMslKm < elevationKm) return@mapNotNull null
        WindLevelMarker(hour = hp.hour, altitudeKm = cclMslKm)
    }

    // Compute altitude bands: each data level extends halfway to its neighbors
    val sortedAlts = altitudeSet.toList().sorted()
    val altitudeBands = sortedAlts.mapIndexed { idx, alt ->
        val lowerDist = if (idx > 0) (alt - sortedAlts[idx - 1]) / 2f else 0.2f
        val upperDist = if (idx < sortedAlts.lastIndex) (sortedAlts[idx + 1] - alt) / 2f else 0.2f
        WindAltitudeBand(
            centerKm = alt,
            bottomKm = alt - lowerDist,
            topKm = alt + upperDist,
        )
    }

    return WindForecastChartUiModel(
        hours = hours,
        altitudeBandsKm = sortedAlts,
        altitudeBands = altitudeBands,
        modelLevelAltitudesKm = sortedAlts,
        cells = cellList,
        freezingLevelKm = freezingLevelMarkers,
        cclKm = cclMarkers,
        cclResults = cclResultsByHour.values.flatten(),
        surfaceWind = daytimePoints.map { hp ->
            WindSurfaceSample(
                hour = hp.hour,
                speedKmh = hp.windSpeed10mKmh?.toFloat(),
                directionDeg = hp.windDirection10mDeg?.toFloat(),
                gustKmh = hp.windGusts10mKmh?.toFloat(),
            )
        },
        missingHours = hours - hoursWithWindAloft,
    )
}

private data class WindPressureSample(
    val hour: Int,
    val pressureHpa: Int,
    val heightAslKm: Float,
    val speedKmh: Float,
    val directionDeg: Float,
)

private fun HourlyPoint.analyzeCclForForecast(
    elevationM: Float,
): List<CclHourlyResult> {
    val surfaceTemperatureC = temperature2mC?.toFloat() ?: return emptyList()
    val surfaceDewPointC = dewPoint2mC?.toFloat() ?: return emptyList()
    val surfacePressureHpa = surfacePressureHpa?.toFloat()
        ?: estimateSurfacePressure(elevationM.toDouble())

    return analyzeCclHourly(
        CclHourlyInput(
            time = "${date}T${hour.toDouble().toFixedDecimalString(0).padStart(2, '0')}:00",
            surfaceTemperatureC = surfaceTemperatureC,
            surfaceDewPointC = surfaceDewPointC,
            surfacePressureHpa = surfacePressureHpa,
            surfaceElevationM = elevationM,
            pressureLevels = pressureLevels.map { level ->
                CclPressureLevel(
                    pressureHpa = level.pressureHpa.toFloat(),
                    temperatureC = level.temperatureC.toFloat(),
                    dewPointC = level.dewPointC?.toFloat(),
                    heightMslM = level.geopotentialHeightM?.toFloat(),
                    isSynthetic = level.isSynthetic,
                )
            },
            takeoffElevationM = null,
        ),
    )
}

// --- Cloud chart from real data ---

fun buildCloudChartFromData(
    hourlyData: HourlyForecastData,
    dayIndex: Int,
): CloudForecastChartUiModel {
    val daytimePoints = hourlyData.pointsOfDay(dayIndex).daytime()

    val hours = daytimePoints.map { it.hour }

    val layers = daytimePoints.map { hp ->
        CloudLayerUiModel(
            hour = hp.hour,
            lowCloudPercent = hp.cloudCoverLowPercent?.toFloat(),
            midCloudPercent = hp.cloudCoverMidPercent?.toFloat(),
            highCloudPercent = hp.cloudCoverHighPercent?.toFloat(),
        )
    }

    val precipitation = daytimePoints.map { hp ->
        CloudPrecipitationUiModel(
            hour = hp.hour,
            probabilityPercent = hp.precipitationProbabilityPercent?.toFloat(),
            amountMm = hp.precipitationMm?.toFloat(),
        )
    }

    val radiation = daytimePoints.map { hp ->
        CloudRadiationUiModel(
            hour = hp.hour,
            radiationWm2 = hp.shortwaveRadiationWm2?.toFloat(),
        )
    }

    val sunshine = daytimePoints.map { hp ->
        CloudSunshineUiModel(
            hour = hp.hour,
            durationS = hp.sunshineDurationS?.toFloat(),
        )
    }

    return CloudForecastChartUiModel(
        hours = hours,
        layers = layers,
        precipitation = precipitation,
        radiation = radiation,
        sunshine = sunshine,
    )
}
