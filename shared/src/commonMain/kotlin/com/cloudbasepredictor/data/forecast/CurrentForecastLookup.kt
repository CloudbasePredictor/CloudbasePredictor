package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays

/** True when the whole forecast of [place] shows without a download, from memory or saved. Makes no request. */
suspend fun ForecastRepository.hasCurrentForecast(
    place: SavedPlace,
    model: ForecastModel,
    nowMillis: Long,
): Boolean = peek(place, model)?.isCurrent(model, model.forecastHorizonDays, nowMillis) == true ||
    savedForecast(place, model)?.takeIf { it.isCurrent(model, model.forecastHorizonDays, nowMillis) }
        ?.run { hourlyData?.hasCompleteDays(forecastDays) } == true
