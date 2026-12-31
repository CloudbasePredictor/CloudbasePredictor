package com.cloudbasepredictor.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.places.ForecastSummary
import com.cloudbasepredictor.data.places.ForecastSummaryStore
import com.cloudbasepredictor.data.places.PLACES_SUMMARY_VERSION
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import java.util.Collections
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** The saved forecasts in the real database, in memory. `ForecastCacheRowSizeTest` covers the limit of rows. */
@RunWith(AndroidJUnit4::class)
class RoomForecastCacheStoreTest {
    private val forecastQueries = Collections.synchronizedList(mutableListOf<String>())
    private val database =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .setQueryCallback({ sql, _ ->
                if (sql.trimStart().startsWith("SELECT", ignoreCase = true) && "forecast_cache" in sql) {
                    forecastQueries.add(sql)
                }
            }, { it.run() })
            .build()
    private val dao = database.forecastCacheDao()
    private val store = RoomForecastCacheStore(dao)

    @After
    fun tearDown() = database.close()

    @Test
    fun aRowOfTheDatabaseIsReadWithEveryColumn() = runBlocking {
        dao.upsertForecast(ROW)

        assertEquals(RECORD, store.read("brauneck", "best_match"))
    }

    @Test
    fun aForecastIsWrittenWithEveryColumn() = runBlocking {
        store.upsert(RECORD)

        assertEquals(ROW, dao.getCachedForecast("brauneck", "best_match"))
    }

    @Test
    fun aForecastIsFoundOnlyForItsPlaceAndRequestedModel() = runBlocking {
        store.upsert(RECORD)
        store.upsert(RECORD.copy(requestedModelApiName = "icon_d2", hourlyDataJson = "{\"d2\":[]}"))

        assertEquals("{\"d2\":[]}", store.read("brauneck", "icon_d2")?.hourlyDataJson)
        assertEquals(RECORD, store.read("brauneck", "best_match"))
        assertNull(store.read("brauneck", RECORD.resolvedModelApiName))
        assertNull(store.read("wallberg", "best_match"))
    }

    @Test
    fun aNewDownloadReplacesTheSavedOneAndItsSummary() = runBlocking {
        store.upsert(RECORD)
        val newer = RECORD.copy(hourlyDataJson = "{\"newer\":[]}", fetchedAtMillis = FETCHED_AT + 1, summaryJson = null)

        store.upsert(newer)

        assertEquals(newer, store.read("brauneck", "best_match"))
        assertEquals(1, dao.count())
    }

    @Test
    fun theRunOfAModelThatThisVersionDoesNotKnowIsLeftOut() = runBlocking {
        dao.upsertForecast(ROW.copy(modelRunModel = "a_future_model"))

        assertEquals(RECORD.copy(modelRun = null), store.read("brauneck", "best_match"))
    }

    @Test
    fun summariesAreReadForManyPlacesAndKeptOnlyWithTheirDownload() = runBlocking {
        val withoutSummary = RECORD.copy(summaryJson = null)
        store.upsert(withoutSummary)
        store.upsert(withoutSummary.copy(requestedModelApiName = "icon_d2"))
        store.upsert(withoutSummary.copy(placeId = "wallberg", fetchedAtMillis = FETCHED_AT + 1))
        store.upsert(withoutSummary.copy(placeId = "not asked for"))

        store.writeSummary("brauneck", "best_match", FETCHED_AT, summaryJson = "{\"days\":[]}")
        // Calculated from an older download of Wallberg: not kept with the newer one.
        store.writeSummary("wallberg", "best_match", FETCHED_AT, summaryJson = "{\"old\":[]}")

        val summaries = store.readSummaries(listOf("brauneck", "wallberg", "missing"), "best_match")
            .associateBy { it.placeId }
        assertEquals(setOf("brauneck", "wallberg"), summaries.keys)
        with(summaries.getValue("brauneck")) {
            assertEquals("{\"days\":[]}", summaryJson)
            assertEquals("best_match", requestedModelApiName)
            assertEquals(RECORD.resolvedModelApiName, resolvedModelApiName)
            assertEquals(RECORD.fetchedAtMillis, fetchedAtMillis)
            assertEquals(RECORD.nextExpectedUpdateMillis, nextExpectedUpdateMillis)
            assertEquals(RECORD.modelRun, modelRun)
        }
        assertNull(summaries.getValue("wallberg").summaryJson)
        assertNull(store.readSummaries(listOf("brauneck"), "icon_d2").single().summaryJson)
    }

