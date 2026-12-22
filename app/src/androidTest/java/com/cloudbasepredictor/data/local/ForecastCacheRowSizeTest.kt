package com.cloudbasepredictor.data.local

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.datasource.SimulatedForecastDataSource
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyForecastResponse
import com.cloudbasepredictor.data.remote.OpenMeteoHourlyResponse
import com.cloudbasepredictor.data.remote.toHourlyForecastData
import com.cloudbasepredictor.di.DatabaseModule
import com.cloudbasepredictor.di.NetworkModule
import com.cloudbasepredictor.model.DEFAULT_FORECAST_DAYS
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The largest forecast the app caches, 14 days with every requested variable, fits one cursor row. */
@RunWith(AndroidJUnit4::class)
class ForecastCacheRowSizeTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseFile = context.getDatabasePath(TEST_DB_NAME)
    private val isolatedContext = object : ContextWrapper(context) {
        override fun getDatabasePath(name: String): File = databaseFile

        override fun deleteDatabase(name: String): Boolean = context.deleteDatabase(TEST_DB_NAME)
    }
    private val json = NetworkModule.provideJson()

    @After
    fun tearDown() {
        context.deleteDatabase(TEST_DB_NAME)
        context.deleteSharedPreferences(TEST_HEALTH_PREFS)
    }

    @Test
    fun fullHorizonForecastWithAllVariables_isWrittenAndReadBack() = runBlocking {
        val hourlyData = largestForecast()
        val hourlyJson = json.encodeToString(HourlyForecastData.serializer(), hourlyData)
        Log.i(TAG, "Largest cached forecast row: ${hourlyJson.length} characters")
        assertEquals(DEFAULT_FORECAST_DAYS * HOURS_PER_DAY, hourlyData.hourlyPoints.size)
        assertTrue("The fixture must be a realistic worst case", hourlyJson.length > MIN_EXPECTED_CHARS)

        val database = DatabaseModule.provideAppDatabase(
            isolatedContext,
            DatabaseErrorManager(isolatedContext, context.getSharedPreferences(TEST_HEALTH_PREFS, 0)),
        )
        try {
            val store = RoomForecastCacheStore(database.forecastCacheDao())
            val record = ForecastCacheRecord(
                placeId = "brauneck",
                requestedModelApiName = "best_match",
                resolvedModelApiName = "icon_seamless",
                forecastDays = DEFAULT_FORECAST_DAYS,
                hourlyDataJson = hourlyJson,
                fetchedAtMillis = 1_776_000_000_000,
                nextExpectedUpdateMillis = 1_776_010_800_000,
            )
            store.upsert(record)

            val read = store.read("brauneck", "best_match")

            assertEquals(record, read)
            assertEquals(hourlyData, json.decodeFromString(HourlyForecastData.serializer(), read!!.hourlyDataJson))
        } finally {
            database.close()
        }
    }

    /**
     * Stretches the one-day simulated response to the full horizon. Variables the asset
     * lacks get values with Open-Meteo's one-decimal precision, so every field the app
     * requests is present.
     */
    private fun largestForecast(): HourlyForecastData {
        val asset = context.assets.open(SimulatedForecastDataSource.ASSET_PATH)
            .bufferedReader().use { it.readText() }
        val response = json.parseToJsonElement(asset).jsonObject
        val assetDaily = response.getValue("daily").jsonObject
        val firstDay = LocalDate.parse(assetDaily.getValue("time").jsonArray[0].jsonPrimitive.content)
        val days = List(DEFAULT_FORECAST_DAYS) { firstDay.plusDays(it.toLong()).toString() }

        val assetHourly = response.getValue("hourly").jsonObject
        val descriptor = OpenMeteoHourlyResponse.serializer().descriptor
        val hourly = (0 until descriptor.elementsCount).associate { index ->
            val name = descriptor.getElementName(index)
            val values = when {
                name == "time" -> days
                    .flatMap { day -> List(HOURS_PER_DAY) { hour -> "${day}T%02d:00".format(hour) } }
                    .map(::JsonPrimitive)
                assetHourly[name] != null ->
                    List(DEFAULT_FORECAST_DAYS) { assetHourly.getValue(name).jsonArray }.flatten()
                else -> {
                    val itemKind = descriptor.getElementDescriptor(index).getElementDescriptor(0).kind
                    val isInt = itemKind == PrimitiveKind.INT
                    List(DEFAULT_FORECAST_DAYS * HOURS_PER_DAY) { i -> syntheticValue(name, i, isInt) }
                }
            }
            name to JsonArray(values)
        }

        val daily = assetDaily.mapValues { (name, value) ->
            val first = value.jsonArray[0]
            JsonArray(
                days.map { day ->
                    when {
                        name == "time" -> JsonPrimitive(day)
                        first is JsonPrimitive && first.isString ->
                            JsonPrimitive(day + first.content.substringAfter(firstDay.toString()))
                        else -> first
                    }
                },
            )
        }

        val stretched = JsonObject(response + mapOf("hourly" to JsonObject(hourly), "daily" to JsonObject(daily)))
        return json.decodeFromJsonElement(OpenMeteoHourlyForecastResponse.serializer(), stretched)
            .toHourlyForecastData()
    }

    private fun syntheticValue(name: String, index: Int, isInt: Boolean): JsonElement {
        val base = (name.hashCode() and 0xff) / 2.0
        val value = base + (index % HOURS_PER_DAY) * 0.7
        return if (isInt) JsonPrimitive(value.roundToInt()) else JsonPrimitive((value * 10).roundToInt() / 10.0)
    }

    private companion object {
        const val TAG = "ForecastCacheRowSize"
        const val TEST_DB_NAME = "forecast_cache_row_size_test.db"
        const val TEST_HEALTH_PREFS = "forecast_cache_row_size_test_health"
        const val HOURS_PER_DAY = 24
        const val MIN_EXPECTED_CHARS = 1_000_000
    }
}
