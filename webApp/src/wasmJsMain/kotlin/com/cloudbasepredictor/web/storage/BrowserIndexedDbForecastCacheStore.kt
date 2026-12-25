@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:Suppress("ReturnCount", "TooGenericExceptionCaught", "TooManyFunctions")

package com.cloudbasepredictor.web.storage

import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastSummaryRecord
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.ResilientForecastCacheStore
import com.cloudbasepredictor.data.storage.StorageUnavailableException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.JsAny

const val DEFAULT_FORECAST_CACHE_DATABASE_NAME = "cbp-kmp"

private const val FORECAST_CACHE_DATABASE_VERSION = 2
private const val FORECAST_CACHE_STORE_NAME = "forecast_cache"
private const val FETCHED_AT_INDEX_NAME = "by_fetched_at"
private const val RECORD_SCHEMA_VERSION = 1
// Long enough for a slow phone that is still starting the app.
private const val STORAGE_TIMEOUT_MILLIS = 5_000L
private const val QUOTA_EXCEEDED_ERROR = "QuotaExceededError"

/**
 * Durable browser forecast cache with a session-memory fallback, also for a database that does not
 * answer within [timeoutMillis]: the forecast waits for the cache and must not wait forever.
 */
class BrowserIndexedDbForecastCacheStore(
    databaseName: String = DEFAULT_FORECAST_CACHE_DATABASE_NAME,
    timeoutMillis: Long = STORAGE_TIMEOUT_MILLIS,
) : ForecastCacheStore {
    private val delegate = ResilientForecastCacheStore(
        durable = DurableBrowserIndexedDbForecastCacheStore(databaseName, timeoutMillis),
    )

    override suspend fun read(
        placeId: String,
        requestedModelApiName: String,
    ): ForecastCacheRecord? = delegate.read(placeId, requestedModelApiName)

    override suspend fun upsert(record: ForecastCacheRecord) = delegate.upsert(record)

    override suspend fun readSummaries(placeIds: List<String>, requestedModelApiName: String) =
        delegate.readSummaries(placeIds, requestedModelApiName)

    override suspend fun writeSummary(
        placeId: String,
        requestedModelApiName: String,
        fetchedAtMillis: Long,
        summaryJson: String,
    ) = delegate.writeSummary(placeId, requestedModelApiName, fetchedAtMillis, summaryJson)

    override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
        return delegate.deleteOlderThan(cutoffMillis)
    }

    override suspend fun deleteAll() = delegate.deleteAll()
}

