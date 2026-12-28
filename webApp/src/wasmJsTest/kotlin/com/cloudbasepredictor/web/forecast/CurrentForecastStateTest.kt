package com.cloudbasepredictor.web.forecast

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.cloudbasepredictor.data.forecast.ForecastLoadController
import com.cloudbasepredictor.model.ForecastModel
import kotlin.test.Test
import kotlin.test.assertEquals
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

    private object NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
