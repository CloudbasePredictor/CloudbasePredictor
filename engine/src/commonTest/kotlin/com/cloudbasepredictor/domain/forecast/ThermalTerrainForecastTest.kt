package com.cloudbasepredictor.domain.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Made-up hours with a simple sounding: 18 °C at sea level, 7 °C colder per km up to 2.5 km, then 5 °C per km. The
 * expected numbers come from the implementation used to develop and check the formula, not from this engine.
 */
class ThermalTerrainForecastTest {
    @Test
    fun flatLandUsesASmallCappedExcess() {
        val result = analyze(flatNoon, FLAT)

        assertEquals(1.0f, result.dryTopExcessC, 0.001f)
        assertTops(result, lowM = 988.0f, nominalM = 1191.6f, highM = 1351.7f)
        assertUpdraft(result, low = 1.4f, nominal = 1.9f, high = 2.4f)
    }

    @Test
    fun valleyFloorStartsItsThermalsOnTheSlopes() {
        assertTops(analyze(valleyNoon, VALLEY), lowM = 1949.0f, nominalM = 2319.2f, highM = 2517.8f)
        assertTops(analyze(valleyNoon, HALF_VALLEY), lowM = 1409.5f, nominalM = 1534.3f, highM = 1949.0f)
    }

    @Test
    fun crestStartsFromTheFreeAirAndCountsItsDepthFromTheTerrainAround() {
        val result = analyze(crestNoon, CREST)

        assertTops(result, lowM = 2398.9f, nominalM = 2512.6f, highM = 3012.0f)
        assertUpdraft(result, low = 1.5f, nominal = 2.0f, high = 2.6f)
    }

    @Test
    fun lowCrestFollowsTheFreeAirInPart() {
        val result = analyze(crestNoon, LOW_CREST)

        assertTops(result, lowM = 2466.0f, nominalM = 2804.8f, highM = 3012.0f)
        assertUpdraft(result, low = 1.5f, nominal = 2.0f, high = 2.5f)
    }

    @Test
    fun warmAirOnACrestDoesNotWarmTheThermal() {
        listOf(9f, 11f).forEach { warmC ->
            val warmNoon = crestNoon.copy(surfaceTemperatureC = warmC, surfaceDewPointC = warmC - 14f)

            assertTops(analyze(warmNoon, CREST), lowM = 2466.0f, nominalM = 2722.3f, highM = 3012.0f)
            assertTops(analyze(warmNoon, LOW_CREST), lowM = 2466.0f, nominalM = 2928.9f, highM = 3067.4f)
        }
    }

    @Test
    fun lowCloudAndRainWeakenTheColumn() {
        fun noon(lowCloudPercent: Float, rainMm: Float) = flatNoon.copy(
            heatingInput = flatNoon.heatingInput.copy(cloudCoverLowPercent = lowCloudPercent, precipitationMm = rainMm),
        )

        assertUpdraft(analyze(noon(lowCloudPercent = 60f, rainMm = 0f), FLAT), low = 1.3f, nominal = 1.8f, high = 2.2f)
        assertUpdraft(analyze(noon(lowCloudPercent = 75f, rainMm = 0f), FLAT), low = 1.2f, nominal = 1.6f, high = 2.0f)
        assertUpdraft(analyze(noon(lowCloudPercent = 90f, rainMm = 0f), FLAT), low = 1.0f, nominal = 1.4f, high = 1.8f)
        assertUpdraft(analyze(noon(lowCloudPercent = 0f, rainMm = 0.5f), FLAT), low = 1.0f, nominal = 1.4f, high = 1.8f)
    }

    @Test
    fun withoutRadiationTheHourIsNotCalculated() {
        val withoutRadiation = valleyNoon.copy(
            heatingInput = valleyNoon.heatingInput.copy(shortwaveRadiationWm2 = null),
        )

        assertNull(ThermalForecastEngine.analyze(withoutRadiation))
        assertNull(ThermalForecastEngine.analyze(withoutRadiation.copy(terrain = VALLEY)))
    }