private class DurableBrowserIndexedDbForecastCacheStore(
    private val databaseName: String,
    private val timeoutMillis: Long,
) : ForecastCacheStore {
    override suspend fun read(
        placeId: String,
        requestedModelApiName: String,
    ): ForecastCacheRecord? {
        val key = forecastCacheKey(placeId, requestedModelApiName)
        val rawEntry = storageOperation {
            withDatabase { database -> awaitRead(database, key) }
        } ?: return null
        return when (val decoded = decodeIndexedDbEntry(rawEntry)) {
            IndexedDbEntryDecodeResult.FutureSchema -> null
            IndexedDbEntryDecodeResult.Malformed -> {
                deleteMalformedEntryBestEffort(key)
                null
            }
            is IndexedDbEntryDecodeResult.Current -> {
                val record = decoded.record
                if (record.placeId != placeId || record.requestedModelApiName != requestedModelApiName) {
                    deleteMalformedEntryBestEffort(key)
                    null
                } else {
                    record
                }
            }
        }
    }

    /** Writes the forecast and its header together, see [readSummaries]. */
    override suspend fun upsert(record: ForecastCacheRecord) {
        val key = forecastCacheKey(record.placeId, record.requestedModelApiName)
        val encoded = encodeIndexedDbEntry(record)
        val header = encodeSummaryEntry(record.toSummaryRecord())
        storageOperation {
            try {
                withDatabase { database -> awaitWriteBoth(database, key, encoded, summaryKey(key), header) }
            } catch (failure: IndexedDbFailure) {
                if (failure.errorName != QUOTA_EXCEEDED_ERROR) throw failure
                withDatabase { database ->
                    awaitDeleteOlderThan(database, record.fetchedAtMillis)
                }
                withDatabase { database -> awaitWriteBoth(database, key, encoded, summaryKey(key), header) }
            }
        }
    }

    /**
     * The headers of the saved forecasts, without their hourly data: each forecast keeps a small entry of its own
     * beside it. A forecast saved before the list of places has none and is read whole.
     */
    override suspend fun readSummaries(placeIds: List<String>, requestedModelApiName: String) =
        placeIds.mapNotNull { placeId ->
            readSummaryEntry(placeId, requestedModelApiName)
                ?: read(placeId, requestedModelApiName)?.toSummaryRecord()
        }

    override suspend fun writeSummary(
        placeId: String,
        requestedModelApiName: String,
        fetchedAtMillis: Long,
        summaryJson: String,
    ) {
        val header = readSummaryEntry(placeId, requestedModelApiName)
            ?: read(placeId, requestedModelApiName)?.toSummaryRecord()
            ?: return
        if (header.fetchedAtMillis != fetchedAtMillis) return
        val forecastKey = forecastCacheKey(placeId, requestedModelApiName)
        val encoded = encodeSummaryEntry(header.copy(summaryJson = summaryJson))
        // Checked again in the transaction of the write: a download saved since keeps its own header.
        storageOperation {
            withDatabase { database ->
                awaitUnitOperation { success, failure ->
                    writeIndexedDbValueIfFetchedAt(
                        database = database,
                        storeName = FORECAST_CACHE_STORE_NAME,
                        guardKey = forecastKey,
                        fetchedAtMillis = fetchedAtMillis.toDouble(),
                        key = summaryKey(forecastKey),
                        valueJson = encoded,
                        onSuccess = success,
                        onFailure = failure,
                    )
                }
            }
        }
    }

    private suspend fun readSummaryEntry(placeId: String, requestedModelApiName: String): ForecastSummaryRecord? {
        val key = summaryKey(forecastCacheKey(placeId, requestedModelApiName))
        val raw = storageOperation { withDatabase { database -> awaitRead(database, key) } } ?: return null
        return decodeSummaryEntryOrNull(raw)
            ?.takeIf { it.placeId == placeId && it.requestedModelApiName == requestedModelApiName }
    }

    override suspend fun deleteOlderThan(cutoffMillis: Long): Int = storageOperation {
        withDatabase { database -> awaitDeleteOlderThan(database, cutoffMillis) }
    }

    override suspend fun deleteAll() {
        storageOperation {
            withDatabase(::awaitClear)
        }
    }

    private suspend fun deleteMalformedEntryBestEffort(key: String) {
        try {
            storageOperation { withDatabase { database -> awaitDelete(database, key) } }
            storageOperation { withDatabase { database -> awaitDelete(database, summaryKey(key)) } }
        } catch (_: StorageUnavailableException) {
            // A malformed cache entry is still treated as a miss if cleanup is unavailable.
        }
    }

    private suspend fun <T> storageOperation(operation: suspend () -> T): T {
        return try {
            withTimeout(timeoutMillis) { operation() }
        } catch (failure: IndexedDbFailure) {
            throw failure.asUnavailable()
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw StorageUnavailableException("Browser IndexedDB did not answer", timeout)
        }
    }

    private suspend fun <T> withDatabase(block: suspend (JsAny) -> T): T {
        val database = awaitOpenDatabase(databaseName)
        return try {
            block(database)
        } finally {
            closeIndexedDb(database)
        }
    }
}

private suspend fun awaitOpenDatabase(databaseName: String): JsAny = suspendCancellableCoroutine { continuation ->
    var completed = false
    try {
        openIndexedDb(
            databaseName = databaseName,
            version = FORECAST_CACHE_DATABASE_VERSION,
            storeName = FORECAST_CACHE_STORE_NAME,
            indexName = FETCHED_AT_INDEX_NAME,
            onSuccess = { database ->
                if (!completed) {
                    completed = true
                    // A database that opens after the timeout has nobody left to close it.
                    continuation.resume(database) { _, late, _ -> closeIndexedDb(late) }
                }
            },
            onFailure = { errorName ->
                if (!completed) {
                    completed = true
                    continuation.resumeWithException(IndexedDbFailure(errorName))
                }
            },
        )
    } catch (cause: Throwable) {
        if (!completed) {
            completed = true
            continuation.resumeWithException(IndexedDbFailure("UnavailableError", cause))
        }
    }
}

private suspend fun awaitRead(database: JsAny, key: String): String? = suspendCancellableCoroutine { continuation ->
    var completed = false
    readIndexedDbValue(
        database = database,
        storeName = FORECAST_CACHE_STORE_NAME,
        key = key,
        onSuccess = { value ->
            if (!completed) {
                completed = true
                continuation.resume(value)
            }
        },
        onFailure = { errorName ->
            if (!completed) {
                completed = true
                continuation.resumeWithException(IndexedDbFailure(errorName))
            }
        },
    )
}

private suspend fun awaitWriteBoth(
    database: JsAny,
    firstKey: String,
    firstValueJson: String,
    secondKey: String,
    secondValueJson: String,
) {
    awaitUnitOperation { success, failure ->
        writeIndexedDbValues(
            database,
            FORECAST_CACHE_STORE_NAME,
            firstKey,
            firstValueJson,
            secondKey,
            secondValueJson,
            success,
            failure,
        )
    }
}

