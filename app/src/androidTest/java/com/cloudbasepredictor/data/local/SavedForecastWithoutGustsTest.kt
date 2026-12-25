package com.cloudbasepredictor.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.toSavedForecast
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.di.NetworkModule
import com.cloudbasepredictor.ui.screens.forecast.buildWindChartFromData
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Gusts live in the JSON of a cached forecast, not in a column, so they need no schema change. A forecast
 * saved before gusts were requested (schema 3) still opens after the migrations to the current schema, with
 * no gust in any hour, so the wind chart draws no gust strip.
 */
@RunWith(AndroidJUnit4::class)
class SavedForecastWithoutGustsTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val json = NetworkModule.provideJson()

    @Test
    fun aForecastSavedWithoutGustsOpensWithTheCurrentSchemaAndShowsNoGusts() {
        val current = simulatedForecast()
        assertTrue("the simulated forecast has gusts", current.hourlyPoints.any { it.windGusts10mKmh != null })
        val savedBeforeGusts = withoutGusts(json.encodeToString(HourlyForecastData.serializer(), current))

        helper.createDatabase(TEST_DB_NAME, SAVED_BEFORE_GUSTS_VERSION).use { db ->
            db.execSQL(
                "INSERT INTO forecast_cache (placeId, modelApiName, resolvedModelApiName, forecastDays, " +
                    "hourlyDataJson, fetchedAtMillis, nextExpectedUpdateMillis) VALUES (?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any>("brauneck", "best_match", "icon_seamless", 1, savedBeforeGusts, FETCHED_AT, FETCHED_AT),
            )
        }

        val stored = helper.runMigrationsAndValidate(TEST_DB_NAME, CURRENT_VERSION, true, *ALL_MIGRATIONS).use { db ->
            db.query("SELECT hourlyDataJson FROM forecast_cache").use { cursor ->
                assertEquals(1, cursor.count)
                cursor.moveToFirst()
                cursor.getString(0)
            }
        }
        val saved = ForecastCacheRecord(
            placeId = "brauneck",
            requestedModelApiName = "best_match",
            resolvedModelApiName = "icon_seamless",
            forecastDays = 1,
            hourlyDataJson = stored,
            fetchedAtMillis = FETCHED_AT,
            nextExpectedUpdateMillis = FETCHED_AT,
        ).toSavedForecast(json)

        assertNotNull("a forecast saved without gusts still opens", saved)
        val hourlyData = saved!!.hourlyData
        assertEquals(
            current.hourlyPoints.map { it.windSpeed10mKmh },
            hourlyData.hourlyPoints.map { it.windSpeed10mKmh },
        )
        val chart = buildWindChartFromData(hourlyData, dayIndex = 0, maxAltitudeKm = 4f)
        assertTrue(chart.surfaceWind.isNotEmpty())
        assertTrue(chart.surfaceWind.all { it.gustKmh == null })
    }

    private fun simulatedForecast(): HourlyForecastData {
        val asset = context.assets.open(SimulatedForecastDataSource.ASSET_PATH).bufferedReader().use { it.readText() }
        return json.decodeFromString(OpenMeteoHourlyForecastResponse.serializer(), asset).toHourlyForecastData()
    }

    /** The same forecast as an earlier version saved it: its hours have no gust field. */
    private fun withoutGusts(hourlyJson: String): String {
        val root = json.parseToJsonElement(hourlyJson).jsonObject
        val points = root.getValue("hourlyPoints").jsonArray.map { point ->
            JsonObject(point.jsonObject - GUST_FIELD)
        }
        assertTrue(points.none { GUST_FIELD in it })
        return json.encodeToString(JsonObject.serializer(), JsonObject(root + ("hourlyPoints" to JsonArray(points))))
    }

    private companion object {
        const val TEST_DB_NAME = "saved-forecast-without-gusts-test.db"
        /** The schema of the last version that saved forecasts without gusts. */
        const val SAVED_BEFORE_GUSTS_VERSION = 3
        val CURRENT_VERSION = ALL_MIGRATIONS.last().endVersion
        const val FETCHED_AT = 1_776_000_000_000L
        const val GUST_FIELD = "windGusts10mKmh"
    }
}
