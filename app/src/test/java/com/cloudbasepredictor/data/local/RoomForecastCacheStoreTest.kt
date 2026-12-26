package com.cloudbasepredictor.data.local

import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoomForecastCacheStoreTest {
    @Test
    fun read_mapsEveryRoomColumnAndUsesRequestedModelKey() = runBlocking {
        val dao = FakeForecastCacheDao().apply {
            entities += entity(
                placeId = "brauneck",
                modelApiName = "icon_seamless",
                fetchedAtMillis = 1_725_000_000_000,
            )
        }

        val record = RoomForecastCacheStore(dao).read("brauneck", "icon_seamless")

        assertEquals("brauneck" to "icon_seamless", dao.lastReadKey)
        assertEquals(
            ForecastCacheRecord(
                placeId = "brauneck",
                requestedModelApiName = "icon_seamless",
                resolvedModelApiName = "icon_global",
                forecastDays = 7,
                hourlyDataJson = "{\"temperature_2m\":[12.5]}",
                fetchedAtMillis = 1_725_000_000_000,
                nextExpectedUpdateMillis = 1_725_003_600_000,
            ),
            record,
        )
    }

    @Test
    fun summaries_areReadForManyPlacesAndKeptOnlyWithTheirDownload() = runBlocking {
        val dao = FakeForecastCacheDao().apply {
            entities += entity("brauneck", "icon_seamless", fetchedAtMillis = 1_725_000_000_000)
            entities += entity("wallberg", "icon_seamless", fetchedAtMillis = 1_725_000_100_000)
        }
        val store = RoomForecastCacheStore(dao)

        store.writeSummary("brauneck", "icon_seamless", 1_725_000_000_000, summaryJson = "{\"days\":[]}")
        // Written for an older download of Wallberg: not kept with the newer one.
        store.writeSummary("wallberg", "icon_seamless", fetchedAtMillis = 1_724_000_000_000, summaryJson = "{}")

        val summaries = store.readSummaries(listOf("brauneck", "wallberg", "missing"), "icon_seamless")
            .associateBy { it.placeId }
        assertEquals(setOf("brauneck", "wallberg"), summaries.keys)
        assertEquals("{\"days\":[]}", summaries.getValue("brauneck").summaryJson)
        assertEquals("icon_global", summaries.getValue("brauneck").resolvedModelApiName)
        assertNull(summaries.getValue("wallberg").summaryJson)
    }

    @Test
    fun read_returnsNullWhenDaoHasNoMatchingRecord() = runBlocking {
        assertNull(RoomForecastCacheStore(FakeForecastCacheDao()).read("missing", "icon_d2"))
    }

    @Test
    fun upsert_mapsRequestedModelToTheRoomPrimaryKey() = runBlocking {
        val dao = FakeForecastCacheDao()
        val record = record(
            placeId = "stuve",
            requestedModelApiName = "best_match",
            fetchedAtMillis = 500,
        )

        RoomForecastCacheStore(dao).upsert(record)

        assertEquals(
            CachedForecastEntity(
                placeId = "stuve",
                modelApiName = "best_match",
                resolvedModelApiName = "icon_seamless",
                forecastDays = 7,
                hourlyDataJson = "{\"temperature_2m\":[12.5]}",
                fetchedAtMillis = 500,
                nextExpectedUpdateMillis = 3_600_500,
            ),
            dao.upserted,
        )
    }

    @Test
    fun theModelRunSurvivesTheRoundTripAndAnUnknownModelDropsIt() = runBlocking {
        val dao = FakeForecastCacheDao()
        val store = RoomForecastCacheStore(dao)
        val run = ModelRun(KeyModel.ICON_EU, initialisedAtMillis = 10, availableAtMillis = 20, updateIntervalMillis = 3)
        val record = record(placeId = "stuve", requestedModelApiName = "best_match", fetchedAtMillis = 500)
            .copy(modelRun = run)

        store.upsert(record)
        dao.entities += requireNotNull(dao.upserted)
        assertEquals(run, store.read("stuve", "best_match")?.modelRun)

        dao.entities[0] = dao.entities[0].copy(modelRunModel = "a_future_model")
        assertNull(store.read("stuve", "best_match")?.modelRun)
    }

    @Test
    fun deleteOlderThan_keepsRecordsExactlyAtTheCutoff() = runBlocking {
        val dao = FakeForecastCacheDao().apply {
            entities += entity("old", "icon_d2", fetchedAtMillis = 99)
            entities += entity("boundary", "icon_d2", fetchedAtMillis = 100)
            entities += entity("new", "icon_d2", fetchedAtMillis = 101)
        }

        val deleted = RoomForecastCacheStore(dao).deleteOlderThan(100)

        assertEquals(100L, dao.lastCleanupCutoff)
        assertEquals(1, deleted)
        assertEquals(listOf("boundary", "new"), dao.entities.map(CachedForecastEntity::placeId))
    }

    @Test
    fun deleteAll_delegatesToDao() = runBlocking {
        val dao = FakeForecastCacheDao().apply {
            entities += entity("brauneck", "icon_seamless", fetchedAtMillis = 100)
        }

        RoomForecastCacheStore(dao).deleteAll()

        assertEquals(1, dao.deleteAllCalls)
        assertEquals(emptyList<CachedForecastEntity>(), dao.entities)
    }

    private fun record(
        placeId: String,
        requestedModelApiName: String,
        fetchedAtMillis: Long,
    ): ForecastCacheRecord = ForecastCacheRecord(
        placeId = placeId,
        requestedModelApiName = requestedModelApiName,
        resolvedModelApiName = "icon_seamless",
        forecastDays = 7,
        hourlyDataJson = "{\"temperature_2m\":[12.5]}",
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = fetchedAtMillis + 3_600_000,
    )
}

