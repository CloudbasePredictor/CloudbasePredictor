package com.cloudbasepredictor.domain.foehn

import com.cloudbasepredictor.domain.foehn.FoehnSignal.LIKELY
import com.cloudbasepredictor.domain.foehn.FoehnSignal.NONE
import com.cloudbasepredictor.domain.foehn.FoehnSignal.NO_DATA
import com.cloudbasepredictor.domain.foehn.FoehnSignal.POSSIBLE
import com.cloudbasepredictor.domain.foehn.FoehnSignal.STRONG
import com.cloudbasepredictor.domain.foehn.TyrolFoehnPoints.BOLZANO
import com.cloudbasepredictor.domain.foehn.TyrolFoehnPoints.BRENNER
import com.cloudbasepredictor.domain.foehn.TyrolFoehnPoints.INNSBRUCK
import com.cloudbasepredictor.domain.foehn.TyrolFoehnPoints.LANDECK
import com.cloudbasepredictor.domain.foehn.TyrolFoehnPoints.MERANO
import com.cloudbasepredictor.domain.foehn.TyrolFoehnPoints.PATSCHERKOFEL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Places as in [FoehnRegionTest]: town centres or summits from Wikipedia, rounded to about 100 m. */
class TyrolFoehnRuleTest {

    // North of the ridge, south foehn by Bolzano - Innsbruck.

    @Test
    fun northRidge_possibleFromThePressureAndLikelyWithAGust() {
        val place = tyrolPlace(RidgeSide.NORTH, 10.0)
        assertEquals(FoehnZone.TYROL_NORTH_RIDGE, place.zone)
        listOf(JANUARY, JULY).forEach { month ->
            assertEquals(NONE, place.signal(north(0.99, month, gust = 50.0)), "month $month")
            assertEquals(LIKELY, place.signal(north(1.0, month, gust = 20.0)), "month $month")
            assertEquals(NONE, place.signal(north(1.99, month, gust = 19.9)), "month $month")
            assertEquals(POSSIBLE, place.signal(north(2.0, month, gust = 19.9)), "month $month")
            assertEquals(LIKELY, place.signal(north(5.99, month, gust = 30.0)), "month $month")
            assertEquals(STRONG, place.signal(north(6.0, month, gust = 0.0)), "month $month")
        }
    }

    @Test
    fun northValley_likelyOnlyWithoutColdAirInTheValley() {
        val place = tyrolPlace(RidgeSide.NORTH, 40.0)
        assertEquals(FoehnZone.TYROL_NORTH_VALLEY, place.zone)
        listOf(DECEMBER, APRIL, AUGUST, OCTOBER).forEach { month ->
            assertEquals(NONE, place.signal(north(1.99, month, brennerMinusInnsbruckK = 0.0)), "month $month")
            assertEquals(LIKELY, place.signal(north(2.0, month, brennerMinusInnsbruckK = 3.0)), "month $month")
            assertEquals(POSSIBLE, place.signal(north(2.0, month, brennerMinusInnsbruckK = 3.01)), "month $month")
            assertEquals(STRONG, place.signal(north(6.0, month, brennerMinusInnsbruckK = 8.0)), "month $month")
        }
    }

    @Test
    fun northOfTheRidge_everyHourOfTheFirstVersionKeepsALevel() {
        // The first version: none below 2 hPa, likely from 2, strong from 6, up to 65 km.
        val terms = listOf(null, 0.0, 40.0).flatMap { gust -> listOf(null, -2.0, 10.0).map { gust to it } }
        listOf(5.0, 15.0, 30.0, 65.0).forEach { km ->
            val place = tyrolPlace(RidgeSide.NORTH, km)
            val firstVersion = place.copy(sector = FoehnSector.SWISS, zone = FoehnZone.NORTH_NEAR)
            (0..120).map { it / 10.0 }.forEach { d ->
                val first = PressureDifferenceFoehnRule.signal(firstVersion, FoehnHourInput(d, JANUARY, dayIndex = 0))
                val signals = terms.map { (gust, theta) ->
                    place.signal(north(d, JANUARY, gust = gust, brennerMinusInnsbruckK = theta))
                }
                if (first != NONE) assertTrue(signals.all { it.isShownLevel }, "$km km, D $d: $signals")
                if (first == STRONG) assertTrue(signals.all { it == STRONG }, "$km km, D $d")
            }
        }
    }

    private val FoehnSignal.isShownLevel: Boolean get() = this == POSSIBLE || this == LIKELY || this == STRONG

