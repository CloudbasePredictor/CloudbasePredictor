package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.WeatherCode
import com.cloudbasepredictor.model.WeatherCondition
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class OpenMeteoForecastResponseTest {
    @Test
    fun keepsDailyTemperaturesWhenWeatherCodesAreNull() {
        val response = Json.decodeFromString<OpenMeteoForecastResponse>(
            """
            {
                "daily": {
                    "time": ["2026-07-11", "2026-07-12"],
                    "temperature_2m_max": [18.0, 19.0],
                    "temperature_2m_min": [9.0, 10.0],
                    "weather_code": [null, null]
                }
            }
            """.trimIndent(),
        )

        val days = response.toDomainModels()

        assertEquals(listOf("2026-07-11", "2026-07-12"), days.map { it.date })
        assertEquals(listOf(18.0, 19.0), days.map { it.maxTemperatureCelsius })
        assertEquals(listOf(9.0, 10.0), days.map { it.minTemperatureCelsius })
        assertEquals(List(2) { WeatherCondition.UNKNOWN }, days.map { WeatherCode.condition(it.weatherCode) })
    }
}
