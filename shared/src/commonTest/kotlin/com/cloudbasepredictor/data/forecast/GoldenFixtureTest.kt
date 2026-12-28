package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.domain.forecast.ThermalForecastEngine
import com.cloudbasepredictor.domain.forecast.ThermalForecastResult
import com.cloudbasepredictor.domain.forecast.ThermalTerrain
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Golden regression test locking the engine bit-exactly on every test target.
 *
 * The fixture (embedded as [goldenFixtureJson], canonical copy in
 * `src/commonTest/resources/brauneck_icon_seamless.json`) is exported by the
 * app-side `EngineFixtureExportTest`: it contains the converted
 * `HourlyForecastData` for a real Open-Meteo response plus the
 * [ThermalForecastEngine.analyze] output for every daytime hour, serialized
 * with full double precision.
 *
 * This test drives the engine from the fixture's converted data through
 * [thermalsOfDay], as the apps do, and asserts every output field at
 * **tolerance 0** (exact data-class equality of the widened doubles). Wasm
 * `f32` arithmetic is spec-deterministic, so the wasmJs run must match the
 * JVM run bit for bit; a mismatch on any target means the engine's float
 * semantics diverged.
 */
class GoldenFixtureTest {

    private val fixture: GoldenFixture by lazy {
        fixtureJsonFormat.decodeFromString(goldenFixtureJson)
    }

    @Test
    fun engineReproducesEveryThermalForecastEntryExactly() {
        val actual = runPipeline()
        val expected = fixture.thermalForecasts

        assertTrue(expected.isNotEmpty(), "Fixture must contain thermal forecast entries")
        assertEquals(
            expected.map { "${it.date}@${it.hour}" },
            actual.map { "${it.date}@${it.hour}" },
            "Engine must produce the same daytime hours as the fixture",
        )
        expected.zip(actual).forEachIndexed { index, (expectedEntry, actualEntry) ->
            assertEquals(
                expectedEntry.result,
                actualEntry.result,
                "thermal[$index ${expectedEntry.date}@${expectedEntry.hour}] must match at tolerance 0",
            )
        }
    }

    /**
     * J1: the mark "cumulus possible" changes nothing else. Base, cells, top and hours of every hour of the fixture,
     * also with the terrain of a flat place, a valley floor and a crest, are identical with and without the mark.
     */
    @Test
    fun j1CumulusPossibleMarkLeavesBaseCellsTopAndHoursAsTheyAre() {
        val terrains = listOf(
            null,
            ThermalTerrain(valleyDepthM = 0f, crestHeightM = 0f),
            ThermalTerrain(valleyDepthM = 1200f, crestHeightM = -700f),
            ThermalTerrain(valleyDepthM = 0f, crestHeightM = 700f),
        )
        var markedHours = 0
        terrains.forEach { terrain ->
            daytimeHours().forEach { hour ->
                val placeInput = hour.input?.copy(terrain = terrain) ?: return@forEach
                val withMark = ThermalForecastEngine.analyze(placeInput)
                val withoutMark = ThermalForecastEngine.analyzeWithoutCumulusMark(placeInput)
                val label = "${hour.point.date}@${hour.point.hour} terrain=$terrain"

                assertEquals(withoutMark, withMark?.copy(cumulusPossibleKm = null), label)
                val markKm = withMark?.cumulusPossibleKm ?: return@forEach
                markedHours++
                assertNull(withMark.cloudBaseKm, "$label: a drawn base and the mark exclude each other")
                assertTrue(withMark.layers.isNotEmpty(), "$label: the mark needs thermals")
                assertTrue(markKm >= withMark.elevationKm, "$label: the mark is not below the place")
            }
        }
        assertTrue(markedHours > 0, "The fixture must mark some hours, or J1 proves nothing")
    }

    private fun runPipeline(): List<ThermalForecastEntry> = daytimeHours().mapNotNull { hour ->
        hour.result?.let { ThermalForecastEntry(hour.point.date, hour.point.hour, it.toDto()) }
    }

    private fun daytimeHours(): List<HourlyThermals> {
        val data = fixture.hourlyForecastData
        return data.pointsByDate().keys.indices.flatMap(data::thermalsOfDay)
    }
}

private val fixtureJsonFormat = Json { ignoreUnknownKeys = true }

@Serializable
private data class GoldenFixture(
    val inputAsset: String,
    val hourlyForecastData: HourlyForecastData,
    val thermalForecasts: List<ThermalForecastEntry>,
)

// ── Output DTOs: identical shape to the app-side exporter so the JSON
// round-trips into exact data-class equality ──

@Serializable
private data class ThermalForecastEntry(
    val date: String,
    val hour: Int,
    val result: ThermalForecastResultDto,
)

@Serializable
private data class SourceLevelDto(
    val pressureHpa: Double,
    val altitudeKm: Double,
    val isSynthetic: Boolean,
)

