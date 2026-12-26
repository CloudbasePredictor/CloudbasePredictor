package com.cloudbasepredictor.data.local

import androidx.room.Entity

@Entity(
    tableName = "forecast_cache",
    primaryKeys = ["placeId", "modelApiName"],
)
data class CachedForecastEntity(
    val placeId: String,
    val modelApiName: String,
    val resolvedModelApiName: String,
    val forecastDays: Int,
    val hourlyDataJson: String,
    val fetchedAtMillis: Long,
    val nextExpectedUpdateMillis: Long,
    /** The metadata path of the run's model; the run columns are all set or all null. */
    val modelRunModel: String? = null,
    val modelRunInitialisedAtMillis: Long? = null,
    val modelRunAvailableAtMillis: Long? = null,
    val modelRunUpdateIntervalMillis: Long? = null,
    /** The days for the list of places; null until they are calculated, and for rows saved before version 5. */
    val summaryJson: String? = null,
)