private class FakeForecastCacheDao : ForecastCacheDao {
    val entities = mutableListOf<CachedForecastEntity>()
    var lastReadKey: Pair<String, String>? = null
    var upserted: CachedForecastEntity? = null
    var lastCleanupCutoff: Long? = null
    var deleteAllCalls: Int = 0

    override suspend fun getCachedForecast(
        placeId: String,
        modelApiName: String,
    ): CachedForecastEntity? {
        lastReadKey = placeId to modelApiName
        return entities.find { entity ->
            entity.placeId == placeId && entity.modelApiName == modelApiName
        }
    }

    override suspend fun upsertForecast(entity: CachedForecastEntity) {
        upserted = entity
    }

    override suspend fun count(): Int = entities.size

    override suspend fun deleteBeyond(
        maxRows: Int,
        writtenPlaceId: String,
        writtenModelApiName: String,
        latestMillis: Long,
    ): Int = error("Not needed below the limit")

    override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
        lastCleanupCutoff = cutoffMillis
        val oldRecords = entities.filter { entity -> entity.fetchedAtMillis < cutoffMillis }
        entities.removeAll(oldRecords)
        return oldRecords.size
    }

    override suspend fun deleteAll() {
        deleteAllCalls += 1
        entities.clear()
    }

    override suspend fun getSummaries(placeIds: List<String>, modelApiName: String): List<CachedForecastSummary> =
        entities.filter { it.placeId in placeIds && it.modelApiName == modelApiName }.map { row ->
            CachedForecastSummary(
                placeId = row.placeId,
                modelApiName = row.modelApiName,
                resolvedModelApiName = row.resolvedModelApiName,
                fetchedAtMillis = row.fetchedAtMillis,
                nextExpectedUpdateMillis = row.nextExpectedUpdateMillis,
                modelRunModel = row.modelRunModel,
                modelRunInitialisedAtMillis = row.modelRunInitialisedAtMillis,
                modelRunAvailableAtMillis = row.modelRunAvailableAtMillis,
                modelRunUpdateIntervalMillis = row.modelRunUpdateIntervalMillis,
                summaryJson = row.summaryJson,
            )
        }

    override suspend fun updateSummary(
        placeId: String,
        modelApiName: String,
        fetchedAtMillis: Long,
        summaryJson: String,
    ) {
        entities.replaceAll { row ->
            val matches = row.placeId == placeId && row.modelApiName == modelApiName &&
                row.fetchedAtMillis == fetchedAtMillis
            if (matches) row.copy(summaryJson = summaryJson) else row
        }
    }
}

private fun entity(
    placeId: String,
    modelApiName: String,
    fetchedAtMillis: Long,
): CachedForecastEntity = CachedForecastEntity(
    placeId = placeId,
    modelApiName = modelApiName,
    resolvedModelApiName = "icon_global",
    forecastDays = 7,
    hourlyDataJson = "{\"temperature_2m\":[12.5]}",
    fetchedAtMillis = fetchedAtMillis,
    nextExpectedUpdateMillis = fetchedAtMillis + 3_600_000,
)
