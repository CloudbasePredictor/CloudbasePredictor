package com.cloudbasepredictor.domain.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Independent published/analytic references; provenance and tolerances are in docs/forecast-calculation-references.md.
 */
class AtmosphericReferenceTest {
    @Test
    fun dryAdiabat_matchesPublishedMetPyExample() {
        val cases = listOf(1000f to 15f, 925f to 8.652495f, 850f to 1.925938f, 700f to -12.917867f)
        cases.forEach { (pressureHpa, expectedTemperatureC) ->
            assertEquals(expectedTemperatureC, dryAdiabatTempC(288.15f, pressureHpa), 0.03f, "$pressureHpa hPa")
        }
    }

    @Test
    fun potentialTemperature_matchesPublishedReferenceAndReferencePressureIdentity() {
        assertEquals(290.972015f, potentialTemperatureK(-0.15f, 800f), 0.02f)
        assertEquals(293.15f, potentialTemperatureK(20f, 1000f), 0.0001f)
        assertEquals(20f, dryAdiabatTempC(293.15f, 1000f), 0.0001f)
    }

    @Test
    fun vaporPressureAndMixingRatio_matchIndependentLiquidWaterCases() {
        AtmosphericReferenceData.humidity.forEach { case ->
            val label = "${case.dewPointC} C at ${case.pressureHpa} hPa"
            assertEquals(case.vaporPressureHpa, satVaporPressureHpa(case.dewPointC), 0.00002f, label)
            assertEquals(case.mixingRatioGKg, satMixingRatioGKg(case.dewPointC, case.pressureHpa), 0.00002f, label)
            assertEquals(
                case.mixingRatioGKg / 1000f,
                mixingRatioFromDewPointKgKg(case.pressureHpa, case.dewPointC),
                0.00000003f,
                label,
            )
        }
    }

    @Test
    fun dewPointInversion_acceptsIndependentMixingRatiosInBothUnitConventions() {
        AtmosphericReferenceData.humidity.forEach { case ->
            assertEquals(case.dewPointC, mixingRatioTemperatureC(case.mixingRatioGKg, case.pressureHpa), 0.0001f)
            assertEquals(
                case.dewPointC,
                cclMixingRatioTemperatureC(case.mixingRatioGKg / 1000f, case.pressureHpa),
                0.0001f,
            )
        }
    }

    @Test
    fun moistAscent_matchesPublishedMetPyExample() {
        // Pressure, published temperature, tolerance.
        val cases = listOf(
            Triple(850f, 0.99716773f, 0.05f),
            Triple(700f, -8.88545598f, 0.05f),
            Triple(500f, -28.37637988f, 0.15f),
            Triple(300f, -60.11086751f, 0.3f),
        )
        cases.forEach { (pressureHpa, expectedTemperatureC, toleranceC) ->
            assertEquals(
                expectedTemperatureC,
                moistAdiabatTempFromPointC(5f, 925f, pressureHpa),
                toleranceC,
                "$pressureHpa hPa",
            )
        }
        assertEquals(5f, moistAdiabatTempFromPointC(0.99716773f, 850f, 925f), 0.05f, "Descent")
        assertEquals(5f, moistAdiabatTempFromPointC(5f, 925f, 925f))
    }

    @Test
    fun moistAdiabatOfTheChartGrid_matchesIndependentSolutionOfItsEquation() {
        val cases = listOf(1000f to 20f, 850f to 7.512126f, 700f to -7.666025f, 500f to -32.462149f)
        cases.forEach { (pressureHpa, expectedTemperatureC) ->
            assertEquals(expectedTemperatureC, moistAdiabatTempC(293.15f, pressureHpa), 0.002f, "$pressureHpa hPa")
        }
    }

    @Test
    fun relativeHumidity_matchesIndependentVaporPressureRatios() {
        assertEquals(0.525116545f, relativeHumidityFraction(20f, 10f), 0.000001f)
        assertEquals(0.192964046f, relativeHumidityFraction(25f, 0f), 0.000001f)
        assertEquals(1f, relativeHumidityFraction(10f, 12f), "Supersaturation is capped")
    }

