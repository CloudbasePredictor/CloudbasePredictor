package com.cloudbasepredictor.domain.foehn

import com.cloudbasepredictor.domain.foehn.FoehnSignal.LIKELY
import com.cloudbasepredictor.domain.foehn.FoehnSignal.NONE
import com.cloudbasepredictor.domain.foehn.FoehnSignal.NO_DATA
import com.cloudbasepredictor.domain.foehn.FoehnSignal.POSSIBLE
import com.cloudbasepredictor.domain.foehn.FoehnSignal.STRONG
import kotlin.test.Test
import kotlin.test.assertEquals

class FoehnRuleTest {

    @Test
    fun northNear_hasNoPossibleStep() {
        val zone = FoehnZone.NORTH_NEAR
        assertSignals(zone, JUNE, 0.0 to NONE, 1.99 to NONE, 2.0 to LIKELY, 5.99 to LIKELY, 6.0 to STRONG)
        assertSignals(zone, JANUARY, 1.99 to NONE, 2.0 to LIKELY, 6.0 to STRONG)
    }

    @Test
    fun northFar() {
        val zone = FoehnZone.NORTH_FAR
        assertSignals(zone, JUNE, 1.99 to NONE, 2.0 to POSSIBLE, 3.99 to POSSIBLE, 4.0 to LIKELY, 7.99 to LIKELY)
        assertSignals(zone, JUNE, 8.0 to STRONG)
        assertSignals(zone, DECEMBER, 3.99 to POSSIBLE, 4.0 to LIKELY, 8.0 to STRONG)
    }

    @Test
    fun southNear() {
        val zone = FoehnZone.SOUTH_NEAR
        assertSignals(zone, JUNE, -1.99 to NONE, -2.0 to POSSIBLE, -2.99 to POSSIBLE, -3.0 to LIKELY, -6.0 to STRONG)
        assertSignals(zone, NOVEMBER, -3.0 to POSSIBLE, -3.49 to POSSIBLE, -3.5 to LIKELY, -5.99 to LIKELY)
        assertSignals(zone, NOVEMBER, -6.0 to STRONG)
    }

    @Test
    fun southMiddle() {
        val zone = FoehnZone.SOUTH_MIDDLE
        assertSignals(zone, JUNE, -2.99 to NONE, -3.0 to POSSIBLE, -4.0 to LIKELY, -9.99 to LIKELY, -10.0 to STRONG)
        assertSignals(zone, FEBRUARY, -4.0 to POSSIBLE, -6.99 to POSSIBLE, -7.0 to LIKELY, -10.0 to STRONG)
    }

    @Test
    fun southFar() {
        val zone = FoehnZone.SOUTH_FAR
        assertSignals(zone, JUNE, -3.99 to NONE, -4.0 to POSSIBLE, -5.0 to LIKELY, -11.99 to LIKELY, -12.0 to STRONG)
        assertSignals(zone, JANUARY, -5.0 to POSSIBLE, -5.99 to POSSIBLE, -6.0 to LIKELY, -12.0 to STRONG)
    }

    @Test
    fun winterIsNovemberToFebruary() {
        val zone = FoehnZone.SOUTH_MIDDLE
        (1..12).forEach { month ->
            val expected = if (month in setOf(11, 12, 1, 2)) POSSIBLE else LIKELY
            assertEquals(expected, signal(zone, -5.0, month), "month $month")
        }
    }

    @Test
    fun northSideLooksForSouthFoehnAndSouthSideForNorthFoehn() {
        // Positive: higher pressure south of the ridge, the air falls down the north side.
        assertEquals(STRONG, signal(FoehnZone.NORTH_NEAR, 9.0, JUNE))
        assertEquals(NONE, signal(FoehnZone.NORTH_NEAR, -9.0, JUNE))
        FoehnZone.entries.filter { it.side == RidgeSide.SOUTH && it.limits != null }.forEach { zone ->
            assertEquals(STRONG, signal(zone, -13.0, JUNE), zone.name)
            assertEquals(NONE, signal(zone, 13.0, JUNE), zone.name)
        }
    }

    @Test
    fun missingValueIsNoData() {
        FoehnZone.entries.filter { it.limits != null }.forEach { zone ->
            assertEquals(NO_DATA, signal(zone, null, JUNE), zone.name)
            assertEquals(NO_DATA, signal(zone, Double.NaN, JUNE), zone.name)
        }
    }

    @Test
    fun placeUsesTheRuleOfItsSector() {
        val altdorf = requireNotNull(FoehnRegion.locate(46.8804, 8.6444))
        val innsbruck = requireNotNull(FoehnRegion.locate(47.2692, 11.4041))
        val hour = FoehnHourInput(pressureDifferenceHpa = 2.5, month = JUNE, dayIndex = 0)

        assertEquals(LIKELY, altdorf.signal(hour))
        assertEquals(POSSIBLE, innsbruck.signal(hour), "Tyrol: likely needs the temperatures too")
    }

    @Test
    fun potentialTemperatureIsTheTemperatureAt1000Hpa() {
        // Sea level of the standard atmosphere, 1013.25 hPa, is a little above 1000 hPa: theta is a little lower.
        assertEquals(287.07, potentialTemperatureK(15.0, 0.0), 0.01)
        // 1,500 m of the standard atmosphere, about 845.6 hPa: 0 C there is about 13.4 C at 1000 hPa.
        assertEquals(286.56, potentialTemperatureK(0.0, 1_500.0), 0.01)
    }

    private fun assertSignals(zone: FoehnZone, month: Int, vararg cases: Pair<Double, FoehnSignal>) {
        cases.forEach { (difference, expected) ->
            assertEquals(expected, signal(zone, difference, month), "${zone.name}, month $month, D = $difference hPa")
        }
    }

    private fun signal(zone: FoehnZone, difference: Double?, month: Int): FoehnSignal {
        val place = FoehnPlace(
            sector = FoehnSector.SWISS,
            ridge = RidgePosition(zone.side, distanceKm = 10.0),
            zone = zone,
            inWesternException = false,
        )
        return PressureDifferenceFoehnRule.signal(place, FoehnHourInput(difference, month, dayIndex = 0))
    }

    private companion object {
        const val JANUARY = 1
        const val FEBRUARY = 2
        const val JUNE = 6
        const val NOVEMBER = 11
        const val DECEMBER = 12
    }
}
