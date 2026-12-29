package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ForecastMapDistanceTest {
    private val munich = ForecastMapLocation(48.1372, 11.5756)

    @Test
    fun farPlaces_areAsFarAsOverTheGlobe() {
        assertKilometers(9_369.2, munich, ForecastMapLocation(35.6762, 139.6503))
        assertKilometers(8_343.2, munich, ForecastMapLocation(49.2827, -123.1207))
        // Over the pole, and to the other side of the globe.
        assertKilometers(2_223.9, ForecastMapLocation(80.0, 0.0), ForecastMapLocation(80.0, 180.0))
        assertKilometers(20_015.1, ForecastMapLocation(0.0, 0.0), ForecastMapLocation(0.0, 180.0))
    }

    @Test
    fun nearPlaces_keepTheirDistance() {
        // 200 m, the least move of the map that the forecast follows, to the north and to the east.
        val north = forecastMapDistanceMeters(munich, munich.copy(latitude = munich.latitude + 0.001798643))
        val east = forecastMapDistanceMeters(munich, munich.copy(longitude = munich.longitude + 0.0026952056))
        assertEquals(200.0, north, absoluteTolerance = 0.001)
        assertEquals(200.0, east, absoluteTolerance = 0.001)
        assertEquals(0.0, forecastMapDistanceMeters(munich, munich))
        // Over the 180th meridian.
        val fiji = ForecastMapLocation(-17.0, 179.999)
        assertEquals(212.7, forecastMapDistanceMeters(fiji, fiji.copy(longitude = -179.999)), absoluteTolerance = 0.1)
    }

    private fun assertKilometers(expected: Double, first: ForecastMapLocation, second: ForecastMapLocation) =
        assertEquals(expected, forecastMapDistanceMeters(first, second) / 1_000, absoluteTolerance = expected * 0.0001)
}
