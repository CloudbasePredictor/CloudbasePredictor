package com.cloudbasepredictor.livebackend

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.remote.GeoPoint
import com.cloudbasepredictor.data.remote.OpenMeteoApi
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.OpenMeteoPressureResponse
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.forecastHorizonDays
import java.io.IOException
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Live check (real Open-Meteo API, one request for each of these models) of the values the app does not ask a model
 * for: the models still deliver none of them, and nothing the app asks for is always empty.
 */
@RunWith(AndroidJUnit4::class)
class MissingForecastValuesLiveBackendTest {
    @Test
    fun theModelsStillLackWhatTheAppLeavesOut() {
        val all = namesAskedOf(ForecastModel.BEST_MATCH)
        for (model in ForecastModel.entries.filter { namesAskedOf(it) != all }) {
            val hourly = ask(model, all).getJSONObject("hourly")
            val empty = all.filter { name ->
                val values = hourly.getJSONArray(name)
                (0 until values.length()).all { values.isNull(it) }
            }

            assertEquals(model.displayName, (all - namesAskedOf(model)).sorted(), empty.sorted())
        }
    }

    /** What the data source of the app asks for, taken from its request without sending it. */
    private fun namesAskedOf(model: ForecastModel): List<String> {
        var names = emptyList<String>()
        val api = object : OpenMeteoApi {
            override suspend fun getHourlyForecast(
                latitude: Double,
                longitude: Double,
                hourly: String,
                daily: String,
                forecastDays: Int,
                timezone: String,
                models: String?,
            ): OpenMeteoHourlyForecastResponse {
                names = hourly.split(',')
                throw IOException("Not sent")
            }

            override suspend fun getSeaLevelPressure(
                points: List<GeoPoint>,
                model: String,
                forecastDays: Int,
                timezone: String,
                withHumidity: Boolean,
                withTemperature: Boolean,
            ): List<OpenMeteoPressureResponse> = throw IOException("Unused")
        }
        try {
            runBlocking { OpenMeteoRemoteDataSource(api).getHourlyForecast(LATITUDE, LONGITUDE, model) }
        } catch (_: IOException) {
            // Expected: the names are all this is for.
        }
        return names
    }

    private fun ask(model: ForecastModel, hourly: List<String>): JSONObject {
        val query = mapOf(
            "latitude" to LATITUDE,
            "longitude" to LONGITUDE,
            "hourly" to hourly.joinToString(","),
            "forecast_days" to model.forecastHorizonDays,
            "models" to model.apiName,
        ).entries.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode("$value", "UTF-8")}" }
        return JSONObject(URL("https://api.open-meteo.com/v1/forecast?$query").readText())
    }

    private companion object {
        /** Innsbruck: ICON delivers the convective inhibition there, which differs by region. */
        const val LATITUDE = 47.2692
        const val LONGITUDE = 11.4041
    }
}
