package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.HourlyPoint
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest

class CurrentForecastLookupTest {
    @Test
    fun aCurrentForecastInMemoryOrSavedNeedsNoDownload() = runTest {
        assertTrue(KeptForecasts(inMemory = forecast()).isFound())
        assertTrue(KeptForecasts(saved = forecast()).isFound())
        assertTrue(KeptForecasts(inMemory = forecast(fetchedAt = NOW - WEEK), saved = forecast()).isFound())
    }

    @Test
    fun anOldOrShortForecastOrNoneNeedsADownload() = runTest {
        assertFalse(KeptForecasts().isFound())
        assertFalse(KeptForecasts(inMemory = forecast(fetchedAt = NOW - WEEK)).isFound())
        assertFalse(KeptForecasts(saved = forecast(days = 1)).isFound())
    }

    /** The repository downloads it too; see [SavedForecast.isCurrent]. */
    @Test
    fun aSavedForecastWithAGapNeedsADownload() = runTest {
        assertFalse(KeptForecasts(saved = forecast(noonOfLastDay = null)).isFound())
        assertFalse(KeptForecasts(saved = forecast().copy(hourlyData = null)).isFound())
    }

    private suspend fun ForecastRepository.isFound() =
        hasCurrentForecast(SavedPlace.fromCoordinates(47.66, 11.52), MODEL, NOW)

    /** Two days with their data at noon. */
    private fun forecast(
        fetchedAt: Long = NOW,
        days: Int = MODEL.forecastHorizonDays,
        noonOfLastDay: Double? = 15.0,
    ) = ForecastSnapshot(
        updatedAtUtcMillis = fetchedAt,
        hourlyData = HourlyForecastData(
            latitude = 47.66,
            longitude = 11.52,
            elevation = 700.0,
            hourlyPoints = listOf(noon("2026-07-11", 15.0), noon("2026-07-12", noonOfLastDay)),
            dailyForecasts = listOf("2026-07-11", "2026-07-12").map { DailyForecast(it, 20.0, 8.0, 1) },
        ),
        resolvedModel = MODEL,
        forecastDays = days,
    )

    private fun noon(date: String, temperature: Double?) = HourlyPoint(
        date = date,
        hour = 12,
        temperature2mC = temperature,
        dewPoint2mC = 8.0,
        cloudCoverLowPercent = null,
        cloudCoverMidPercent = null,
        cloudCoverHighPercent = null,
        precipitationMm = null,
        precipitationProbabilityPercent = null,
        windSpeed10mKmh = 12.0,
        windDirection10mDeg = 240.0,
        capeJKg = null,
        freezingLevelHeightM = null,
        pressureLevels = emptyList(),
    )

    /** Fails on every load: the lookup makes no request. */
    private class KeptForecasts(
        private val inMemory: ForecastSnapshot? = null,
        private val saved: ForecastSnapshot? = null,
    ) : ForecastRepository {
        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot = error("The lookup must not load a forecast.")

        override val cacheGeneration: Flow<ForecastCacheGeneration> = emptyFlow()

        override fun peek(place: SavedPlace, model: ForecastModel) = inMemory

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel) = saved

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> = emptyFlow()

        override suspend fun clearAllCaches() = Unit
    }

    private companion object {
        val MODEL = ForecastModel.ICON_SEAMLESS
        const val NOW = 1_783_771_200_000L
        const val WEEK = 7 * 24 * 60 * 60 * 1_000L
    }
}