    @Test
    fun bavarianMountainsKeepTheFirstVersion() {
        val brauneck = assertNotNull(FoehnRegion.locate(47.6656, 11.5214))
        assertEquals(FoehnZone.NORTH_FAR, brauneck.zone)
        listOf(66.0, 75.0, 85.0).forEach { km ->
            val place = tyrolPlace(RidgeSide.NORTH, km)
            assertEquals(FoehnZone.NORTH_FAR, place.zone)
            (0..100).map { it / 10.0 }.forEach { d ->
                listOf(JANUARY, JULY).forEach { month ->
                    val hour = north(d, month, gust = 50.0, brennerMinusInnsbruckK = 0.0)
                    assertEquals(PressureDifferenceFoehnRule.signal(place, hour), place.signal(hour), "$km km, D $d")
                }
            }
        }
        val chart = brauneck.chart(FoehnDayInput(JANUARY, dayIndex = 0))
        assertEquals(listOf(2.0, 4.0, 8.0), listOf(chart.possibleHpa, chart.likelyHpa, chart.strongHpa))
    }

    // South of the ridge, north foehn.

    @Test
    fun southRidge_octoberToMarchOnly_landeckMinusMeranoAndDryAir() {
        val place = tyrolPlace(RidgeSide.SOUTH, 10.0)
        assertEquals(FoehnZone.TYROL_SOUTH_RIDGE, place.zone)
        listOf(OCTOBER, DECEMBER, MARCH).forEach { month ->
            assertTrue(place.hasLevels(FoehnDayInput(month, dayIndex = 3)), "month $month")
            (0 until FOEHN_FORECAST_DAYS).forEach { day ->
                assertEquals(LIKELY, place.signal(south(month, day, landeckMinusMerano = 2.5, humidity = 70.0)))
                assertEquals(NONE, place.signal(south(month, day, landeckMinusMerano = 2.49, humidity = 20.0)))
                assertEquals(NONE, place.signal(south(month, day, landeckMinusMerano = 5.0, humidity = 70.1)))
                assertEquals(STRONG, place.signal(south(month, day, landeckMinusMerano = 8.0, humidity = 40.0)))
            }
        }
        // Innsbruck - Bolzano does not count there.
        assertEquals(
            NONE,
            place.signal(south(JANUARY, 0, innsbruckMinusBolzano = 9.0, landeckMinusMerano = 1.0, humidity = 30.0)),
        )
    }

    @Test
    fun noLevelWithin15KmSouthOfTheRidgeFromAprilToSeptember() {
        listOf(0.0, 7.0, 15.0).forEach { km ->
            val place = tyrolPlace(RidgeSide.SOUTH, km)
            (1..12).forEach { month ->
                (0 until FOEHN_FORECAST_DAYS).forEach { day ->
                    listOf(null, 800.0, 2_000.0).forEach { elevation ->
                        val shown = place.hasLevels(FoehnDayInput(month, day, elevation))
                        val expected = month !in 4..9 && (elevation == null || elevation < 1_550.0 || day < 2)
                        assertEquals(expected, shown, "$km km, month $month, day $day, $elevation m")
                    }
                }
            }
        }
        assertTrue(tyrolPlace(RidgeSide.SOUTH, 15.01).hasLevels(FoehnDayInput(JULY, dayIndex = 0)))
    }

    @Test
    fun sterzingInJulyHasNoLevel() {
        val sterzing = assertNotNull(FoehnRegion.locate(46.8967, 11.4306))
        assertEquals(FoehnZone.TYROL_SOUTH_RIDGE, sterzing.zone)
        assertFalse(sterzing.hasLevels(FoehnDayInput(JULY, dayIndex = 0, placeElevationM = 948.0)))
        assertTrue(sterzing.hasLevels(FoehnDayInput(JANUARY, dayIndex = 0, placeElevationM = 948.0)))
    }

