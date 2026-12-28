package com.cloudbasepredictor.webfixtures

import com.cloudbasepredictor.data.forecast.thermalsOfDay
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.domain.forecast.ThermalForecastEngine
import com.cloudbasepredictor.domain.forecast.ThermalForecastResult
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Exports the golden fixture that locks the Kotlin forecast pipeline (the
 * conversion plus the engine). The canonical copy lives in
 * `shared/src/commonTest/resources/` and backs the `:shared` golden test on
 * every target.
 *
 * The exported JSON contains:
 * - the converted [HourlyForecastData] (including synthesized pressure levels), and
 * - the [ThermalForecastEngine] output for every daytime hour.
 *
 * All numeric values are widened to `Double` and serialized with full precision
 * so the float32 engine outputs can be matched exactly.
 *
 * The test also asserts the committed fixture is up to date, doubling as a
 * regression guard: if the engine changes, this test fails until the fixture is
 * regenerated. To regenerate after an intentional change, delete the fixture
 * file or run with `-DupdateEngineFixtures=true`.
 */
class EngineFixtureExportTest {

    private val readerJson = Json { ignoreUnknownKeys = true }

    private val writerJson = Json {
        prettyPrint = true
        prettyPrintIndent = "  "
        encodeDefaults = true
    }

    @Test
    fun exportBrauneckFixtureAndAssertUpToDate() {
        val assetName = "brauneck_icon_seamless_20260418.json"
        val assetFile = resolveAssetFile(assetName)
        val response = readerJson.decodeFromString<OpenMeteoHourlyForecastResponse>(assetFile.readText())
        val hourlyData = response.toHourlyForecastData()

        val fixture = EngineFixture(
            inputAsset = assetName,
            hourlyForecastData = hourlyData,
            thermalForecasts = buildThermalForecasts(hourlyData),
        )

        assertTrue(
            "Expected at least one thermal forecast entry from the fixture",
            fixture.thermalForecasts.isNotEmpty(),
        )

        val actualJson = writerJson.encodeToString(fixture)
        val outFile = resolveFixtureOutputFile()
        val forceUpdate = System.getProperty("updateEngineFixtures")?.toBoolean() == true
        if (forceUpdate || !outFile.exists()) {
            outFile.parentFile?.mkdirs()
            outFile.writeText(actualJson + "\n")
        }

        val expected = outFile.readText()
        assertEquals(
            "Engine golden fixture is out of date. Delete ${outFile.path} or run with " +
                "-DupdateEngineFixtures=true to regenerate, then rerun the :shared golden test.",
            expected.trim(),
            actualJson.trim(),
        )
    }

    private fun buildThermalForecasts(hourlyData: HourlyForecastData): List<ThermalForecastEntry> =
        hourlyData.pointsByDate().keys.indices.flatMap(hourlyData::thermalsOfDay).mapNotNull { hour ->
            hour.result?.let { ThermalForecastEntry(hour.point.date, hour.point.hour, it.toDto()) }
        }

    private fun resolveAssetFile(assetName: String): File {
        val candidates = listOf(
            File("src/fixtures/simulated/$assetName"),
            File("app/src/fixtures/simulated/$assetName"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate the recorded fixture $assetName from ${File(".").absolutePath}")
    }

    /** The commonTest resource of :shared is the canonical output. */
    private fun resolveFixtureOutputFile(): File {
        val repoRoot = generateSequence(File(".").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "shared/src/commonTest").exists() }
            ?: error("Could not locate the shared/ module from ${File(".").absolutePath}")
        return File(repoRoot, "shared/src/commonTest/resources/brauneck_icon_seamless.json")
    }
}

// ── Mapping engine outputs to full-precision Double DTOs ──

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

@Serializable
private data class EngineFixture(
    val inputAsset: String,
    val hourlyForecastData: HourlyForecastData,
    val thermalForecasts: List<ThermalForecastEntry>,
)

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