    @Test
    fun slopesOfAValleyStartEarlierInTheMorningOfASunnyDay() {
        val sunny = analyze(valleyMorning.copy(dayMaxTriggerExcessC = 6.5f), VALLEY)
        val dull = analyze(valleyMorning.copy(dayMaxTriggerExcessC = 5.5f), VALLEY)

        assertTops(sunny, lowM = 1949.0f, nominalM = 2319.2f, highM = 2517.8f)
        assertTops(dull, lowM = 600.0f, nominalM = 757.6f, highM = 1021.0f)
        assertUpdraft(dull, low = 0.7f, nominal = 0.9f, high = 1.1f)
    }

    @Test
    fun hourWithoutThermalsInTheOlderFormulaStaysWithoutThem() {
        val result = analyze(flatEvening, FLAT)

        assertTops(result, lowM = 100.0f, nominalM = 192.1f, highM = 540.0f)
        assertTrue(result.layers.isEmpty())
        assertUpdraft(result, low = 0f, nominal = 0f, high = 0f)
    }

    @Test
    fun everyLayerOfAColumnHasTheSameUpdraft() {
        listOf(flatNoon to FLAT, valleyNoon to VALLEY, crestNoon to CREST).forEach { (input, terrain) ->
            val layers = analyze(input, terrain).layers

            assertTrue(layers.size > 1)
            assertEquals(1, layers.map { it.updraftNominalMps }.distinct().size)
        }
    }

    @Test
    fun withoutTerrainTheOlderFormulaAppliesAsAWhole() {
        val flat = analyze(flatNoon, terrain = null)
        assertEquals(3.0f, flat.dryTopExcessC, 0.001f)
        assertTops(flat, lowM = 1457.0f, nominalM = 1861.5f, highM = 2488.4f)
        assertUpdraft(flat, low = 3.0f, nominal = 3.5f, high = 4.2f)
        assertTrue(flat.layers.map { it.updraftNominalMps }.distinct().size > 1)

        assertTops(analyze(valleyNoon, terrain = null), lowM = 1862.8f, nominalM = 2209.6f, highM = 2694.3f)
        assertTops(analyze(crestNoon, terrain = null), lowM = 3408.2f, nominalM = 3602.7f, highM = 4206.0f)
    }

    @Test
    fun terrainChangesNeitherTheHeatingNorTheCondensationLevel() {
        val known = analyze(flatNoon, FLAT)
        val unknown = analyze(flatNoon, terrain = null)

        assertEquals(unknown.triggerExcessC, known.triggerExcessC)
        assertEquals(unknown.cclKm, known.cclKm)
        assertEquals(unknown.cloudBaseStatus, known.cloudBaseStatus)
    }

    @Test
    fun terrainNumbersComeFromTheHeightsAround() {
        val around = List(16) { 700f } + List(8) { 1500f }

        val terrain = assertNotNull(ThermalTerrain.fromHeights(pointHeightM = 600f, heightsM = listOf(610f) + around))

        assertEquals(900f, terrain.valleyDepthM, 0.01f)
        assertEquals(-100f, terrain.crestHeightM, 0.01f)
        assertEquals(1f, terrain.valleyWeight)
        assertEquals(0f, terrain.crestWeight)
        assertNull(ThermalTerrain.fromHeights(pointHeightM = 600f, heightsM = around))
    }

    @Test
    fun slopeHeightIsThe90thPercentileOfTheHeightsAround() {
        val around = List(16) { 700f } + List(8) { 1100f + 100f * it }

        val terrain = assertNotNull(ThermalTerrain.fromHeights(pointHeightM = 600f, heightsM = listOf(610f) + around))

        assertEquals(970f, terrain.valleyDepthM, 0.01f)
    }

