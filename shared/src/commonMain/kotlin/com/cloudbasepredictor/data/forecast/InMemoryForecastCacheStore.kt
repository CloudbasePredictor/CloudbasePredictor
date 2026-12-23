package com.cloudbasepredictor.data.forecast

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Session-only cache of the latest [MAX_RECORDS] forecasts, used by browser fallback paths and deterministic tests. */
class InMemoryForecastCacheStore : ForecastCacheStore {
    private val mutex = Mutex()
    private val records = mutableMapOf<ForecastCacheKey, ForecastCacheRecord>()

    override suspend fun read(
        placeId: String,
        requestedModelApiName: String,
    ): ForecastCacheRecord? = mutex.withLock {
        records[ForecastCacheKey(placeId, requestedModelApiName)]
    }

    override suspend fun upsert(record: ForecastCacheRecord) {
        mutex.withLock {
            val key = ForecastCacheKey(record.placeId, record.requestedModelApiName)
            records.remove(key)
            records[key] = record
            if (records.size > MAX_RECORDS) records.remove(records.keys.first())
        }
    }

    override suspend fun deleteOlderThan(cutoffMillis: Long): Int = mutex.withLock {
        val keysToDelete = records
            .filterValues { record -> record.fetchedAtMillis < cutoffMillis }
            .keys
        keysToDelete.forEach(records::remove)
        keysToDelete.size
    }

    override suspend fun deleteAll() {
        mutex.withLock {
            records.clear()
        }
    }
}

private data class ForecastCacheKey(
    val placeId: String,
    val requestedModelApiName: String,
)

private const val MAX_RECORDS = 12
