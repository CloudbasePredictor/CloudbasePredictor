package com.cloudbasepredictor.web.forecast

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.cloudbasepredictor.data.forecast.ForecastLoadController
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.forecast.WebForecastTestData.NOW_MILLIS
import com.cloudbasepredictor.web.forecast.WebForecastTestData.sampleHourlyData
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CurrentForecastStateTest {
    @Test
    fun anotherModelNeverShowsTheForecastOfTheModelBefore() = runTest {
        val frames = BroadcastFrameClock()
        val recomposer = Recomposer(backgroundScope.coroutineContext + frames)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler) + frames, CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        var model by mutableStateOf(ForecastModel.ICON_D2)
        val shown = mutableListOf<Pair<ForecastModel, ForecastModel?>>()
        val composition = Composition(NoNodes, recomposer)

        composition.setContent {
            val current = model
            val controller = remember(current) {
                ForecastLoadController(
                    fetch = { current },
                    refreshAtMillis = { _, now -> now + 1.seconds.inWholeMilliseconds },
                    nowMillis = { 0L },
                    // The first model has answered, the second one is still asked.
                    initial = current.takeIf { it == ForecastModel.ICON_D2 },
                )
            }
            shown += current to controller.currentState().value
        }
        model = ForecastModel.GFS_SEAMLESS
        Snapshot.sendApplyNotifications()
        testScheduler.runCurrent()
        frames.sendFrame(0L)
        testScheduler.runCurrent()
        composition.dispose()

        assertEquals(
            listOf(ForecastModel.ICON_D2 to ForecastModel.ICON_D2, ForecastModel.GFS_SEAMLESS to null),
            shown.toList(),
        )
    }

    @Test
    fun switchingModeAndChangingHeightReuseTheUnaffectedCharts() = runTest {
        val frames = BroadcastFrameClock()
        val recomposer = Recomposer(backgroundScope.coroutineContext + frames)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler) + frames, CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        val data = sampleHourlyData()
        val result = WebForecastResult(data, ForecastModel.ICON_D2, NOW_MILLIS)
        var route by mutableStateOf(WebRouteState(location = PlaceLocation(data.latitude, data.longitude)))
        var height by mutableFloatStateOf(4f)
        var shown: ForecastReadyUiState? = null
        val composition = Composition(NoNodes, recomposer)

        fun recompose(frameNanos: Long) {
            Snapshot.sendApplyNotifications()
            testScheduler.runCurrent()
            frames.sendFrame(frameNanos)
            testScheduler.runCurrent()
        }

        try {
            composition.setContent {
                val ready = rememberReadyState(
                    routeState = route,
                    stuveHour = 12,
                    result = result,
                    foehn = null,
                    isLoading = false,
                    refreshError = null,
                    readClock = { NOW_MILLIS },
                    visibleTopAltitudeKm = height,
                    preferences = WebPreferencesState(),
                    favoritePlaces = emptyList(),
                    onRouteChanged = { route = it },
                    onDayUnavailable = {},
                )
                SideEffect { shown = ready }
            }
            val initial = assertNotNull(shown)
            route = route.copy(mode = ForecastMode.WIND)
            recompose(frameNanos = 0L)
            val wind = assertNotNull(shown)
            assertEquals(ForecastMode.WIND, wind.selectedForecastMode)
            assertSame(initial.windChart, wind.windChart, "Wind chart after switching modes")
            assertOtherChartsReused(initial, wind)

            val zoomedHeight = 5f
            height = zoomedHeight
            recompose(frameNanos = 1L)
            val zoomed = assertNotNull(shown)
            assertEquals(zoomedHeight, zoomed.chartViewport.visibleTopAltitudeKm)
            assertNotSame(wind.windChart, zoomed.windChart, "Wind chart after changing height")
            assertOtherChartsReused(wind, zoomed)
        } finally {
            composition.dispose()
        }
    }

    private fun assertOtherChartsReused(before: ForecastReadyUiState, after: ForecastReadyUiState) {
        assertSame(before.thermicChart, after.thermicChart)
        assertSame(before.stuveChart, after.stuveChart)
        assertSame(before.cloudChart, after.cloudChart)
    }

    private object NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