private suspend fun awaitDelete(database: JsAny, key: String) {
    awaitUnitOperation { success, failure ->
        deleteIndexedDbValue(database, FORECAST_CACHE_STORE_NAME, key, success, failure)
    }
}

private suspend fun awaitDeleteOlderThan(database: JsAny, cutoffMillis: Long): Int {
    return suspendCancellableCoroutine { continuation ->
        var completed = false
        deleteIndexedDbValuesOlderThan(
            database = database,
            storeName = FORECAST_CACHE_STORE_NAME,
            indexName = FETCHED_AT_INDEX_NAME,
            cutoffMillis = cutoffMillis.toDouble(),
            // The headers go with their forecasts, which are what is counted.
            uncountedKeyPrefix = SUMMARY_KEY_PREFIX,
            onSuccess = { deleted ->
                if (!completed) {
                    completed = true
                    continuation.resume(deleted)
                }
            },
            onFailure = { errorName ->
                if (!completed) {
                    completed = true
                    continuation.resumeWithException(IndexedDbFailure(errorName))
                }
            },
        )
    }
}

private suspend fun awaitClear(database: JsAny) {
    awaitUnitOperation { success, failure ->
        clearIndexedDbStore(database, FORECAST_CACHE_STORE_NAME, success, failure)
    }
}

private suspend fun awaitUnitOperation(
    start: (onSuccess: () -> Unit, onFailure: (String) -> Unit) -> Unit,
) {
    suspendCancellableCoroutine { continuation ->
        var completed = false
        start(
            {
                if (!completed) {
                    completed = true
                    continuation.resume(Unit)
                }
            },
            { errorName ->
                if (!completed) {
                    completed = true
                    continuation.resumeWithException(IndexedDbFailure(errorName))
                }
            },
        )
    }
}

private fun IndexedDbFailure.asUnavailable(): StorageUnavailableException {
    return StorageUnavailableException("Browser IndexedDB operation failed: $errorName", this)
}

private class IndexedDbFailure(
    val errorName: String,
    cause: Throwable? = null,
) : RuntimeException(errorName, cause)

private fun forecastCacheKey(placeId: String, requestedModelApiName: String): String {
    return "${placeId.length}:$placeId$requestedModelApiName"
}

/** The key of the header of the forecast at [forecastKey]; the forecast keys start with a digit. */
private fun summaryKey(forecastKey: String): String = "$SUMMARY_KEY_PREFIX$forecastKey"

private const val SUMMARY_KEY_PREFIX = "summary:"

/** Kept like a forecast entry, with its time, so that the cleanup by age removes it with its forecast. */
private fun encodeSummaryEntry(record: ForecastSummaryRecord): String = buildJsonObject {
    put("recordSchemaVersion", JsonPrimitive(RECORD_SCHEMA_VERSION))
    put("fetchedAtMillis", JsonPrimitive(record.fetchedAtMillis))
    put(
        "summaryRecord",
        buildJsonObject {
            put("placeId", JsonPrimitive(record.placeId))
            put("requestedModelApiName", JsonPrimitive(record.requestedModelApiName))
            put("resolvedModelApiName", JsonPrimitive(record.resolvedModelApiName))
            put("fetchedAtMillis", JsonPrimitive(record.fetchedAtMillis))
            put("nextExpectedUpdateMillis", JsonPrimitive(record.nextExpectedUpdateMillis))
            record.modelRun?.let { put("modelRun", encodeModelRun(it)) }
            record.summaryJson?.let { put("summaryJson", JsonPrimitive(it)) }
        },
    )
}.toString()

