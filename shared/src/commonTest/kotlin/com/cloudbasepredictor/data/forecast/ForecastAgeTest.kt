package com.cloudbasepredictor.data.forecast

import kotlin.test.Test
import kotlin.test.assertEquals

class ForecastAgeTest {
    @Test
    fun ageIsShownInMinutesThenHoursThenDaysFrom48Hours() {
        val minute = 60_000L
        val hour = 60 * minute
        val expected = mapOf(
            // A clock that was set back must not show a negative age.
            -hour to ForecastAge(1, ForecastAgeUnit.MINUTES),
            0L to ForecastAge(1, ForecastAgeUnit.MINUTES),
            hour - 1 to ForecastAge(59, ForecastAgeUnit.MINUTES),
            hour to ForecastAge(1, ForecastAgeUnit.HOURS),
            48 * hour - 1 to ForecastAge(47, ForecastAgeUnit.HOURS),
            48 * hour to ForecastAge(2, ForecastAgeUnit.DAYS),
            72 * hour to ForecastAge(3, ForecastAgeUnit.DAYS),
        )

        assertEquals(expected, expected.mapValues { (age, _) -> forecastAge(1_000_000 * hour, 1_000_000 * hour + age) })
    }
}
