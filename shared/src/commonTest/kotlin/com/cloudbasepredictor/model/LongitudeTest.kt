package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals

class LongitudeTest {
    @Test
    fun normalizedLongitude_comesBackIntoTheRange() {
        val expected = mapOf(
            180.25 to -179.75,
            190.0 to -170.0,
            -180.25 to 179.75,
            359.5 to -0.5,
            540.5 to -179.5,
            -725.0 to -5.0,
        )

        assertEquals(expected, expected.mapValues { (longitude, _) -> normalizedLongitude(longitude) })
    }

    @Test
    fun normalizedLongitude_leavesTheRangeExactlyAsItIs() {
        val longitudes = listOf(-180.0, -179.9999, -0.1, 0.0, 11.5233, 179.9999, 180.0)

        assertEquals(longitudes, longitudes.map(::normalizedLongitude))
    }
}
