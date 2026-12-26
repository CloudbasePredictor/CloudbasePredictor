package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest

class ForecastRepositoryLoadControllerTest {
    @Test
    fun aRejectedForecastIsLoadedAgainAndNotTakenFromMemory() = runTest {
        val repository = MemoryRepository()
        var isRejected = true
        val controller = forecastLoadController(
            repository = repository,
            place = SavedPlace.fromCoordinates(47.66, 11.52),
            model = ForecastModel.ICON_SEAMLESS,
            nowMillis = { NOW },
            accept = { if (isRejected) throw IncompleteForecastDataException() },
        )
        assertFalse(controller.load())
        assertEquals(ForecastLoadError.InvalidData, controller.state.value.error)
        isRejected = false

        assertTrue(controller.load(forceRefresh = true))

        assertEquals(listOf(false, true), repository.loads)
    }

    /** Every load leaves a current forecast in memory. */
    private class MemoryRepository : ForecastRepository {
        /** The loads asked for, each with its forceRefresh. */
        val loads = mutableListOf<Boolean>()
        private var inMemory: ForecastSnapshot? = null

        override suspend fun loadForecast(
            place: SavedPlace,
            forceRefresh: Boolean,
            model: ForecastModel,
            forecastDays: Int,
        ): ForecastSnapshot {
            loads += forceRefresh
            return ForecastSnapshot(updatedAtUtcMillis = NOW, resolvedModel = model).also { inMemory = it }
        }

        override val cacheGeneration: Flow<ForecastCacheGeneration> =
            flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

        override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = inMemory

        override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

        override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> =
            flowOf(snapshot)

        override suspend fun clearAllCaches() = Unit
    }

    private companion object {
        const val NOW = 1_783_771_200_000L
    }
}
