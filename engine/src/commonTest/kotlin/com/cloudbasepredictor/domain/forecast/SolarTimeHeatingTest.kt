package com.cloudbasepredictor.domain.forecast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SolarTimeHeatingTest {

    @Test
    fun solarHour_followsLongitudeAndUtcOffset() {
        // Expected label of solar noon: 12 h + whole hours of the UTC offset - longitude / 15.
        val places = listOf(
            Place("Brauneck, summer time", 11.5, offsetHours = 2.0, solarNoonClock = 13.2333),
            Place("Brauneck, winter time", 11.5, offsetHours = 1.0, solarNoonClock = 12.2333),
            Place("Kashgar, late noon", 75.99, offsetHours = 8.0, solarNoonClock = 14.934),
            Place("Vladivostok in UTC+8, early noon", 131.9, offsetHours = 8.0, solarNoonClock = 11.2067),
            Place("Bir, half-hour zone", 76.72, offsetHours = 5.5, solarNoonClock = 11.8853),
            Place("Nepal, 45-minute zone", 83.95, offsetHours = 5.75, solarNoonClock = 11.4033),
            Place("St John's, UTC-3:30", -52.71, offsetHours = -3.5, solarNoonClock = 12.514),
            Place("Marquesas, UTC-9:30", -140.1, offsetHours = -9.5, solarNoonClock = 12.34),
            Place("Fiji, west of the date line", 178.0, offsetHours = 12.0, solarNoonClock = 12.1333),
            Place("Samoa, east of the date line", -171.8, offsetHours = 13.0, solarNoonClock = 12.4533),
            Place("Kiritimati, UTC+14", -157.4, offsetHours = 14.0, solarNoonClock = 12.4933),
            Place("Baker Island, UTC-12", -176.5, offsetHours = -12.0, solarNoonClock = 11.7667),
        )

        places.forEach { place ->
            val solarHour = place.solarHour(clockHour = 13)

            assertEquals(12.0 + 13.0 - place.solarNoonClock, solarHour.toDouble(), 0.001, place.name)
        }
    }

    @Test
    fun solarHour_wrapsAroundMidnight() {
        assertEquals(23f, solarHourOfDay(clockHour = 0, longitudeDeg = -15.0, utcOffsetSeconds = 0))
        assertEquals(0.5f, solarHourOfDay(clockHour = 23, longitudeDeg = 22.5, utcOffsetSeconds = 0))
    }

    @Test
    fun heating_isStrongestAtSolarNoonAndSymmetricAroundIt() {
        val lateNoon = Place("noon at 15:00", 75.0, offsetHours = 8.0, solarNoonClock = 15.0)
        val earlyNoon = Place("noon at 10:00", 30.0, offsetHours = 0.0, solarNoonClock = 10.0)

        listOf(lateNoon, earlyNoon).forEach { place ->
            val byHour = (0..23).associateWith { heating(sunny(place.solarHour(it))) }
            val noon = place.solarNoonClock.toInt()

            assertEquals(noon, byHour.maxBy { it.value }.key, place.name)
            assertEquals(CLEAR_NOON_HEATING_C, byHour.getValue(noon), 0.001f, place.name)
            for (hours in 1..8) {
                assertEquals(byHour.getValue(noon - hours), byHour.getValue(noon + hours), 0.001f, place.name)
            }
        }
    }

    @Test
    fun heating_stopsSevenHoursFromSolarNoonWhateverTheClockSays() {
        val lateNoon = Place("noon at 15:00", 75.0, offsetHours = 8.0, solarNoonClock = 15.0)

        assertEquals(0f, heating(sunny(lateNoon.solarHour(7))))
        assertTrue(heating(sunny(lateNoon.solarHour(8))) > 0f)
        assertTrue(heating(sunny(lateNoon.solarHour(22))) > 0f)
        assertEquals(0f, heating(sunny(lateNoon.solarHour(23))))
    }

    @Test
    fun heating_keepsItsStrengthWhereSolarNoonIsOneOClock() {
        // The triangle the engine always used, for a place with solar noon at 13:00.
        val place = Place("noon at 13:00", 15.0, offsetHours = 2.0, solarNoonClock = 13.0)
        val factors = mapOf(5 to 0f, 6 to 0.125f, 9 to 0.5f, 13 to 1f, 17 to 0.5f, 20 to 0.125f, 21 to 0f)

        factors.forEach { (clockHour, factor) ->
            val heating = heating(sunny(place.solarHour(clockHour)))

            assertEquals(factor * CLEAR_NOON_HEATING_C, heating, 0.001f, "at $clockHour:00")
        }
    }

    @Test
    fun heating_isZeroWithoutTheSunEvenAtSolarNoon() {
        val polarNight = sunny(solarHour = 12f).copy(shortwaveRadiationWm2 = 0f, isDay = false)

        assertEquals(0f, heating(polarNight))
    }

    @Test
    fun heating_isZeroAtMidnightUnderTheMidnightSun() {
        val midnightSun = sunny(solarHour = 0f).copy(shortwaveRadiationWm2 = 60f)

        assertEquals(0f, heating(midnightSun))
        assertEquals(0f, heating(midnightSun.copy(solarHour = 23.5f)))
    }

    @Test
    fun heating_isUnknownWithoutRadiationOnlyWhileTheSurfaceCanHeat() {
        fun withoutRadiation(solarHour: Float) =
            estimateSurfaceHeating(sunny(solarHour).copy(shortwaveRadiationWm2 = null))

        assertNull(withoutRadiation(solarHour = 12f))
        assertNull(withoutRadiation(solarHour = 19f))
        assertEquals(0f, withoutRadiation(solarHour = 19.1f))
    }

    private fun heating(input: SurfaceHeatingInput): Float = assertNotNull(estimateSurfaceHeating(input))

    private data class Place(
        val name: String,
        val longitude: Double,
        val offsetHours: Double,
        val solarNoonClock: Double,
    ) {
        fun solarHour(clockHour: Int): Float =
            solarHourOfDay(clockHour, longitude, utcOffsetSeconds = (offsetHours * 3600).toInt())
    }

    private fun sunny(solarHour: Float) = SurfaceHeatingInput(
        solarHour = solarHour,
        shortwaveRadiationWm2 = 900f,
        cloudCoverLowPercent = 0f,
        cloudCoverMidPercent = 0f,
        cloudCoverHighPercent = 0f,
        precipitationMm = 0f,
        isDay = true,
    )

    private companion object {
        /** The cap of the estimate, reached at the reference radiation of 900 W/m². */
        const val CLEAR_NOON_HEATING_C = 8f
    }
}
