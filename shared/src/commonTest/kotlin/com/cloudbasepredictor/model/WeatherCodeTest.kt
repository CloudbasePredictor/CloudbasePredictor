package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals

class WeatherCodeTest {
    @Test
    fun present_returnsClearSkyForCodeZero() {
        val presentation = WeatherCode.present(0)

        assertEquals(WeatherCondition.CLEAR_SKY, WeatherCode.condition(0))
        assertEquals("Clear sky", presentation.label)
        assertEquals("Clear", presentation.shortLabel)
    }

    @Test
    fun condition_tellsClearPartlyCloudyAndOvercastSkiesApart() {
        assertEquals(
            listOf(
                WeatherCondition.CLEAR_SKY,
                WeatherCondition.PARTLY_CLOUDY,
                WeatherCondition.PARTLY_CLOUDY,
                WeatherCondition.OVERCAST,
            ),
            (0..3).map(WeatherCode::condition),
        )
        assertEquals("Overcast", WeatherCode.present(3).label)
    }

    @Test
    fun present_returnsCloudyForGroupedCloudCodes() {
        val presentation = WeatherCode.present(2)

        assertEquals(WeatherCondition.PARTLY_CLOUDY, WeatherCode.condition(2))
        assertEquals("Partly cloudy", presentation.label)
        assertEquals("Cloudy", presentation.shortLabel)
    }

    @Test
    fun present_returnsUnknownForUnsupportedCode() {
        val presentation = WeatherCode.present(777)

        assertEquals(WeatherCondition.UNKNOWN, WeatherCode.condition(777))
        assertEquals("Unknown weather", presentation.label)
        assertEquals("Unknown", presentation.shortLabel)
    }
}
