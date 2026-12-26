package com.cloudbasepredictor.data.local

import com.cloudbasepredictor.data.forecast.CLOCK_TOLERANCE_MILLIS
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastSummaryRecord
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun

class RoomForecastCacheStore(
    private val dao: ForecastCacheDao,
) : ForecastCacheStore {
    override suspend fun read(
        placeId: String,
        requestedModelApiName: String,
    ): ForecastCacheRecord? {
        return dao.getCachedForecast(placeId, requestedModelApiName)?.toStoreRecord()
    }

    override suspend fun upsert(record: ForecastCacheRecord) {
        dao.upsertForecast(record.toRoomEntity())
        if (dao.count() > MAX_CACHED_FORECASTS) {
            dao.deleteBeyond(
                maxRows = MAX_CACHED_FORECASTS,
                writtenPlaceId = record.placeId,
                writtenModelApiName = record.requestedModelApiName,
                latestMillis = record.fetchedAtMillis + CLOCK_TOLERANCE_MILLIS,
            )
        }
    }

    override suspend fun readSummaries(
        placeIds: List<String>,
        requestedModelApiName: String,
    ): List<ForecastSummaryRecord> =
        // SQLite takes at most 999 parameters in one statement.
        placeIds.chunked(MAX_PLACES_PER_QUERY).flatMap { ids ->
            dao.getSummaries(ids, requestedModelApiName).map { it.toSummaryRecord() }
        }

    override suspend fun writeSummary(
        placeId: String,
        requestedModelApiName: String,
        fetchedAtMillis: Long,
        summaryJson: String,
    ) {
        dao.updateSummary(placeId, requestedModelApiName, fetchedAtMillis, summaryJson)
    }

    override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
        return dao.deleteOlderThan(cutoffMillis)
    }

    override suspend fun deleteAll() {
        dao.deleteAll()
    }
}

/**
 * Every move of the forecast map panel saves a forecast. The largest one, 14 days with every
 * variable, takes 1.4 MB, so this many stay below 50 MB.
 */
internal const val MAX_CACHED_FORECASTS = 30

private const val MAX_PLACES_PER_QUERY = 500

private fun CachedForecastEntity.toStoreRecord(): ForecastCacheRecord {
    return ForecastCacheRecord(
        placeId = placeId,
        requestedModelApiName = modelApiName,
        resolvedModelApiName = resolvedModelApiName,
        forecastDays = forecastDays,
        hourlyDataJson = hourlyDataJson,
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = nextExpectedUpdateMillis,
        modelRun = modelRun(
            modelRunModel,
            modelRunInitialisedAtMillis,
            modelRunAvailableAtMillis,
            modelRunUpdateIntervalMillis,
        ),
        summaryJson = summaryJson,
    )
}

private fun CachedForecastSummary.toSummaryRecord() = ForecastSummaryRecord(
    placeId = placeId,
    requestedModelApiName = modelApiName,
    resolvedModelApiName = resolvedModelApiName,
    fetchedAtMillis = fetchedAtMillis,
    nextExpectedUpdateMillis = nextExpectedUpdateMillis,
    modelRun = modelRun(
        modelRunModel,
        modelRunInitialisedAtMillis,
        modelRunAvailableAtMillis,
        modelRunUpdateIntervalMillis,
    ),
    summaryJson = summaryJson,
)

/** The saved run, or null when the row has none or names a model this version does not know. */
private fun modelRun(
    model: String?,
    initialisedAtMillis: Long?,
    availableAtMillis: Long?,
    intervalMillis: Long?,
): ModelRun? {
    val keyModel = model?.let(KeyModel::fromMetaPath)
    val times = listOfNotNull(initialisedAtMillis, availableAtMillis, intervalMillis)
    return if (keyModel == null || times.size != RUN_TIME_COLUMNS) {
        null
    } else {
        val (initialisedAt, availableAt, interval) = times
        ModelRun(keyModel, initialisedAt, availableAt, interval)
    }
}

private const val RUN_TIME_COLUMNS = 3

private fun ForecastCacheRecord.toRoomEntity(): CachedForecastEntity {
    return CachedForecastEntity(
        placeId = placeId,
        modelApiName = requestedModelApiName,
        resolvedModelApiName = resolvedModelApiName,
        forecastDays = forecastDays,
        hourlyDataJson = hourlyDataJson,
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = nextExpectedUpdateMillis,
        modelRunModel = modelRun?.keyModel?.metaPath,
        modelRunInitialisedAtMillis = modelRun?.initialisedAtMillis,
        modelRunAvailableAtMillis = modelRun?.availableAtMillis,
        modelRunUpdateIntervalMillis = modelRun?.updateIntervalMillis,
        summaryJson = summaryJson,
    )
}