    @Test
    fun cumulusArePossibleWhenTheTopRangeComesWithin300mOfTheCondensationLevel() {
        fun noon(spreadC: Float) =
            analyze(flatNoon.copy(surfaceDewPointC = flatNoon.surfaceTemperatureC - spreadC), FLAT)

        // The 2 m air condenses about 125 m higher per degree of dew point spread (Espy), here from 100 m.
        val far = noon(spreadC = 14f)
        assertTops(far, lowM = 988.0f, nominalM = 1191.6f, highM = 1351.7f)
        assertNull(far.cloudBaseKm)
        assertNull(far.cumulusPossibleKm, "condensation near 1850 m, 500 m above the top range")

        val near = noon(spreadC = 11f)
        assertTops(near, lowM = 988.0f, nominalM = 1191.6f, highM = 1351.7f)
        assertNull(near.cloudBaseKm)
        val markKm = assertNotNull(near.cumulusPossibleKm, "condensation near 1475 m, 125 m above the top range")
        assertEquals(1475f, markKm * 1000f, 60f)
        near.cclKm?.let { assertTrue(markKm <= it, "the lower of the two levels") }
    }

    @Test
    fun cumulusPossibleIsNotMarkedWithoutThermalsOrWithADrawnBase() {
        val evening = flatEvening.copy(surfaceDewPointC = flatEvening.surfaceTemperatureC - 1f)
        val result = analyze(evening, FLAT)

        assertTrue(result.layers.isEmpty())
        assertNull(result.cumulusPossibleKm)

        val moist = analyze(flatNoon.copy(surfaceDewPointC = flatNoon.surfaceTemperatureC - 1f), FLAT)
        assertNotNull(moist.cloudBaseKm)
        assertNull(moist.cumulusPossibleKm)
    }

    /**
     * J1: the mark "cumulus possible" changes nothing else. Base, cells, top and hours are identical with and without
     * the mark, for dry to moist air and with every terrain.
     */
    @Test
    fun j1CumulusPossibleMarkLeavesBaseCellsTopAndHoursAsTheyAre() {
        var markedHours = 0
        for (hour in listOf(flatNoon, valleyNoon, crestNoon, valleyMorning, flatEvening)) {
            for (terrain in listOf(null, FLAT, VALLEY, HALF_VALLEY, CREST, LOW_CREST)) {
                for (spreadC in 1..20) {
                    val input = hour.copy(terrain = terrain, surfaceDewPointC = hour.surfaceTemperatureC - spreadC)
                    val withMark = assertNotNull(ThermalForecastEngine.analyze(input, markCumulusPossible = true))
                    val withoutMark = ThermalForecastEngine.analyze(input, markCumulusPossible = false)

                    assertEquals(withoutMark, withMark.copy(cumulusPossibleKm = null))
                    val markKm = withMark.cumulusPossibleKm ?: continue
                    markedHours++
                    assertNull(withMark.cloudBaseKm, "a drawn base and the mark exclude each other")
                    assertTrue(withMark.layers.isNotEmpty(), "the mark needs thermals")
                    assertTrue(markKm >= withMark.elevationKm, "the mark is not below the place")
                }
            }
        }
        assertTrue(markedHours > 0, "Some hours must have the mark, or J1 proves nothing")
    }

    private fun analyze(input: ThermalForecastInput, terrain: ThermalTerrain?): ThermalForecastResult =
        assertNotNull(ThermalForecastEngine.analyze(input.copy(terrain = terrain)))

    private fun assertTops(result: ThermalForecastResult, lowM: Float, nominalM: Float, highM: Float) {
        assertEquals(lowM, result.topLowKm * 1000f, 0.2f, "low")
        assertEquals(nominalM, result.topNominalKm * 1000f, 0.2f, "nominal")
        assertEquals(highM, result.topHighKm * 1000f, 0.2f, "high")
    }

