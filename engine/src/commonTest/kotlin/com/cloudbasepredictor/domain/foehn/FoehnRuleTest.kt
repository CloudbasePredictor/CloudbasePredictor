package com.cloudbasepredictor.domain.foehn

import com.cloudbasepredictor.domain.foehn.FoehnSignal.LIKELY
import com.cloudbasepredictor.domain.foehn.FoehnSignal.NONE
import com.cloudbasepredictor.domain.foehn.FoehnSignal.NO_DATA
import com.cloudbasepredictor.domain.foehn.FoehnSignal.POSSIBLE
import com.cloudbasepredictor.domain.foehn.FoehnSignal.STRONG
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoehnRuleTest {
    @Test
    fun everyZoneHasTheLimitsOfTheStudy() {
        // possible, likely, top level from 5 of 10 dangerous; pressure alone, March to October.
        val expected = mapOf(
            FoehnZone.NORTH_RIDGE to listOf(1.5, 3.5, 6.5),
            FoehnZone.NORTH_VALLEY to listOf(2.5, 6.0, 8.5),
            FoehnZone.NORTH_FAR to listOf(4.0, 8.5, 8.5),
            FoehnZone.NORTH_WEST to listOf(4.0, 9.5, 9.5),
            FoehnZone.SWISS_SOUTH_RIDGE to listOf(4.5, 7.0, 9.0),
            FoehnZone.SWISS_SOUTH_VALLEY to listOf(5.5, 9.0, 11.0),
            FoehnZone.SWISS_SOUTH_FAR to listOf(6.0, 10.0, 10.0),
            FoehnZone.TYROL_SOUTH_RIDGE to listOf(3.5, null, null),
            FoehnZone.TYROL_SOUTH_VALLEY to listOf(4.0, 5.5, null),
            FoehnZone.TYROL_SOUTH_FAR to listOf(4.5, 9.0, null),
        )
        assertEquals(FoehnZone.entries.toSet(), expected.keys)
        expected.forEach { (zone, limits) ->
            assertEquals(limits, zone.table.let { listOf(it.possibleHpa, it.likelyHpa, it.dangerousHpa) }, zone.name)
        }
        assertFalse(FoehnZone.NORTH_FAR.hasNumber)
        assertFalse(FoehnZone.NORTH_WEST.hasNumber)
    }

    @Test
    fun northOfTheRidgeTheLevelAndTheNumbersFollowTheLargestDifference() {
        // The study's reading: 15 to 65 km at 6.5 hPa, likely, foehn on 6 of 10, dangerous foehn on 3 of 10.
        val valley = place(FoehnZone.NORTH_VALLEY)
        val likely = valley.day(JUNE, northFoehn(6.5))
        assertEquals(LIKELY, likely.signals[NOON])
        assertEquals(FoehnProbability(foehnTenths = 6, dangerTenths = 3, dangerAboutHalf = false), likely.probability)
        assertNull(likely.dry)

        // The top level: foehn capped at 7, dangerous foehn "about half".
        val top = valley.day(JUNE, northFoehn(9.0))
        assertEquals(STRONG, top.signals[NOON])
        assertEquals(FoehnProbability(foehnTenths = 7, dangerTenths = 7, dangerAboutHalf = true), top.probability)

        // Below "likely" the foehn number stays at 4 at most, so word and number agree.
        val ridge = place(FoehnZone.NORTH_RIDGE).day(JUNE, northFoehn(3.0))
        assertEquals(POSSIBLE, ridge.signals[NOON])
        assertEquals(4, ridge.probability?.foehnTenths)

        val none = valley.day(JUNE, northFoehn(2.0))
        assertEquals(NONE, none.signals[NOON])
        assertNull(none.probability)
    }

    @Test
    fun northOfTheRidgeWinterHasItsOwnTableAndPossibleAtMost() {
        val valley = place(FoehnZone.NORTH_VALLEY)
        listOf(11, 12, 1, 2).forEach { month ->
            val day = valley.day(month, northFoehn(9.0))
            assertEquals(POSSIBLE, day.signals[NOON], "month $month")
            assertEquals(FoehnProbability(foehnTenths = 4, dangerTenths = 3, dangerAboutHalf = false), day.probability)
            assertEquals(FoehnChart(BOLZANO, INNSBRUCK, 2.5, null, null), day.chart)
        }
        assertEquals(STRONG, valley.day(MARCH, northFoehn(9.0)).signals[NOON])
        // The south side keeps its levels in winter.
        assertEquals(LIKELY, place(FoehnZone.TYROL_SOUTH_VALLEY).day(1, northWind(5.0, humidity = 40.0)).signals[NOON])
    }

    @Test
    fun southOfTheRidgeTheDryAirDecidesLikelyAndTheNumbers() {
        assertTrue(FOEHN_DRY_AIR_STEP)
        val valley = place(FoehnZone.TYROL_SOUTH_VALLEY)

        val dry = valley.day(JUNE, northWind(5.0, humidity = 40.0))
        assertEquals(true, dry.dry)
        assertEquals(LIKELY, dry.signals[NOON])
        assertEquals(FoehnProbability(foehnTenths = 6, dangerTenths = 1, dangerAboutHalf = false), dry.probability)

        val moist = valley.day(JUNE, northWind(5.0, humidity = 80.0))
        assertEquals(false, moist.dry)
        assertEquals(POSSIBLE, moist.signals[NOON])
        assertEquals(FoehnProbability(foehnTenths = 1, dangerTenths = 0, dangerAboutHalf = false), moist.probability)
        assertEquals(FoehnChart(BOLZANO, INNSBRUCK, 4.0, null, null), moist.chart)

        // Without the humidity the day falls back to the pressure alone: "likely" from 5.5 hPa.
        val unknown = valley.day(JUNE, northWind(5.0, humidity = null))
        assertNull(unknown.dry)
        assertEquals(POSSIBLE, unknown.signals[NOON])
        assertEquals(4, unknown.probability?.foehnTenths)

        // A dry hour counts only when the pressure there reaches the lowest limit.
        val hours = listOf(
            hour(NOON, south = -5.0, humidity = 80.0),
            hour(NOON + 1, south = -1.0, humidity = 30.0),
        )
        assertEquals(false, valley.day(FoehnDayInput(JUNE, 0, SUMMER_OFFSET), hours).dry)
    }

    @Test
    fun southTyrolNearTheRidgeGetsLikelyOnDryDaysAndNeverTheTopLevel() {
        val ridge = place(FoehnZone.TYROL_SOUTH_RIDGE)
        val dry = ridge.day(JUNE, northWind(12.0, humidity = 30.0))
        assertEquals(LIKELY, dry.signals[NOON])
        assertEquals(FoehnProbability(foehnTenths = 5, dangerTenths = 3, dangerAboutHalf = false), dry.probability)
        assertEquals(POSSIBLE, ridge.day(JUNE, northWind(12.0, humidity = 90.0)).signals[NOON])
    }

    @Test
    fun theSwissSouthSideReachesTheTopLevelOnDryDays() {
        val ridge = place(FoehnZone.SWISS_SOUTH_RIDGE, FoehnSector.SWISS)
        val day = ridge.day(JUNE, northWind(9.5, humidity = 30.0, sector = FoehnSector.SWISS))
        assertEquals(STRONG, day.signals[NOON])
        assertEquals(FoehnProbability(foehnTenths = 7, dangerTenths = 6, dangerAboutHalf = true), day.probability)
        assertEquals(FoehnChart(LUGANO, ZURICH, 4.5, 4.5, 9.0), day.chart)
    }

    @Test
    fun beyond65KmAndInTheWestOnlyTheLevelIsShown() {
        listOf(FoehnZone.NORTH_FAR, FoehnZone.NORTH_WEST).forEach { zone ->
            val day = place(zone).day(JUNE, northFoehn(10.0))
            assertEquals(STRONG, day.signals[NOON], zone.name)
            assertNull(day.probability, zone.name)
            assertEquals(NONE, place(zone).day(JUNE, northFoehn(3.5)).signals[NOON], "lowest limit 4 hPa")
        }
    }

    @Test
    fun aMissingPressureIsNoDataAndTheNumbersComeFromTheHoursBetween6And18Utc() {
        val valley = place(FoehnZone.NORTH_VALLEY)
        val missing = valley.day(FoehnDayInput(JUNE, 0, SUMMER_OFFSET), listOf(hour(NOON, south = null)))
        assertEquals(NO_DATA, missing.signals[NOON])
        assertNull(missing.probability)

        // In summer 06 to 18 UTC is 08 to 20 local: 21 local does not count for the numbers, 20 does.
        val late = listOf(hour(NOON, south = 3.0), hour(21, south = 9.0))
        val lateDay = valley.day(FoehnDayInput(JUNE, 0, SUMMER_OFFSET), late)
        assertEquals(STRONG, lateDay.signals[21])
        assertEquals(2, lateDay.probability?.foehnTenths)
        assertEquals(POSSIBLE, lateDay.daySignal, "the word of the day comes from the same hours as its numbers")
        assertEquals(NO_DATA, missing.daySignal)
        val inWindow = valley.day(FoehnDayInput(JUNE, 0, SUMMER_OFFSET), listOf(hour(20, south = 9.0)))
        assertEquals(true, inWindow.probability?.dangerAboutHalf)
        assertEquals(STRONG, inWindow.daySignal)
        // In winter 06 to 18 UTC is 07 to 19 local.
        val winterLate = valley.day(FoehnDayInput(JANUARY, 0, 1), listOf(hour(20, south = 9.0)))
        assertNull(winterLate.probability)
    }

    @Test
    fun allFiveDaysTakeTheSameRule() {
        val valley = place(FoehnZone.TYROL_SOUTH_FAR)
        val hours = listOf(hour(NOON, south = -7.0, humidity = 40.0))
        val first = valley.day(FoehnDayInput(JUNE, 0, SUMMER_OFFSET), hours)
        (1 until FOEHN_FORECAST_DAYS).forEach { index ->
            assertEquals(first, valley.day(FoehnDayInput(JUNE, index, SUMMER_OFFSET), hours))
            assertTrue(valley.hasLevels(FoehnDayInput(JUNE, index)))
        }
        assertFalse(valley.hasLevels(FoehnDayInput(JUNE, FOEHN_FORECAST_DAYS)))
    }

    @Test
    fun theTopLevelStartsAt5Of10() {
        assertEquals(5, FOEHN_DANGEROUS_FROM_TENTHS)
    }

    @Test
    fun summerTimeRunsFromTheLastSundayOfMarchToTheLastSundayOfOctober() {
        assertEquals(1, centralEuropeanUtcOffsetHours("2026-03-28"))
        assertEquals(2, centralEuropeanUtcOffsetHours("2026-03-29"))
        assertEquals(2, centralEuropeanUtcOffsetHours("2026-07-01"))
        assertEquals(2, centralEuropeanUtcOffsetHours("2026-10-24"))
        assertEquals(1, centralEuropeanUtcOffsetHours("2026-10-25"))
        assertEquals(1, centralEuropeanUtcOffsetHours("2026-12-26"))
        assertEquals(2, centralEuropeanUtcOffsetHours("2027-03-28"))
        assertEquals(1, centralEuropeanUtcOffsetHours("2027-10-31"))
        assertEquals(1, centralEuropeanUtcOffsetHours("not a date"))
    }

    private fun FoehnPlace.day(month: Int, hours: List<FoehnRuleHour>): FoehnDayLevels {
        val offset = if (month in 4..10) SUMMER_OFFSET else 1
        return day(FoehnDayInput(month, dayIndex = 0, utcOffsetHours = offset), hours)
    }

    /** South foehn: [differenceHpa] south minus north all day. */
    private fun northFoehn(differenceHpa: Double) = listOf(hour(NOON, south = differenceHpa))

    /** North foehn: the north point [differenceHpa] above the south point, with [humidity] at the south point. */
    private fun northWind(differenceHpa: Double, humidity: Double?, sector: FoehnSector = FoehnSector.TYROL) =
        listOf(hour(NOON, south = -differenceHpa, humidity = humidity, sector = sector))

    private fun hour(
        hour: Int,
        south: Double?,
        humidity: Double? = null,
        sector: FoehnSector = FoehnSector.TYROL,
    ): FoehnRuleHour {
        val pressure = buildMap {
            put(sector.north.name, BASE_HPA)
            if (south != null) put(sector.south.name, BASE_HPA + south)
        }
        val humidities = buildMap { if (humidity != null) put(sector.south.name, humidity) }
        return FoehnRuleHour(hour, FoehnPointValues(pressure, humidities))
    }

    private fun place(zone: FoehnZone, sector: FoehnSector = FoehnSector.TYROL) = FoehnPlace(
        sector = sector,
        ridge = RidgePosition(zone.side, distanceKm = 30.0),
        zone = zone,
        inWesternException = zone == FoehnZone.NORTH_WEST,
    )

    private companion object {
        const val NOON = 12
        const val JANUARY = 1
        const val MARCH = 3
        const val JUNE = 6
        const val SUMMER_OFFSET = 2
        const val BASE_HPA = 1_010.0
        val BOLZANO = FoehnSector.TYROL.south
        val INNSBRUCK = FoehnSector.TYROL.north
        val LUGANO = FoehnSector.SWISS.south
        val ZURICH = FoehnSector.SWISS.north
    }
}