    @Test
    fun southValley_todayAndTomorrowWithAGust_laterDaysByThePressureWithAWinterLimit() {
        val place = tyrolPlace(RidgeSide.SOUTH, 25.0)
        assertEquals(FoehnZone.TYROL_SOUTH_VALLEY, place.zone)
        listOf(JANUARY, APRIL, JULY, OCTOBER).forEach { month ->
            listOf(0, 1).forEach { day ->
                assertEquals(LIKELY, place.signal(south(month, day, innsbruckMinusBolzano = 3.5, gust = 15.0)))
                assertEquals(NONE, place.signal(south(month, day, innsbruckMinusBolzano = 3.49, gust = 50.0)))
                assertEquals(NONE, place.signal(south(month, day, innsbruckMinusBolzano = 6.0, gust = 14.9)))
            }
        }
        listOf(2, 3, 4).forEach { day ->
            assertEquals(LIKELY, place.signal(south(JULY, day, innsbruckMinusBolzano = 3.5, gust = 0.0)))
            assertEquals(NONE, place.signal(south(DECEMBER, day, innsbruckMinusBolzano = 4.49, gust = 50.0)))
            assertEquals(LIKELY, place.signal(south(FEBRUARY, day, innsbruckMinusBolzano = 4.5)))
            assertEquals(LIKELY, place.signal(south(MARCH, day, innsbruckMinusBolzano = 3.5)))
        }
        assertEquals(STRONG, place.signal(south(JULY, 0, innsbruckMinusBolzano = 8.0, gust = 30.0)))
    }

    @Test
    fun southFar_todayAndTomorrowWithAMixedAtmosphere_laterDaysByThePressure() {
        val place = tyrolPlace(RidgeSide.SOUTH, 50.0)
        assertEquals(FoehnZone.TYROL_SOUTH_FAR, place.zone)
        listOf(JANUARY, JULY).forEach { month ->
            listOf(0, 1).forEach { day ->
                assertEquals(
                    LIKELY,
                    place.signal(south(month, day, innsbruckMinusBolzano = 4.0, patscherkofelMinusBolzanoK = 1.0)),
                )
                assertEquals(
                    NONE,
                    place.signal(south(month, day, innsbruckMinusBolzano = 4.0, patscherkofelMinusBolzanoK = 1.01)),
                )
                assertEquals(
                    NONE,
                    place.signal(south(month, day, innsbruckMinusBolzano = 3.99, patscherkofelMinusBolzanoK = -3.0)),
                )
            }
            listOf(2, 3, 4).forEach { day ->
                assertEquals(NONE, place.signal(south(month, day, innsbruckMinusBolzano = 4.49)))
                assertEquals(
                    LIKELY,
                    place.signal(south(month, day, innsbruckMinusBolzano = 4.5, patscherkofelMinusBolzanoK = 9.0)),
                )
            }
        }
    }

    @Test
    fun pusterValley_thePressureAloneWithAWinterLimit() {
        val bruneck = assertNotNull(FoehnRegion.locate(46.7966, 11.9375))
        assertEquals(FoehnZone.TYROL_PUSTER, bruneck.zone)
        (0 until FOEHN_FORECAST_DAYS).forEach { day ->
            assertEquals(LIKELY, bruneck.signal(south(JULY, day, innsbruckMinusBolzano = 3.5)))
            assertEquals(NONE, bruneck.signal(south(JULY, day, innsbruckMinusBolzano = 3.49)))
            assertEquals(NONE, bruneck.signal(south(NOVEMBER, day, innsbruckMinusBolzano = 4.49)))
            assertEquals(LIKELY, bruneck.signal(south(NOVEMBER, day, innsbruckMinusBolzano = 4.5)))
            assertEquals(STRONG, bruneck.signal(south(NOVEMBER, day, innsbruckMinusBolzano = 8.0)))
        }
    }

    @Test
    fun launchHeight_gustAndNorthWindTodayAndTomorrowOnly() {
        val near = tyrolPlace(RidgeSide.SOUTH, 10.0)
        val far = tyrolPlace(RidgeSide.SOUTH, 30.0)
        val puster = tyrolPlace(RidgeSide.SOUTH, 30.0).copy(zone = FoehnZone.TYROL_PUSTER)
        val high = 1_550.0
        listOf(0, 1).forEach { day ->
            assertEquals(LIKELY, near.signal(south(JANUARY, day, gust = 35.0, direction = 0.0, elevation = high)))
            assertEquals(NONE, near.signal(south(JANUARY, day, gust = 34.9, direction = 0.0, elevation = high)))
            listOf(far, puster).forEach { place ->
                assertEquals(NONE, place.signal(south(JULY, day, gust = 39.9, direction = 0.0, elevation = high)))
                assertEquals(LIKELY, place.signal(south(JULY, day, gust = 40.0, direction = 270.0, elevation = high)))
                assertEquals(LIKELY, place.signal(south(JULY, day, gust = 40.0, direction = 90.0, elevation = high)))
                assertEquals(NONE, place.signal(south(JULY, day, gust = 60.0, direction = 180.0, elevation = high)))
                assertEquals(NONE, place.signal(south(JULY, day, gust = 60.0, direction = 269.0, elevation = high)))
                assertEquals(
                    STRONG,
                    place.signal(
                        south(JULY, day, innsbruckMinusBolzano = 8.0, gust = 40.0, direction = 350.0, elevation = high),
                    ),
                )
                // The valley rule does not count at launch height.
                assertEquals(
                    NONE,
                    place.signal(south(JULY, day, innsbruckMinusBolzano = 9.0, gust = 20.0, elevation = high)),
                )
            }
        }
        listOf(2, 3, 4).forEach { day ->
            assertFalse(far.hasLevels(FoehnDayInput(JULY, day, high)), "day $day")
            assertTrue(far.hasLevels(FoehnDayInput(JULY, day, high - 1)), "day $day in the valley")
        }
    }

