package com.cloudbasepredictor.domain.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ParcelAnalysisTest {

    // ── Thermodynamic helpers ──

    @Test
    fun potentialTemperature_atSurface() {
        // θ at 1000 hPa, 20°C should be close to 293.15 K
        val theta = potentialTemperatureK(20f, 1000f)
        assertEquals(293.15f, theta, 1f)
    }

    @Test
    fun dryAdiabat_roundTrip() {
        val theta = potentialTemperatureK(20f, 1000f)
        val t = dryAdiabatTempC(theta, 1000f)
        assertEquals(20f, t, 0.1f)
    }

    @Test
    fun dryAdiabat_decreasesWithAltitude() {
        val theta = potentialTemperatureK(20f, 1000f)
        val t1000 = dryAdiabatTempC(theta, 1000f)
        val t850 = dryAdiabatTempC(theta, 850f)
        val t700 = dryAdiabatTempC(theta, 700f)
        assertTrue(t1000 > t850, "Temperature should decrease with altitude")
        assertTrue(t850 > t700, "Temperature should decrease with altitude")
    }

    @Test
    fun satMixingRatio_increaseWithTemperature() {
        val mr10 = satMixingRatioGKg(10f, 1000f)
        val mr20 = satMixingRatioGKg(20f, 1000f)
        val mr30 = satMixingRatioGKg(30f, 1000f)
        assertTrue(mr20 > mr10, "Mixing ratio should increase with T")
        assertTrue(mr30 > mr20, "Mixing ratio should increase with T")
    }

    @Test
    fun satMixingRatio_realisticValues() {
        val mr = satMixingRatioGKg(15f, 1000f)
        // At 15°C, 1000 hPa: expect ~10.5 g/kg
        assertTrue(mr in 8f..14f, "Sat mixing ratio should be ~10 g/kg at 15°C")
    }

    @Test
    fun relativeHumidityFraction_isOneAtSaturation() {
        val humidity = relativeHumidityFraction(12f, 12f)
        assertEquals(1f, humidity, 0.001f)
    }

    @Test
    fun mixingRatioTemperature_roundTripsSaturationMixingRatio() {
        val originalTemperature = 7f
        val pressure = 850f
        val mixingRatio = satMixingRatioGKg(originalTemperature, pressure)
        val reconstructedTemperature = mixingRatioTemperatureC(mixingRatio, pressure)
        assertEquals(originalTemperature, reconstructedTemperature, 0.3f)
    }

    @Test
    fun moistAdiabat_warmerThanDryAboveLcl() {
        val theta = potentialTemperatureK(20f, 1000f)
        val dryTemp = dryAdiabatTempC(theta, 600f)
        val moistTemp = moistAdiabatTempC(theta, 600f)
        assertTrue(
            moistTemp > dryTemp,
            "Moist adiabat should be warmer than dry at same pressure",
        )
    }

    @Test
    fun estimateSurfacePressure_seaLevel() {
        val p = estimateSurfacePressure(0.0)
        assertEquals(1013.25f, p, 1f)
    }

    @Test
    fun estimateSurfacePressure_highElevation() {
        val p = estimateSurfacePressure(1500.0)
        assertTrue(p in 830f..860f, "Surface pressure at 1500m should be ~850 hPa")
    }

    @Test
    fun interpolateHeight_isLinearInPressureBetweenLevels() {
        // Unsorted on purpose, and not on one straight line: the levels are ordered by pressure inside.
        val profile = listOf(level(850f, 1.5f), level(900f, 1.0f), level(700f, 3.6f))

        assertEquals(1.5f, interpolateHeightKmAtPressure(profile, 850f))
        assertEquals(1.2f, assertNotNull(interpolateHeightKmAtPressure(profile, 880f)), 0.0001f)
        assertEquals(2.2f, assertNotNull(interpolateHeightKmAtPressure(profile, 800f)), 0.0001f)
    }

    @Test
    fun interpolateHeight_outsideTheProfile_isNull() {
        val profile = listOf(level(900f, 1.0f), level(850f, 1.5f))

        assertNull(interpolateHeightKmAtPressure(profile, 950f))
        assertNull(interpolateHeightKmAtPressure(profile, 800f))
        assertNull(interpolateHeightKmAtPressure(emptyList(), 850f))
    }

    private fun level(pressureHpa: Float, heightKm: Float) =
        ProfileLevel(pressureHpa = pressureHpa, temperatureC = 10f, dewPointC = null, heightKm = heightKm)

    // ── Surface heating ──

    @Test
    fun surfaceHeating_peakMidday_sunny() {
        val input = SurfaceHeatingInput(
            solarHour = 12f,
            shortwaveRadiationWm2 = 800f,
            cloudCoverLowPercent = 0f,
            cloudCoverMidPercent = 0f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = true,
        )
        val heating = estimateSurfaceHeating(input)
        assertTrue(heating >= 4f, "Peak sunny midday heating should be >4°C")
        assertTrue(heating <= 8f, "Heating should not exceed 8°C")
    }

    @Test
    fun surfaceHeating_nightTime_zero() {
        val input = SurfaceHeatingInput(
            solarHour = 2f,
            shortwaveRadiationWm2 = 0f,
            cloudCoverLowPercent = 0f,
            cloudCoverMidPercent = 0f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = false,
        )
        val heating = estimateSurfaceHeating(input)
        assertEquals(0f, heating, 0.01f)
    }

    @Test
    fun surfaceHeating_heavyLowCloud_reduced() {
        val clear = SurfaceHeatingInput(
            solarHour = 12f,
            shortwaveRadiationWm2 = 700f,
            cloudCoverLowPercent = 0f,
            cloudCoverMidPercent = 0f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = true,
        )
        val overcast = clear.copy(cloudCoverLowPercent = 80f)
        val heatingClear = estimateSurfaceHeating(clear)
        val heatingOvercast = estimateSurfaceHeating(overcast)
        assertTrue(heatingOvercast < heatingClear, "Heavy low cloud should reduce heating")
    }

    @Test
    fun surfaceHeating_knownStrongRadiation_ignoresHighAndMidCloudCoverage() {
        val clear = SurfaceHeatingInput(
            solarHour = 12f,
            shortwaveRadiationWm2 = 744f,
            cloudCoverLowPercent = 0f,
            cloudCoverMidPercent = 0f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = true,
        )
        val thinHighMidCloud = clear.copy(
            cloudCoverMidPercent = 100f,
            cloudCoverHighPercent = 100f,
        )

        val heatingClear = estimateSurfaceHeating(clear)
        val heatingCloudy = estimateSurfaceHeating(thinHighMidCloud)

        assertTrue(heatingCloudy >= 4f, "Strong radiation should still produce strong heating")
        assertEquals(heatingClear, heatingCloudy, 0.001f)
    }

    @Test
    fun surfaceHeating_precipitation_reduces() {
        val dry = SurfaceHeatingInput(
            solarHour = 12f,
            shortwaveRadiationWm2 = 500f,
            cloudCoverLowPercent = 30f,
            cloudCoverMidPercent = 10f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = true,
        )
        val rainy = dry.copy(precipitationMm = 2f)
        val heatingDry = estimateSurfaceHeating(dry)
        val heatingRainy = estimateSurfaceHeating(rainy)
        assertTrue(heatingRainy < heatingDry, "Rain should reduce heating")
    }

    @Test
    fun surfaceHeating_noRadiationData_usesConservativeDefault() {
        val input = SurfaceHeatingInput(
            solarHour = 11f,
            shortwaveRadiationWm2 = null,
            cloudCoverLowPercent = null,
            cloudCoverMidPercent = null,
            cloudCoverHighPercent = null,
            precipitationMm = null,
            isDay = true,
        )
        val heating = estimateSurfaceHeating(input)
        assertTrue(heating > 0f, "Should still provide some heating")
        assertTrue(heating < 5f, "Should be conservative")
    }

    @Test
    fun surfaceHeating_noRadiationData_appliesCloudPenaltyExactlyOnce() {
        // No radiation data exercises the conservative-default branch. The low-cloud
        // penalty must be applied once (shared with the final penalty step), not twice.
        val clear = SurfaceHeatingInput(
            solarHour = 11f,
            shortwaveRadiationWm2 = null,
            cloudCoverLowPercent = 0f,
            cloudCoverMidPercent = 0f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = true,
        )
        val cloudy = clear.copy(cloudCoverLowPercent = 50f)

        val heatingClear = estimateSurfaceHeating(clear)
        val heatingCloudy = estimateSurfaceHeating(cloudy)

        // 50% low cloud → penalty = 0.50 * 0.7 = 0.35 in the no-radiation branch.
        val penalty = 0.35f
        assertEquals(
            heatingClear * (1f - penalty),
            heatingCloudy,
            0.01f,
            "Cloud penalty must be applied exactly once in the no-radiation branch",
        )
        // Guard against the previous double-application (penalty squared).
        assertTrue(
            heatingCloudy > heatingClear * (1f - penalty) * (1f - penalty) + 0.05f,
            "Penalty must not be applied twice (squared)",
        )
    }
}