    @Test
    fun placesWithCurrentSummariesUseOneQueryWithoutReadingTheHourlyForecasts() = runBlocking {
        val places = listOf(
            SavedPlace("brauneck", "Brauneck", 47.66, 11.52, isFavorite = true),
            SavedPlace("wallberg", "Wallberg", 47.66, 11.77, isFavorite = true),
        )
        val summary = ForecastSummary(PLACES_SUMMARY_VERSION, terrainKnown = false, days = emptyList())
        val summaryJson = Json.encodeToString(ForecastSummary.serializer(), summary)
        places.forEach { store.upsert(RECORD.copy(placeId = it.id, summaryJson = summaryJson)) }
        forecastQueries.clear()

        val shown = ForecastSummaryStore(store, Json) { _, _ -> null }.saved(places, ForecastModel.BEST_MATCH)

        assertEquals(places.associate { it.id to summary }, shown.mapValues { it.value.summary })
        assertEquals(1, forecastQueries.size)
        val query = forecastQueries.single()
        assertFalse("Read hourly data: $query", "hourlyDataJson" in query || '*' in query)
    }

    @Test
    fun deleteOlderThan_keepsTheForecastFromExactlyThatTime() = runBlocking {
        store.upsert(RECORD.copy(placeId = "old", fetchedAtMillis = 99))
        store.upsert(RECORD.copy(placeId = "boundary", fetchedAtMillis = 100))
        store.upsert(RECORD.copy(placeId = "new", fetchedAtMillis = 101))

        assertEquals(1, store.deleteOlderThan(100))

        assertNull(store.read("old", "best_match"))
        assertNotNull(store.read("boundary", "best_match"))
        assertNotNull(store.read("new", "best_match"))
    }

    @Test
    fun deleteAll_leavesNoForecastButTheFavorites() = runBlocking {
        val favorite = SavedPlaceEntity("brauneck", "Brauneck", 47.66, 11.52, isFavorite = true)
        database.savedPlaceDao().upsert(favorite)
        store.upsert(RECORD)
        store.upsert(RECORD.copy(placeId = "wallberg"))

        store.deleteAll()

        assertEquals(0, dao.count())
        assertEquals(listOf(favorite), database.savedPlaceDao().getFavoritePlaces())
    }

    private companion object {
        const val FETCHED_AT = 1_725_000_000_000L

        val RECORD = ForecastCacheRecord(
            placeId = "brauneck",
            requestedModelApiName = "best_match",
            resolvedModelApiName = "icon_seamless",
            forecastDays = 7,
            hourlyDataJson = "{\"temperature_2m\":[12.5]}",
            fetchedAtMillis = FETCHED_AT,
            nextExpectedUpdateMillis = FETCHED_AT + 3_600_000,
            modelRun = ModelRun(
                KeyModel.ICON_EU,
                initialisedAtMillis = 10,
                availableAtMillis = 20,
                updateIntervalMillis = 3,
            ),
            summaryJson = "{\"days\":[1]}",
        )

        /** [RECORD] as it stands in the database. */
        val ROW = CachedForecastEntity(
            placeId = "brauneck",
            modelApiName = "best_match",
            resolvedModelApiName = "icon_seamless",
            forecastDays = 7,
            hourlyDataJson = "{\"temperature_2m\":[12.5]}",
            fetchedAtMillis = FETCHED_AT,
            nextExpectedUpdateMillis = FETCHED_AT + 3_600_000,
            modelRunModel = KeyModel.ICON_EU.metaPath,
            modelRunInitialisedAtMillis = 10,
            modelRunAvailableAtMillis = 20,
            modelRunUpdateIntervalMillis = 3,
            summaryJson = "{\"days\":[1]}",
        )
    }
}
