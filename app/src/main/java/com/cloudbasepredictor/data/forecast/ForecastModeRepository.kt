package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastMode
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface ForecastModeRepository {
    val selectedMode: StateFlow<ForecastMode>

    fun selectMode(mode: ForecastMode)

    /** Brings back the chart of a forecast that Android ended in the background, unless one was chosen since. */
    fun restoreMode(mode: ForecastMode)
}

@SingleIn(AppScope::class)
class InMemoryForecastModeRepository @Inject constructor() : ForecastModeRepository {
    private val mutableSelectedMode = MutableStateFlow(ForecastMode.THERMIC)
    private var isChosen = false

    override val selectedMode: StateFlow<ForecastMode> = mutableSelectedMode.asStateFlow()

    override fun selectMode(mode: ForecastMode) {
        isChosen = true
        mutableSelectedMode.value = mode
    }

    override fun restoreMode(mode: ForecastMode) {
        if (!isChosen) selectMode(mode)
    }
}