    @Test
    fun bolzanoAndMeranoGetALevel() {
        val bolzano = assertNotNull(FoehnRegion.locate(46.4983, 11.3548))
        val merano = assertNotNull(FoehnRegion.locate(46.6713, 11.1525))
        assertEquals(
            LIKELY,
            bolzano.signal(
                south(JANUARY, 0, innsbruckMinusBolzano = 5.0, patscherkofelMinusBolzanoK = 0.0, elevation = 262.0),
            ),
        )
        assertEquals(
            LIKELY,
            merano.signal(south(MARCH, 1, innsbruckMinusBolzano = 4.0, gust = 30.0, elevation = 325.0)),
        )
        assertEquals(STRONG, merano.signal(south(MARCH, 3, innsbruckMinusBolzano = 9.0, elevation = 325.0)))
    }

    @Test
    fun aMissingValueIsNoDataWhereItDecides() {
        val ridgeNorth = tyrolPlace(RidgeSide.NORTH, 10.0)
        val valleyNorth = tyrolPlace(RidgeSide.NORTH, 30.0)
        assertEquals(NO_DATA, ridgeNorth.signal(north(null, JANUARY, gust = 30.0)))
        assertEquals(NO_DATA, ridgeNorth.signal(north(1.5, JANUARY, gust = null)), "likely or none")
        assertEquals(POSSIBLE, ridgeNorth.signal(north(2.5, JANUARY, gust = null)), "at least possible")
        assertEquals(NONE, ridgeNorth.signal(north(0.5, JANUARY, gust = null)))
        assertEquals(POSSIBLE, valleyNorth.signal(north(2.5, JANUARY, brennerMinusInnsbruckK = null)))
        assertEquals(NO_DATA, valleyNorth.signal(north(Double.NaN, JANUARY)))

        val cases = listOf(
            tyrolPlace(RidgeSide.SOUTH, 10.0) to south(JANUARY, 0, landeckMinusMerano = 4.0),
            tyrolPlace(RidgeSide.SOUTH, 25.0) to south(JANUARY, 0, innsbruckMinusBolzano = 5.0),
            tyrolPlace(RidgeSide.SOUTH, 50.0) to south(JANUARY, 0, innsbruckMinusBolzano = 5.0),
            tyrolPlace(RidgeSide.SOUTH, 25.0) to south(JANUARY, 0, gust = 50.0, elevation = 2_000.0),
            tyrolPlace(RidgeSide.SOUTH, 25.0) to south(JANUARY, 0, direction = 0.0, elevation = 2_000.0),
            tyrolPlace(RidgeSide.SOUTH, 25.0) to south(JANUARY, 3),
            tyrolPlace(RidgeSide.SOUTH, 10.0) to south(JANUARY, 0, humidity = 30.0),
            // Without a height the rule cannot tell a valley from a launch, whatever the other values say.
            tyrolPlace(RidgeSide.SOUTH, 25.0) to south(
                JANUARY,
                0,
                innsbruckMinusBolzano = 9.0,
                gust = 50.0,
                direction = 0.0,
                elevation = null,
            ),
            tyrolPlace(RidgeSide.SOUTH, 50.0) to south(JANUARY, 3, innsbruckMinusBolzano = 1.0, elevation = null),
        )
        cases.forEach { (place, hour) -> assertEquals(NO_DATA, place.signal(hour), "${place.zone} $hour") }
        // A value below the limit decides without the other.
        assertEquals(NONE, tyrolPlace(RidgeSide.SOUTH, 25.0).signal(south(JANUARY, 0, innsbruckMinusBolzano = 1.0)))
    }

