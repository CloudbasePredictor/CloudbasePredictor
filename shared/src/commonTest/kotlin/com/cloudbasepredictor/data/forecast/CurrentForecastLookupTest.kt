package com.cloudbasepredictor.data.forecast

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

    private suspend fun ForecastRepository.isFound() =
        hasCurrentForecast(SavedPlace.fromCoordinates(47.66, 11.52), MODEL, NOW)

    private fun forecast(fetchedAt: Long = NOW, days: Int = MODEL.forecastHorizonDays) =
        ForecastSnapshot(updatedAtUtcMillis = fetchedAt, resolvedModel = MODEL, forecastDays = days)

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
