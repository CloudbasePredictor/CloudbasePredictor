package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.domain.forecast.ProfileLevel
import com.cloudbasepredictor.domain.forecast.dryAdiabatTempC
import com.cloudbasepredictor.domain.forecast.mixingRatioTemperatureC
import com.cloudbasepredictor.domain.forecast.potentialTemperatureK
import com.cloudbasepredictor.domain.forecast.satMixingRatioGKg
import com.cloudbasepredictor.ui.screens.forecast.views.buildInteractiveParcelFromSurface
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The parcel line turns from the dry to the moist adiabat where the parcel condenses, not at a drawn level. */
class StuveParcelTurnTest {

    @Test
    fun turn_isWhereTheLiftedParcelIsJustSaturated() {
        val path = path(startC = 24f, dewPointC = 12f)

        val turn = assertTurn(path)

        val startMixingRatio = satMixingRatioGKg(12f, SURFACE_HPA)
        assertEquals(startMixingRatio, satMixingRatioGKg(turn.temperatureC, turn.pressureHpa), 0.002f)
        assertEquals((LEVELS + turn.pressureHpa).sortedDescending(), path.map { it.pressureHpa })
    }

    @Test
    fun turn_movesOnlySlightlyWithTheStartTemperature() {
        val turns = (0..60).map { step -> assertTurn(path(startC = 20f + step * 0.1f, dewPointC = 10f)).pressureHpa }

        turns.zipWithNext { warmerBefore, warmer ->
            assertTrue(warmer < warmerBefore, "A warmer parcel condenses higher: $warmerBefore, $warmer hPa")
            assertTrue(warmerBefore - warmer < 2f, "0.1 °C moves the turn by ${warmerBefore - warmer} hPa")
        }
    }

    @Test
    fun turn_isTheStartWhenTheParcelIsSaturatedThereAndCloseToItWhenAlmost() {
        assertEquals(SURFACE_HPA, assertTurn(path(startC = 15f, dewPointC = 15f)).pressureHpa)

        val almost = assertTurn(path(startC = 15f, dewPointC = 14.9f)).pressureHpa

        assertTrue(almost < SURFACE_HPA && almost > SURFACE_HPA - 3f, "Turn at $almost hPa")
    }

    @Test
    fun turn_isMissingOnlyWhenTheParcelStaysDryUpToTheTopOfTheChart() {
        val levels = LEVELS.filter { it >= 700f }
        val dewPointC = dewPointForTurnAt(680f, startC = 24f)

        val dry = path(startC = 24f, dewPointC = dewPointC, levels = levels)
        assertNull(turnOf(dry))
        assertEquals(levels, dry.map { it.pressureHpa })

        val higherChart = path(startC = 24f, dewPointC = dewPointC, levels = levels + 650f)
        assertEquals(680f, assertTurn(higherChart).pressureHpa, 0.1f)
    }

    @Test
    fun turn_onADrawnLevelAddsNoSecondPointThere() {
        val onLevel = path(startC = 24f, dewPointC = dewPointForTurnAt(800f, startC = 24f))
        assertEquals(LEVELS, onLevel.map { it.pressureHpa })
        assertEquals(800f, assertTurn(onLevel).pressureHpa)

        val justBelowLevel = path(startC = 24f, dewPointC = dewPointForTurnAt(801f, startC = 24f))
        assertEquals(LEVELS.size + 1, justBelowLevel.size)
        assertEquals(801f, assertTurn(justBelowLevel).pressureHpa, 0.1f)
    }

    @Test
    fun turn_isExactForAStartBetweenTheDrawnLevels() {
        val surfaceHpa = 873f
        val levels = buildRenderableParcelPressures(surfaceHpa, emptyList())
        val dewPointC = dewPointForTurnAt(860f, startC = 18f, surfaceHpa = surfaceHpa)

        val path = path(startC = 18f, dewPointC = dewPointC, levels = levels, surfaceHpa = surfaceHpa)

        assertEquals(surfaceHpa, path.first().pressureHpa)
        assertEquals(18f, path.first().temperatureC, 0.001f)
        assertEquals(860f, assertTurn(path).pressureHpa, 0.1f)
    }

    @Test
    fun draggedParcel_turnsAtTheSamePressureAsTheDefaultOne() {
        val chart = buildPlaceholderStuveChart(hour = 13)
        val start = chart.parcelAscentPath.first().temperatureC

        val dragged = buildInteractiveParcelFromSurface(
            parcelStartTempC = start,
            chart = chart,
            profileLevels = PROFILE,
            parcelPressures = buildRenderableParcelPressures(chart.surfacePressureHpa, chart.pressureLevels),
        )

        val turn = assertTurn(dragged)
        assertTrue(turn.pressureHpa !in chart.pressureLevels, "Turn at a drawn level: ${turn.pressureHpa} hPa")
        assertEquals(assertTurn(chart.parcelAscentPath).pressureHpa, turn.pressureHpa, 0.05f)
    }

    private fun path(
        startC: Float,
        dewPointC: Float,
        levels: List<Float> = LEVELS,
        surfaceHpa: Float = SURFACE_HPA,
    ): List<StuveProfilePoint> = buildParcelAscentPath(
        pressures = levels,
        profile = PROFILE,
        surfaceTemperatureC = startC,
        surfaceDewPointC = dewPointC,
        surfacePressureHpa = surfaceHpa,
        surfaceHeatingC = 0f,
    )

    /** Dew point at the surface with which a parcel starting at [startC] condenses at [turnHpa]. */
    private fun dewPointForTurnAt(turnHpa: Float, startC: Float, surfaceHpa: Float = SURFACE_HPA): Float {
        val turnTemperatureC = dryAdiabatTempC(potentialTemperatureK(startC, surfaceHpa), turnHpa)
        return mixingRatioTemperatureC(satMixingRatioGKg(turnTemperatureC, turnHpa), surfaceHpa)
    }

    private fun assertTurn(path: List<StuveProfilePoint>): StuveProfilePoint {
        path.zipWithNext { lower, upper ->
            assertTrue(lower.pressureHpa - upper.pressureHpa >= 0.01f, "Double point at ${upper.pressureHpa} hPa")
        }
        return requireNotNull(turnOf(path)) { "The path stays dry" }
    }

    /** The last point that still has the potential temperature of the start. */
    private fun turnOf(path: List<StuveProfilePoint>): StuveProfilePoint? {
        val startTheta = path.first().let { potentialTemperatureK(it.temperatureC, it.pressureHpa) }
        val firstMoist = path.indexOfFirst {
            abs(potentialTemperatureK(it.temperatureC, it.pressureHpa) - startTheta) > 0.01f
        }
        return path.getOrNull(firstMoist - 1)
    }

    private companion object {
        const val SURFACE_HPA = 950f
        val LEVELS = listOf(950f, 900f, 850f, 800f, 750f, 700f, 650f, 600f, 550f, 500f, 450f, 400f)
        val PROFILE = listOf(
            ProfileLevel(pressureHpa = 950f, temperatureC = 20f, dewPointC = 10f, heightKm = 0.5f),
            ProfileLevel(pressureHpa = 400f, temperatureC = -25f, dewPointC = -40f, heightKm = 7.2f),
        )
    }
}
