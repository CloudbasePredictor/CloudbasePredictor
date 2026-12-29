package com.cloudbasepredictor.ui.screens.forecast

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.foehn.FoehnStateSource
import com.cloudbasepredictor.data.forecast.ForecastCacheGeneration
import com.cloudbasepredictor.data.forecast.ForecastRepository
import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.places.NoPlacesOverviewSource
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class ForecastViewModelTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val viewModelStore = ViewModelStore()
    private var eventCollectionJob: Job? = null

    @After
    fun tearDown() {
        instrumentation.runOnMainSync {
            eventCollectionJob?.cancel()
            viewModelStore.clear()
        }
    }

    @Test
    fun selectingModelWhileLoadingCancelsPreviousRequestAndStartsNewOne() {
        val forecastRepository = BlockingForecastRepository()
        val networkErrorReceived = CountDownLatch(1)
        lateinit var viewModel: ForecastViewModel

        instrumentation.runOnMainSync {
            viewModel = createForecastViewModel(forecastRepository)
            viewModel.setPlaceLocation(PlaceLocation(47.7181, 12.5497))
            eventCollectionJob = CoroutineScope(Dispatchers.Main.immediate).launch {
                viewModel.networkErrorEvent.collect {
                    networkErrorReceived.countDown()
                }
            }
        }

        assertTrue(
            "Initial model request did not start",
            forecastRepository.initialRequestStarted.await(5, TimeUnit.SECONDS),
        )

        instrumentation.runOnMainSync {
            viewModel.selectModel(ForecastModel.ICON_D2)
        }

        assertTrue(
            "Initial model request was not cancelled",
            forecastRepository.initialRequestCancelled.await(5, TimeUnit.SECONDS),
        )
        assertTrue(
            "New model request did not start",
            forecastRepository.nextRequestStarted.await(5, TimeUnit.SECONDS),
        )
        assertEquals(
            listOf(ForecastModel.ICON_SEAMLESS, ForecastModel.ICON_D2),
            forecastRepository.requestedModels.toList(),
        )
        assertFalse(
            "Cancelling the stale model request should not emit a network error",
            networkErrorReceived.await(300, TimeUnit.MILLISECONDS),
        )
    }

    @Test
    fun savingFavoriteWhileLoadingDoesNotRestartSameLocationRequest() {
        val forecastRepository = SameLocationBlockingForecastRepository()
        val placeRepository = FakePlaceRepository()
        lateinit var viewModel: ForecastViewModel

        instrumentation.runOnMainSync {
            viewModel = createForecastViewModel(
                forecastRepository = forecastRepository,
                placeRepository = placeRepository,
            )
            viewModel.setPlaceLocation(PlaceLocation(47.7181, 12.5497))
        }

        assertTrue(
            "Initial forecast request did not start",
            forecastRepository.initialRequestStarted.await(5, TimeUnit.SECONDS),
        )

        instrumentation.runOnMainSync {
            viewModel.saveFavorite("Saved launch")
        }

        assertFalse(
            "Saving a favorite should not restart an in-flight request for the same forecast location",
            forecastRepository.secondRequestStarted.await(300, TimeUnit.MILLISECONDS),
        )
        assertEquals(1, forecastRepository.requestCount.get())
    }

    private fun createForecastViewModel(
        forecastRepository: ForecastRepository,
        placeRepository: PlaceRepository = FakePlaceRepository(),
    ): ForecastViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: kotlin.reflect.KClass<T>, extras: CreationExtras): T {
                return ForecastViewModel(
                    forecastRepository = forecastRepository,
                    placeRepository = placeRepository,
                    forecastModeRepository = FakeForecastModeRepository(),
                    userPreferences = UserPreferences(InMemoryKeyValueStorage()),
                    forecastViewportRepository = FakeForecastViewportRepository(),
                    stuveHours = StuveHourStore(InMemoryKeyValueStorage()),
                    foehnStates = FoehnStateSource { _, _ -> flowOf(null) },
                    stringResources = FakeAppStringResources(),
                    clock = System::currentTimeMillis,
                    savedState = SavedStateHandle(),
                    placesOverviewSource = NoPlacesOverviewSource,
                    deviceLocationState = DeviceLocationState(),
                    terrainMessages = TerrainMessages(),
                    recentPlaces = RecentPlacesStore(InMemoryKeyValueStorage(), System::currentTimeMillis),
                    networkConnection = { flowOf(true) },
                ) as T
            }
        }

        return ViewModelProvider.create(viewModelStore, factory)[ForecastViewModel::class]
    }
}

private class BlockingForecastRepository : ForecastRepository {
    val initialRequestStarted = CountDownLatch(1)
    val initialRequestCancelled = CountDownLatch(1)
    val nextRequestStarted = CountDownLatch(1)
    val requestedModels = CopyOnWriteArrayList<ForecastModel>()

    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot {
        requestedModels.add(model)
        if (model == ForecastModel.ICON_SEAMLESS) {
            initialRequestStarted.countDown()
            suspendCancellableCoroutine<Unit> { continuation ->
                continuation.invokeOnCancellation {
                    initialRequestCancelled.countDown()
                }
            }
        } else {
            nextRequestStarted.countDown()
        }
        return ForecastSnapshot(updatedAtUtcMillis = 0)
    }

    override val cacheGeneration: Flow<ForecastCacheGeneration> =
        flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

    override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> = flowOf(snapshot)

    override suspend fun clearAllCaches() = Unit
}

private class SameLocationBlockingForecastRepository : ForecastRepository {
    val initialRequestStarted = CountDownLatch(1)
    val secondRequestStarted = CountDownLatch(1)
    val requestCount = AtomicInteger(0)

    override suspend fun loadForecast(
        place: SavedPlace,
        forceRefresh: Boolean,
        model: ForecastModel,
        forecastDays: Int,
    ): ForecastSnapshot {
        val startedRequestCount = requestCount.incrementAndGet()
        if (startedRequestCount == 1) {
            initialRequestStarted.countDown()
            suspendCancellableCoroutine<Unit> { }
        } else {
            secondRequestStarted.countDown()
        }
        return ForecastSnapshot(updatedAtUtcMillis = 0)
    }

    override val cacheGeneration: Flow<ForecastCacheGeneration> =
        flowOf(ForecastCacheGeneration(DataSourcePreference.REAL, 0))

    override fun peek(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override suspend fun savedForecast(place: SavedPlace, model: ForecastModel): ForecastSnapshot? = null

    override fun withTerrain(place: SavedPlace, snapshot: ForecastSnapshot): Flow<ForecastSnapshot> = flowOf(snapshot)

    override suspend fun clearAllCaches() = Unit
}
