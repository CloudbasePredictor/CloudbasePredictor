package com.cloudbasepredictor.data.local

import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastSummaryRecord
import kotlinx.coroutines.CancellationException
import timber.log.Timber

/**
 * The forecast table for callers outside the forecast repository, such as foehn: it is left alone once
 * [DatabaseErrorManager] has turned the cache off, and a database failure is reported there, so it can turn the
 * cache off or schedule a reset. A failed read is a miss and a failed write is skipped.
 */
class DatabaseGuardedForecastCacheStore(
    private val delegate: ForecastCacheStore,
    private val databaseErrorManager: DatabaseErrorManager,
) : ForecastCacheStore {
    override suspend fun read(placeId: String, requestedModelApiName: String): ForecastCacheRecord? {
        if (!databaseErrorManager.isCacheAvailable) return null
        return guarded("read") { delegate.read(placeId, requestedModelApiName) }
    }

    override suspend fun upsert(record: ForecastCacheRecord) {
        if (!databaseErrorManager.isCacheAvailable) return
        guarded("write") { delegate.upsert(record) }?.let { databaseErrorManager.reportSuccess() }
    }

    override suspend fun readSummaries(
        placeIds: List<String>,
        requestedModelApiName: String,
    ): List<ForecastSummaryRecord> {
        if (!databaseErrorManager.isCacheAvailable) return emptyList()
        return guarded("read") { delegate.readSummaries(placeIds, requestedModelApiName) }.orEmpty()
    }

    override suspend fun writeSummary(
        placeId: String,
        requestedModelApiName: String,
        fetchedAtMillis: Long,
        summaryJson: String,
    ) {
        if (!databaseErrorManager.isCacheAvailable) return
        guarded("write") { delegate.writeSummary(placeId, requestedModelApiName, fetchedAtMillis, summaryJson) }
    }

    override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
        if (!databaseErrorManager.isCacheAvailable) return 0
        return guarded("clean") { delegate.deleteOlderThan(cutoffMillis) } ?: 0
    }

    override suspend fun deleteAll() {
        if (!databaseErrorManager.isCacheAvailable) return
        guarded("clear") { delegate.deleteAll() }
    }

    /** Only database failures are caught; anything else is the caller's. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T : Any> guarded(action: String, block: suspend () -> T?): T? = try {
        block()
    } catch (exception: CancellationException) {
        throw exception
    } catch (failure: Exception) {
        if (!isDatabaseError(failure)) throw failure
        Timber.e(failure, "Failed to %s the forecast table", action)
        databaseErrorManager.reportError(failure)
        null
    }
}