    @Test
    fun theSheetShowsThePairOfTheZoneWithItsLimits() {
        val day = FoehnDayInput(JANUARY, dayIndex = 0)
        val ridgeSouth = tyrolPlace(RidgeSide.SOUTH, 10.0).chart(day)
        assertEquals(MERANO to LANDECK, ridgeSouth.south to ridgeSouth.north)
        assertEquals(listOf(null, 2.5, 8.0), listOf(ridgeSouth.possibleHpa, ridgeSouth.likelyHpa, ridgeSouth.strongHpa))
        val far = tyrolPlace(RidgeSide.SOUTH, 50.0)
        assertEquals(BOLZANO to INNSBRUCK, far.chart(day).let { it.south to it.north })
        assertEquals(4.0, far.chart(day).likelyHpa)
        assertEquals(4.5, far.chart(FoehnDayInput(JANUARY, dayIndex = 2)).likelyHpa)
        val launch = far.chart(FoehnDayInput(JANUARY, 0, placeElevationM = 2_000.0))
        assertEquals(listOf(null, null, 8.0), listOf(launch.possibleHpa, launch.likelyHpa, launch.strongHpa))
        val north = tyrolPlace(RidgeSide.NORTH, 30.0).chart(day)
        assertEquals(listOf(2.0, null, 6.0), listOf(north.possibleHpa, north.likelyHpa, north.strongHpa))
    }

    @Test
    fun theSectorAsksForTheSixPointsWithTemperatures() {
        assertEquals(
            listOf(BOLZANO, INNSBRUCK, BRENNER, PATSCHERKOFEL, LANDECK, MERANO),
            FoehnSector.TYROL.points,
        )
        assertTrue(FoehnSector.TYROL.needsTemperature)
        assertEquals(2, FoehnSector.SWISS.points.size)
        assertFalse(FoehnSector.SWISS.needsTemperature)
    }

    private fun tyrolPlace(side: RidgeSide, km: Double): FoehnPlace {
        val ridge = RidgePosition(side, km)
        return FoehnPlace(FoehnSector.TYROL, ridge, FoehnRegion.tyrolZoneOf(ridge, inPusterValley = false), false)
    }

    /** An hour north of the ridge: D = Bolzano - Innsbruck, the gust at the place and the theta difference. */
    private fun north(
        d: Double?,
        month: Int,
        gust: Double? = null,
        brennerMinusInnsbruckK: Double? = null,
    ) = FoehnHourInput(
        pressureDifferenceHpa = d,
        month = month,
        dayIndex = 0,
        points = FoehnPointValues(
            potentialTemperatureK = buildMap {
                put(INNSBRUCK.name, 280.0)
                if (brennerMinusInnsbruckK != null) put(BRENNER.name, 280.0 + brennerMinusInnsbruckK)
            },
        ),
        placeHour = FoehnPlaceHour(gustKmh = gust),
    )

    /** An hour south of the ridge, with the differences towards the place and the weather at the place. */
    @Suppress("LongParameterList")
    private fun south(
        month: Int,
        day: Int,
        innsbruckMinusBolzano: Double? = null,
        landeckMinusMerano: Double? = null,
        patscherkofelMinusBolzanoK: Double? = null,
        gust: Double? = null,
        humidity: Double? = null,
        direction: Double? = null,
        elevation: Double? = VALLEY_M,
    ): FoehnHourInput {
        val pressure = buildMap {
            if (innsbruckMinusBolzano != null) {
                put(BOLZANO.name, 1_010.0)
                put(INNSBRUCK.name, 1_010.0 + innsbruckMinusBolzano)
            }
            if (landeckMinusMerano != null) {
                put(MERANO.name, 1_010.0)
                put(LANDECK.name, 1_010.0 + landeckMinusMerano)
            }
        }
        val theta = buildMap {
            if (patscherkofelMinusBolzanoK != null) {
                put(BOLZANO.name, 285.0)
                put(PATSCHERKOFEL.name, 285.0 + patscherkofelMinusBolzanoK)
            }
        }
        return FoehnHourInput(
            pressureDifferenceHpa = innsbruckMinusBolzano?.let { -it },
            month = month,
            dayIndex = day,
            points = FoehnPointValues(pressure, theta),
            placeHour = FoehnPlaceHour(
                gustKmh = gust,
                relativeHumidityPercent = humidity,
                windDirectionDeg = direction,
            ),
            placeElevationM = elevation,
        )
    }

    private companion object {
        const val VALLEY_M = 500.0
        const val JANUARY = 1
        const val FEBRUARY = 2
        const val MARCH = 3
        const val APRIL = 4
        const val JULY = 7
        const val AUGUST = 8
        const val OCTOBER = 10
        const val NOVEMBER = 11
        const val DECEMBER = 12
    }
}