    @Test
    fun surfacePressure_matchesStandardAtmosphere() {
        val cases = listOf(0.0 to 1013.25f, 500.0 to 954.605969f, 1500.0 to 845.553532f, 3000.0 to 701.074448f)
        cases.forEach { (elevationM, expectedPressureHpa) ->
            assertEquals(expectedPressureHpa, estimateSurfacePressure(elevationM), 0.001f, "$elevationM m")
        }
    }

    @Test
    fun lcl_matchesIndependentSaturationRootsIncludingMountainLaunch() {
        val cases = listOf(
            LclReference(943f, 33f, 28f, 877.563323f),
            LclReference(1000f, 20f, 10f, 861.725118f),
            LclReference(850f, 15f, 0f, 677.456602f),
        )
        cases.forEach { case ->
            val elevationKm = 1.5f
            // Fine pressure spacing isolates the saturation root from coarse-profile interpolation.
            // Heights are prescribed geometry, not a pressure-to-height reference atmosphere.
            val profile = (0..100).map { index ->
                ProfileLevel(
                    pressureHpa = case.pressureHpa - 2f * index,
                    temperatureC = case.temperatureC - 0.12f * index,
                    dewPointC = case.dewPointC - 0.12f * index,
                    heightKm = elevationKm + 0.02f * index,
                )
            }
            val result = analyzeWithoutHeating(
                profile = profile,
                surfaceTemperatureC = case.temperatureC,
                surfaceDewPointC = case.dewPointC,
                surfacePressureHpa = case.pressureHpa,
                elevationKm = elevationKm,
            )
            assertEquals(0f, result.triggerExcessC)
            // The heights fall linearly with the pressure, so the height proves the LCL pressure too.
            val expectedHeightKm = elevationKm + (case.pressureHpa - case.lclPressureHpa) * 0.01f
            assertEquals(expectedHeightKm, result.lclKm, 0.003f, "Launch: $case")
        }
    }

    @Test
    fun neutralDryColumn_hasNoInhibition() {
        assertEquals(0f, analyzeDryColumn(environmentTemperatureScale = 1f).computedCinJKg, 0.01f)
    }

    @Test
    fun stableDryColumn_matchesNegativeBuoyancyIntegral() {
        // The lowest 100 m start at the launch temperature; above them the buoyancy is constant.
        // CIN is returned as a positive magnitude.
        assertEquals(189.417045f, analyzeDryColumn(environmentTemperatureScale = 1.01f).computedCinJKg, 0.1f)
    }

    private fun analyzeDryColumn(environmentTemperatureScale: Float): ThermalForecastResult {
        val profile = AtmosphericReferenceData.dryColumn.map { level ->
            ProfileLevel(
                pressureHpa = level.pressureHpa,
                temperatureC = (level.temperatureC + 273.15f) * environmentTemperatureScale - 273.15f,
                dewPointC = -60f,
                heightKm = level.heightKm,
            )
        }
        // The engine replaces the lowest level with the launch at 20 C.
        return analyzeWithoutHeating(profile, 20f, -60f, 1000f, 0f)
    }

    private fun analyzeWithoutHeating(
        profile: List<ProfileLevel>,
        surfaceTemperatureC: Float,
        surfaceDewPointC: Float,
        surfacePressureHpa: Float,
        elevationKm: Float,
    ): ThermalForecastResult = assertNotNull(
        ThermalForecastEngine.analyze(
            ThermalForecastInput(
                profile = profile,
                surfaceTemperatureC = surfaceTemperatureC,
                surfaceDewPointC = surfaceDewPointC,
                surfacePressureHpa = surfacePressureHpa,
                elevationKm = elevationKm,
                heatingInput = AtmosphericReferenceData.noHeating,
            ),
        ),
    )

    private data class LclReference(
        val pressureHpa: Float,
        val temperatureC: Float,
        val dewPointC: Float,
        val lclPressureHpa: Float,
    )
}
