package com.cloudbasepredictor.data.forecast

/** Serialized durable forecast cache record shared by Android and web. */
data class ForecastCacheRecord(
    val placeId: String,
    val requestedModelApiName: String,
    val resolvedModelApiName: String,
    val forecastDays: Int,
    val hourlyDataJson: String,
    val fetchedAtMillis: Long,
    val nextExpectedUpdateMillis: Long,
    /** The run the forecast comes from; null when it was not known or the record is older. */
    val modelRun: ModelRun? = null,
    /** The days of the forecast for the list of places, see `ForecastSummary`; null until it is calculated. */
    val summaryJson: String? = null,
) {
    fun toSummaryRecord() = ForecastSummaryRecord(
        placeId = placeId,
        requestedModelApiName = requestedModelApiName,
        resolvedModelApiName = resolvedModelApiName,
        fetchedAtMillis = fetchedAtMillis,
        nextExpectedUpdateMillis = nextExpectedUpdateMillis,
        modelRun = modelRun,
        summaryJson = summaryJson,
    )
}

/** A [ForecastCacheRecord] without its hourly data: what the list of places reads. */
data class ForecastSummaryRecord(
    val placeId: String,
    val requestedModelApiName: String,
    val resolvedModelApiName: String,
    val fetchedAtMillis: Long,
    val nextExpectedUpdateMillis: Long,
    val modelRun: ModelRun? = null,
    val summaryJson: String? = null,
)

interface ForecastCacheStore {
    suspend fun read(
        placeId: String,
        requestedModelApiName: String,
    ): ForecastCacheRecord?

    suspend fun upsert(record: ForecastCacheRecord)

    /** The saved forecasts of [placeIds] without their hourly data; a place without one is left out. */
    suspend fun readSummaries(placeIds: List<String>, requestedModelApiName: String): List<ForecastSummaryRecord> =
        placeIds.mapNotNull { read(it, requestedModelApiName)?.toSummaryRecord() }

    /** Keeps [summaryJson] with the saved forecast downloaded at [fetchedAtMillis]; a newer one is left alone. */
    suspend fun writeSummary(
        placeId: String,
        requestedModelApiName: String,
        fetchedAtMillis: Long,
        summaryJson: String,
    ) {
        val record = read(placeId, requestedModelApiName) ?: return
        if (record.fetchedAtMillis == fetchedAtMillis) upsert(record.copy(summaryJson = summaryJson))
    }

    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    suspend fun deleteAll()
}
