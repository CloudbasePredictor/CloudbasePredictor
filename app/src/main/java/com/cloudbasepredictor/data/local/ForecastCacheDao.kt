package com.cloudbasepredictor.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface ForecastCacheDao {

    @Query("SELECT * FROM forecast_cache WHERE placeId = :placeId AND modelApiName = :modelApiName LIMIT 1")
    suspend fun getCachedForecast(placeId: String, modelApiName: String): CachedForecastEntity?

    @Upsert
    suspend fun upsertForecast(entity: CachedForecastEntity)

    /** The saved forecasts of [placeIds] without their hourly data. */
    @Query(
        """
        SELECT placeId, modelApiName, resolvedModelApiName, fetchedAtMillis, nextExpectedUpdateMillis,
            modelRunModel, modelRunInitialisedAtMillis, modelRunAvailableAtMillis, modelRunUpdateIntervalMillis,
            summaryJson
        FROM forecast_cache WHERE placeId IN (:placeIds) AND modelApiName = :modelApiName
        """,
    )
    suspend fun getSummaries(placeIds: List<String>, modelApiName: String): List<CachedForecastSummary>

    @Query(
        """
        UPDATE forecast_cache SET summaryJson = :summaryJson
        WHERE placeId = :placeId AND modelApiName = :modelApiName AND fetchedAtMillis = :fetchedAtMillis
        """,
    )
    suspend fun updateSummary(placeId: String, modelApiName: String, fetchedAtMillis: Long, summaryJson: String)

    @Query("DELETE FROM forecast_cache WHERE fetchedAtMillis < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long): Int

    @Query("SELECT COUNT(*) FROM forecast_cache")
    suspend fun count(): Int

    /**
     * Keeps the latest forecast of each favorite and the [maxRows] newest of the others, always with
     * the row just written. A download time after [latestMillis] comes from a wrong device clock and
     * ranks below all others. The foehn answers, one small row per sector of the Alps, are kept like
     * favorites: they neither take a place of the others nor give way to them.
     */
    @Query(
        """
        DELETE FROM forecast_cache WHERE rowid IN (
            SELECT rowid FROM forecast_cache AS entry
            WHERE (placeId NOT IN (SELECT id FROM saved_places WHERE isFavorite = 1)
                    AND placeId NOT LIKE 'foehn:%')
                OR EXISTS (
                    SELECT 1 FROM forecast_cache AS newer
                    WHERE newer.placeId = entry.placeId
                        AND CASE WHEN newer.fetchedAtMillis > :latestMillis THEN -newer.fetchedAtMillis
                            ELSE newer.fetchedAtMillis END
                        > CASE WHEN entry.fetchedAtMillis > :latestMillis THEN -entry.fetchedAtMillis
                            ELSE entry.fetchedAtMillis END
                )
            ORDER BY placeId = :writtenPlaceId AND modelApiName = :writtenModelApiName DESC,
                CASE WHEN fetchedAtMillis > :latestMillis THEN -fetchedAtMillis ELSE fetchedAtMillis END DESC
            LIMIT -1 OFFSET :maxRows
        )
        """,
    )
    suspend fun deleteBeyond(
        maxRows: Int,
        writtenPlaceId: String,
        writtenModelApiName: String,
        latestMillis: Long,
    ): Int

    @Query("DELETE FROM forecast_cache")
    suspend fun deleteAll()
}

/** A row of [CachedForecastEntity] without its hourly data. */
data class CachedForecastSummary(
    val placeId: String,
    val modelApiName: String,
    val resolvedModelApiName: String,
    val fetchedAtMillis: Long,
    val nextExpectedUpdateMillis: Long,
    val modelRunModel: String?,
    val modelRunInitialisedAtMillis: Long?,
    val modelRunAvailableAtMillis: Long?,
    val modelRunUpdateIntervalMillis: Long?,
    val summaryJson: String?,
)
