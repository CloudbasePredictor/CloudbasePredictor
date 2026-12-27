package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.hasRequiredForecastWindow
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.WeatherCode
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Recorded `meteofrance_arome_france_hd` response for Innsbruck (2026-12-21), reduced to five
 * hours per day and a few representative null fields. Open-Meteo returns daily `weather_code`
 * and all pressure-level, radiation and sunshine fields as null for this model. The app asked for it before AROME
 * Seamless, and forecasts saved then are still shown.
 */
class AromeHdForecastOutcomeTest {
    @Test
    fun aromeHdResponseWithNullDailyWeatherCodesBuildsReadyForecast() {
        val response = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
            .decodeFromString<OpenMeteoHourlyForecastResponse>(AROME_HD_RESPONSE)
        val data = response.toHourlyForecastData()

        assertEquals(listOf("2026-12-21", "2026-12-22"), data.dailyForecasts.map { it.date })
        assertEquals(List(2) { WeatherCode.UNKNOWN }, data.dailyForecasts.map { it.weatherCode })
        assertTrue(data.hasRequiredForecastWindow(forecastDays = 2))

        val place = SavedPlace.fromCoordinates(data.latitude, data.longitude).copy(name = "Innsbruck")
        for (dayIndex in data.dailyForecasts.indices) {
            val state = buildForecastReadyUiState(
                ForecastRenderInput(
                    hourlyData = data,
                    place = place,
                    requestedModel = ForecastModel.METEOFRANCE_AROME,
                    selectedForecastMode = ForecastMode.THERMIC,
                    selectedDayIndex = dayIndex,
                    fetchedAtMillis = 1_766_300_000_000L,
                ),
            )

            assertEquals(dayIndex, state.selectedDayIndex)
            assertTrue(state.thermicChart.timeSlots.isNotEmpty())
            assertTrue(state.windChart.hours.isNotEmpty())
            assertTrue(state.cloudChart.hours.isNotEmpty())

            // No level and no radiation is no forecast of a day without thermals, wind and sun.
            assertTrue(state.thermicChart.isDataMissing)
            assertEquals(state.thermicChart.timeSlots, state.thermicChart.missingTimeSlots)
            assertTrue(state.stuveChart.isDataMissing)
            assertTrue(state.windChart.isDataMissing)
            assertTrue(state.windChart.surfaceWind.all { it.speedKmh != null })
            assertTrue(state.cloudChart.isRadiationMissing)
            assertTrue(state.cloudChart.isSunshineMissing)
            assertFalse(state.cloudChart.areLayersMissing)
            assertFalse(state.cloudChart.isRainMissing)
        }
    }
}

private val AROME_HD_RESPONSE = """
    {"latitude": 47.27, "longitude": 11.4, "elevation": 580.0, "utc_offset_seconds": 3600,
     "timezone": "Europe/Vienna",
     "daily": {"time": ["2026-12-21", "2026-12-22"], "temperature_2m_max": [5.7, 8.0],
       "temperature_2m_min": [1.9, -0.5], "weather_code": [null, null]},
     "hourly": {
       "time": ["2026-12-21T06:00", "2026-12-21T09:00", "2026-12-21T12:00", "2026-12-21T15:00",
         "2026-12-21T18:00", "2026-12-22T06:00", "2026-12-22T09:00", "2026-12-22T12:00",
         "2026-12-22T15:00", "2026-12-22T18:00"],
       "temperature_2m": [3.1, 4.0, 4.9, 5.5, 3.4, 0.6, -0.5, 6.1, 8.0, 3.8],
       "dew_point_2m": [1.0, 2.1, 2.8, 2.5, 1.1, 0.6, -0.8, -0.6, -1.1, -4.0],
       "cloud_cover_low": [100, 100, 98, 89, 75, 100, 81, 0, 0, 0],
       "cloud_cover_mid": [100, 100, 100, 100, 100, 0, 0, 0, 0, 0],
       "cloud_cover_high": [100, 100, 100, 100, 100, 0, 0, 0, 0, 0],
       "precipitation": [0.0, 1.1, 0.1, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0],
       "precipitation_probability": [null, null, null, null, null, null, null, null, null, null],
       "wind_speed_10m": [3.6, 5.4, 1.0, 3.1, 2.4, 2.5, 2.5, 2.9, 1.1, 1.8],
       "wind_direction_10m": [315, 274, 225, 69, 297, 360, 352, 210, 360, 323],
       "cape": [10.0, 10.0, 0.0, 0.0, 20.0, 0.0, 0.0, 0.0, 0.0, 0.0],
       "surface_pressure": [null, null, null, null, null, null, null, null, null, null],
       "shortwave_radiation": [null, null, null, null, null, null, null, null, null, null],
       "sunshine_duration": [null, null, null, null, null, null, null, null, null, null],
       "is_day": [0, 1, 1, 1, 0, 0, 1, 1, 1, 0],
       "temperature_850hPa": [null, null, null, null, null, null, null, null, null, null],
       "dew_point_850hPa": [null, null, null, null, null, null, null, null, null, null],
       "wind_speed_850hPa": [null, null, null, null, null, null, null, null, null, null],
       "wind_direction_850hPa": [null, null, null, null, null, null, null, null, null, null],
       "geopotential_height_850hPa": [null, null, null, null, null, null, null, null, null, null]}}
""".trimIndent()