    private fun assertUpdraft(result: ThermalForecastResult, low: Float, nominal: Float, high: Float) {
        assertEquals(low, result.updraftLowMps, 0.001f, "low")
        assertEquals(nominal, result.updraftNominalMps, 0.001f, "nominal")
        assertEquals(high, result.updraftHighMps, 0.001f, "high")
    }

    private companion object {
        val FLAT = ThermalTerrain(valleyDepthM = 0f, crestHeightM = 0f)
        val VALLEY = ThermalTerrain(valleyDepthM = 1200f, crestHeightM = -700f)
        val HALF_VALLEY = ThermalTerrain(valleyDepthM = 650f, crestHeightM = -300f)
        val CREST = ThermalTerrain(valleyDepthM = 0f, crestHeightM = 700f)

        /** Counts half as a crest. */
        val LOW_CREST = ThermalTerrain(valleyDepthM = 0f, crestHeightM = 300f)

        /** Pressure, hPa, height, m, and temperature, °C. */
        val SOUNDING = listOf(
            Triple(950f, 540f, 14.2f), Triple(925f, 762f, 12.7f), Triple(900f, 988f, 11.1f),
            Triple(875f, 1220f, 9.5f), Triple(850f, 1457f, 7.8f), Triple(800f, 1949f, 4.4f),
            Triple(750f, 2466f, 0.7f), Triple(700f, 3012f, -2.1f), Triple(650f, 3591f, -5.0f),
            Triple(600f, 4206f, -8.0f), Triple(500f, 5574f, -14.9f),
        )

        fun hour(elevationM: Float, pressureHpa: Float, temperatureC: Float) = ThermalForecastInput(
            surfaceTemperatureC = temperatureC,
            surfaceDewPointC = temperatureC - 14f,
            surfacePressureHpa = pressureHpa,
            elevationKm = elevationM / 1000f,
            profile = SOUNDING.filter { (_, heightM, _) -> heightM > elevationM + 50f }
                .map { (pressure, heightM, temperature) ->
                    ProfileLevel(
                        pressureHpa = pressure,
                        temperatureC = temperature,
                        dewPointC = temperature - 10f,
                        heightKm = heightM / 1000f,
                        windSpeedKmh = 10f,
                    )
                },
            heatingInput = sun(solarHour = 12.5f, radiationWm2 = 750f, previousWm2 = 700f),
            modelCapeJKg = 200f,
            modelCinJKg = 5f,
            liftedIndexC = 1f,
            boundaryLayerHeightM = 1500f,
            dayMaxTriggerExcessC = 6.5f,
        )

        fun sun(solarHour: Float, radiationWm2: Float, previousWm2: Float) = SurfaceHeatingInput(
            solarHour = solarHour,
            shortwaveRadiationWm2 = radiationWm2,
            previousShortwaveRadiationWm2 = previousWm2,
            cloudCoverLowPercent = 0f,
            cloudCoverMidPercent = 0f,
            cloudCoverHighPercent = 0f,
            precipitationMm = 0f,
            isDay = true,
        )

        val flatNoon = hour(elevationM = 100f, pressureHpa = 1001f, temperatureC = 19.5f)
        val valleyNoon = hour(elevationM = 600f, pressureHpa = 943f, temperatureC = 15.5f)
        val crestNoon = hour(elevationM = 2200f, pressureHpa = 776f, temperatureC = 6f)
        val valleyMorning = hour(elevationM = 600f, pressureHpa = 943f, temperatureC = 12.5f)
            .copy(heatingInput = sun(solarHour = 9.5f, radiationWm2 = 550f, previousWm2 = 450f))
        val flatEvening = hour(elevationM = 100f, pressureHpa = 1001f, temperatureC = 17.2f).copy(
            heatingInput = sun(solarHour = 17.5f, radiationWm2 = 60f, previousWm2 = 120f),
            modelCapeJKg = 0f,
            modelCinJKg = 160f,
            liftedIndexC = 7f,
            boundaryLayerHeightM = 250f,
        )
    }
}
