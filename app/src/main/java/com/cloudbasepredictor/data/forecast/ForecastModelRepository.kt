package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.model.ForecastModel
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

interface ForecastModelRepository {
    val selectedModel: StateFlow<ForecastModel>

    fun selectModel(model: ForecastModel)
}

@SingleIn(AppScope::class)
class InMemoryForecastModelRepository @Inject constructor(
    private val preferences: UserPreferences,
) : ForecastModelRepository {
    override val selectedModel: StateFlow<ForecastModel> = preferences.forecastModel

    override fun selectModel(model: ForecastModel) = preferences.selectForecastModel(model)
}