@Serializable
private data class LayerDto(
    val startAltitudeKm: Double,
    val endAltitudeKm: Double,
    val updraftLowMps: Double,
    val updraftNominalMps: Double,
    val updraftHighMps: Double,
    val confidence: String,
    val visualDepthM: Double,
    val effectiveDepthM: Double,
    val pressureBottomHpa: Double?,
    val pressureTopHpa: Double?,
    val sourceQuality: String,
    val warnings: List<String>,
)

@Serializable
private data class ThermalForecastResultDto(
    val topLowKm: Double,
    val topNominalKm: Double,
    val topHighKm: Double,
    val updraftLowMps: Double,
    val updraftNominalMps: Double,
    val updraftHighMps: Double,
    val confidence: String,
    val limitingReason: String,
    val lowerSourceLevel: SourceLevelDto?,
    val upperSourceLevel: SourceLevelDto?,
    val lclKm: Double,
    val cclKm: Double?,
    val cloudBaseKm: Double?,
    val moistEquilibriumTopKm: Double?,
    val thermalEnergyJKg: Double,
    val modelCapeJKg: Double?,
    val modelCinJKg: Double?,
    val normalizedCinJKg: Double?,
    val liftedIndexC: Double?,
    val boundaryLayerHeightM: Double?,
    val triggerExcessC: Double,
    val dryTopExcessC: Double,
    val effectiveRadiationWm2: Double?,
    val surfaceTemperatureC: Double,
    val surfacePressureHpa: Double,
    val elevationKm: Double,
    val parcelStartTemperatureC: Double,
    val dryTopAglM: Double,
    val computedCinJKg: Double,
    val cloudBaseStatus: String,
    val warnings: List<String>,
    val usedPressureLevels: List<SourceLevelDto>,
    val layers: List<LayerDto>,
    val pressureLevelAltitudesKm: List<Double>,
)

private fun ThermalForecastResult.toDto(): ThermalForecastResultDto = ThermalForecastResultDto(
    topLowKm = topLowKm.toDouble(),
    topNominalKm = topNominalKm.toDouble(),
    topHighKm = topHighKm.toDouble(),
    updraftLowMps = updraftLowMps.toDouble(),
    updraftNominalMps = updraftNominalMps.toDouble(),
    updraftHighMps = updraftHighMps.toDouble(),
    confidence = confidence.name,
    limitingReason = limitingReason.name,
    lowerSourceLevel = lowerSourceLevel?.let {
        SourceLevelDto(it.pressureHpa.toDouble(), it.altitudeKm.toDouble(), it.isSynthetic)
    },
    upperSourceLevel = upperSourceLevel?.let {
        SourceLevelDto(it.pressureHpa.toDouble(), it.altitudeKm.toDouble(), it.isSynthetic)
    },
    lclKm = lclKm.toDouble(),
    cclKm = cclKm?.toDouble(),
    cloudBaseKm = cloudBaseKm?.toDouble(),
    moistEquilibriumTopKm = moistEquilibriumTopKm?.toDouble(),
    thermalEnergyJKg = thermalEnergyJKg.toDouble(),
    modelCapeJKg = modelCapeJKg?.toDouble(),
    modelCinJKg = modelCinJKg?.toDouble(),
    normalizedCinJKg = normalizedCinJKg?.toDouble(),
    liftedIndexC = liftedIndexC?.toDouble(),
    boundaryLayerHeightM = boundaryLayerHeightM?.toDouble(),
    triggerExcessC = triggerExcessC.toDouble(),
    dryTopExcessC = dryTopExcessC.toDouble(),
    effectiveRadiationWm2 = effectiveRadiationWm2?.toDouble(),
    surfaceTemperatureC = surfaceTemperatureC.toDouble(),
    surfacePressureHpa = surfacePressureHpa.toDouble(),
    elevationKm = elevationKm.toDouble(),
    parcelStartTemperatureC = parcelStartTemperatureC.toDouble(),
    dryTopAglM = dryTopAglM.toDouble(),
    computedCinJKg = computedCinJKg.toDouble(),
    cloudBaseStatus = cloudBaseStatus.name,
    warnings = warnings.map { it.name },
    usedPressureLevels = usedPressureLevels.map {
        SourceLevelDto(it.pressureHpa.toDouble(), it.altitudeKm.toDouble(), it.isSynthetic)
    },
    layers = layers.map { layer ->
        LayerDto(
            startAltitudeKm = layer.startAltitudeKm.toDouble(),
            endAltitudeKm = layer.endAltitudeKm.toDouble(),
            updraftLowMps = layer.updraftLowMps.toDouble(),
            updraftNominalMps = layer.updraftNominalMps.toDouble(),
            updraftHighMps = layer.updraftHighMps.toDouble(),
            confidence = layer.confidence.name,
            visualDepthM = layer.visualDepthM.toDouble(),
            effectiveDepthM = layer.effectiveDepthM.toDouble(),
            pressureBottomHpa = layer.pressureBottomHpa?.toDouble(),
            pressureTopHpa = layer.pressureTopHpa?.toDouble(),
            sourceQuality = layer.sourceQuality.name,
            warnings = layer.warnings.map { it.name },
        )
    },
    pressureLevelAltitudesKm = pressureLevelAltitudesKm.map { it.toDouble() },
)
