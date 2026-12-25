package com.cloudbasepredictor.data.local

import com.cloudbasepredictor.data.forecast.CLOCK_TOLERANCE_MILLIS
import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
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

private fun CachedForecastEntity.toStoreRecord(): ForecastCacheRecord {
    return ForecastCacheRecord(
        placeId = placeId,
        requestedModelApiName = modelApiName,
        resolvedModelApiName = resolvedModelApiName,
        forecastDays = forecastDays,
        hourlyDataJson = hourlyDataJson,
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = nextExpectedUpdateMillis,
        modelRun = toModelRun(),
    )
}

/** The saved run, or null when the row has none or names a model this version does not know. */
private fun CachedForecastEntity.toModelRun(): ModelRun? {
    val keyModel = modelRunModel?.let(KeyModel::fromMetaPath)
    val times = listOfNotNull(modelRunInitialisedAtMillis, modelRunAvailableAtMillis, modelRunUpdateIntervalMillis)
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
    )
}
