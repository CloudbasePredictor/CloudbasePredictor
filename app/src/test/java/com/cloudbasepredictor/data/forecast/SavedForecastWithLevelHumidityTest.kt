package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.di.NetworkModule
import java.io.File
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Earlier versions saved the humidity and the cloud cover of every pressure level with a forecast. Such a saved
 * forecast still opens, with the same values as the forecast without them.
 */
class SavedForecastWithLevelHumidityTest {
    private val json = NetworkModule.provideJson()

    @Test
    fun aForecastSavedWithHumidityAndCloudCoverOnTheLevelsStillOpens() {
        val current = json.decodeFromString(
            OpenMeteoHourlyForecastResponse.serializer(),
            File("src/fixtures/simulated/brauneck_icon_seamless_20260418.json").readText(),
        ).toHourlyForecastData()
        assertTrue(current.hourlyPoints.all { it.pressureLevels.isNotEmpty() })
        val savedEarlier = withLevelHumidity(json.encodeToString(HourlyForecastData.serializer(), current))

        val saved = ForecastCacheRecord(
            placeId = "brauneck",
            requestedModelApiName = "icon_seamless",
            resolvedModelApiName = "icon_seamless",
            forecastDays = current.dailyForecasts.size,
            hourlyDataJson = savedEarlier,
            fetchedAtMillis = 0,
            nextExpectedUpdateMillis = Long.MAX_VALUE,
        ).toSavedForecast(json)

        assertNotNull("a forecast saved with the old fields still opens", saved)
        assertEquals(current, saved!!.hourlyData)
    }

    /** The same forecast as an earlier version saved it: every level has its humidity and cloud cover. */
    private fun withLevelHumidity(hourlyJson: String): String {
        val root = json.parseToJsonElement(hourlyJson).jsonObject
        val points = root.getValue("hourlyPoints").jsonArray.map { point ->
            val levels = point.jsonObject.getValue("pressureLevels").jsonArray.map { level ->
                JsonObject(
                    level.jsonObject + mapOf(
                        "relativeHumidityPercent" to JsonPrimitive(61.0),
                        "cloudCoverPercent" to JsonPrimitive(35.0),
                    ),
                )
            }
            JsonObject(point.jsonObject + ("pressureLevels" to JsonArray(levels)))
        }
        return JsonObject(root + ("hourlyPoints" to JsonArray(points))).toString()
    }
}
