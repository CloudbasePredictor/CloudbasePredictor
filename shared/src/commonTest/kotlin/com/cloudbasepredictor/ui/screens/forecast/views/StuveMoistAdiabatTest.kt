package com.cloudbasepredictor.ui.screens.forecast.views

import com.cloudbasepredictor.domain.forecast.ProfileLevel
import com.cloudbasepredictor.ui.screens.forecast.buildParcelAscentPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The moist adiabats of the Stüve grid. */
class StuveMoistAdiabatTest {

    /**
     * U.S. Weather Bureau, Technical Paper No. 14 (1951), table 4: temperature in 0.1 °F at 850, 700, 500 and
     * 300 hPa on the pseudo-adiabats through 32, 50, 68 and 77 °F at 1000 hPa.
     */
    @Test
    fun gridLines_matchThePublishedTableOfPseudoAdiabats() {
        val published = mapOf(
            0f to listOf(161, -45, -426, -988),
            10f to listOf(366, 192, -152, -722),
            20f to listOf(569, 430, 160, -349),
            25f to listOf(669, 543, 309, -127),
        )
        val tolerancesC = listOf(850f to 0.1f, 700f to 0.25f, 500f to 0.4f, 300f to 0.6f)

        published.forEach { (startC, tenthsOfFahrenheit) ->
            val line = gridLine(startC)
            assertEquals(startC, line.temperatureAt(1000f))
            tolerancesC.forEachIndexed { index, (pressureHpa, toleranceC) ->
                val expectedC = (tenthsOfFahrenheit[index] / 10f - 32f) / 1.8f
                assertEquals(expectedC, line.temperatureAt(pressureHpa), toleranceC, "$startC °C, $pressureHpa hPa")
            }
        }
    }

    @Test
    fun saturatedParcelStartedOnAGridLine_runsAlongIt() {
        STUVE_MOIST_ADIABATS.forEach { line ->
            listOf(1000f, 925f, 873f).forEach { startHpa ->
                val startC = line.temperatureAt(startHpa)
                val path = buildParcelAscentPath(
                    pressures = listOf(startHpa) + LEVELS.filter { it < startHpa },
                    profile = PROFILE,
                    surfaceTemperatureC = startC,
                    surfaceDewPointC = startC,
                    surfacePressureHpa = startHpa,
                    surfaceHeatingC = 0f,
                )

                path.forEach { point ->
                    assertEquals(
                        line.temperatureAt(point.pressureHpa),
                        point.temperatureC,
                        0.05f,
                        "${line.startTemperatureC} °C line from $startHpa hPa, at ${point.pressureHpa} hPa",
                    )
                }
            }
        }
    }

    @Test
    fun drawnPoints_reachBothEdgesOfTheVisibleChart() {
        val pressures = moistAdiabatPressures(bottomPressure = 973f, topPressure = 446f)

        assertEquals(973f, pressures.first())
        assertEquals(446f, pressures.last())
        pressures.zipWithNext { lower, upper -> assertTrue(lower - upper in 0.01f..10f, "$lower to $upper hPa") }
    }

    private fun gridLine(startC: Float): StuveMoistAdiabat =
        STUVE_MOIST_ADIABATS.single { it.startTemperatureC == startC }

    private companion object {
        val LEVELS = listOf(950f, 900f, 850f, 800f, 750f, 700f, 650f, 600f, 550f, 500f, 450f, 400f, 350f, 300f, 250f)
        val PROFILE = listOf(
            ProfileLevel(pressureHpa = 1000f, temperatureC = 20f, dewPointC = 10f, heightKm = 0.1f),
            ProfileLevel(pressureHpa = 250f, temperatureC = -50f, dewPointC = -60f, heightKm = 10.4f),
        )
    }
}