private fun decodeSummaryEntryOrNull(raw: String): ForecastSummaryRecord? = try {
    val root = Json.parseToJsonElement(raw).jsonObject
    val record = root["summaryRecord"] as? JsonObject
    if (root["recordSchemaVersion"]?.jsonPrimitive?.intOrNull != RECORD_SCHEMA_VERSION || record == null) {
        null
    } else {
        ForecastSummaryRecord(
            placeId = record.requiredString("placeId"),
            requestedModelApiName = record.requiredString("requestedModelApiName"),
            resolvedModelApiName = record.requiredString("resolvedModelApiName"),
            fetchedAtMillis = record["fetchedAtMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            nextExpectedUpdateMillis = record["nextExpectedUpdateMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            modelRun = record.optionalModelRun(),
            summaryJson = (record["summaryJson"] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull,
        )
    }
} catch (_: IllegalArgumentException) {
    null
}

private fun encodeModelRun(run: ModelRun) = buildJsonObject {
    put("model", JsonPrimitive(run.keyModel.metaPath))
    put("initialisedAtMillis", JsonPrimitive(run.initialisedAtMillis))
    put("availableAtMillis", JsonPrimitive(run.availableAtMillis))
    put("updateIntervalMillis", JsonPrimitive(run.updateIntervalMillis))
}

private fun encodeIndexedDbEntry(record: ForecastCacheRecord): String {
    return buildJsonObject {
        put("recordSchemaVersion", JsonPrimitive(RECORD_SCHEMA_VERSION))
        put("fetchedAtMillis", JsonPrimitive(record.fetchedAtMillis))
        put("payloadJson", JsonPrimitive(encodeForecastCacheRecord(record)))
    }.toString()
}

private sealed interface IndexedDbEntryDecodeResult {
    data class Current(val record: ForecastCacheRecord) : IndexedDbEntryDecodeResult
    data object FutureSchema : IndexedDbEntryDecodeResult
    data object Malformed : IndexedDbEntryDecodeResult
}

private fun decodeIndexedDbEntry(raw: String): IndexedDbEntryDecodeResult {
    return try {
        val root = Json.parseToJsonElement(raw).jsonObject
        val schemaVersion = root["recordSchemaVersion"]?.jsonPrimitive?.intOrNull
            ?: return IndexedDbEntryDecodeResult.Malformed
        if (schemaVersion > RECORD_SCHEMA_VERSION) return IndexedDbEntryDecodeResult.FutureSchema
        if (schemaVersion != RECORD_SCHEMA_VERSION) return IndexedDbEntryDecodeResult.Malformed
        val fetchedAtMillis = root["fetchedAtMillis"]?.jsonPrimitive?.longOrNull
            ?: return IndexedDbEntryDecodeResult.Malformed
        val payloadJson = root["payloadJson"]
            ?.jsonPrimitive
            ?.takeIf(JsonPrimitive::isString)
            ?.contentOrNull
            ?: return IndexedDbEntryDecodeResult.Malformed
        val record = decodeForecastCacheRecordOrNull(payloadJson)
            ?.takeIf { it.fetchedAtMillis == fetchedAtMillis }
            ?: return IndexedDbEntryDecodeResult.Malformed
        IndexedDbEntryDecodeResult.Current(record)
    } catch (_: IllegalArgumentException) {
        IndexedDbEntryDecodeResult.Malformed
    }
}

private fun encodeForecastCacheRecord(record: ForecastCacheRecord): String {
    return buildJsonObject {
        put("placeId", JsonPrimitive(record.placeId))
        put("requestedModelApiName", JsonPrimitive(record.requestedModelApiName))
        put("resolvedModelApiName", JsonPrimitive(record.resolvedModelApiName))
        put("forecastDays", JsonPrimitive(record.forecastDays))
        put("hourlyDataJson", JsonPrimitive(record.hourlyDataJson))
        put("fetchedAtMillis", JsonPrimitive(record.fetchedAtMillis))
        put("nextExpectedUpdateMillis", JsonPrimitive(record.nextExpectedUpdateMillis))
        record.modelRun?.let { put("modelRun", encodeModelRun(it)) }
        record.summaryJson?.let { put("summaryJson", JsonPrimitive(it)) }
    }.toString()
}

/** The saved run, or null when the record has none (saved before) or it cannot be read. */
private fun JsonObject.optionalModelRun(): ModelRun? {
    val run = this["modelRun"] as? JsonObject ?: return null
    val keyModel = (run["model"] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull
        ?.let(KeyModel::fromMetaPath) ?: return null
    return ModelRun(
        keyModel = keyModel,
        initialisedAtMillis = (run["initialisedAtMillis"] as? JsonPrimitive)?.longOrNull ?: return null,
        availableAtMillis = (run["availableAtMillis"] as? JsonPrimitive)?.longOrNull ?: return null,
        updateIntervalMillis = (run["updateIntervalMillis"] as? JsonPrimitive)?.longOrNull ?: return null,
    )
}

private fun decodeForecastCacheRecordOrNull(raw: String): ForecastCacheRecord? {
    return try {
        val root = Json.parseToJsonElement(raw).jsonObject
        ForecastCacheRecord(
            placeId = root.requiredString("placeId"),
            requestedModelApiName = root.requiredString("requestedModelApiName"),
            resolvedModelApiName = root.requiredString("resolvedModelApiName"),
            forecastDays = root["forecastDays"]?.jsonPrimitive?.intOrNull ?: return null,
            hourlyDataJson = root.requiredString("hourlyDataJson"),
            fetchedAtMillis = root["fetchedAtMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            nextExpectedUpdateMillis = root["nextExpectedUpdateMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            modelRun = root.optionalModelRun(),
            // Saved before the list of places, or not calculated yet.
            summaryJson = (root["summaryJson"] as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull,
        )
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun JsonObject.requiredString(name: String): String {
    return this[name]
        ?.jsonPrimitive
        ?.takeIf(JsonPrimitive::isString)
        ?.contentOrNull
        ?: throw IllegalArgumentException("Missing string field: $name")
}
