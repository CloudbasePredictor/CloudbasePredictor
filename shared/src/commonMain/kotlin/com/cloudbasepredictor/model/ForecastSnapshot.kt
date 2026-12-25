package com.cloudbasepredictor.model

import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.remote.HourlyForecastData

const val DEFAULT_FORECAST_DAYS = 14

/** The days a forecast of this model asks for and shows: its horizon, at most [DEFAULT_FORECAST_DAYS]. */
val ForecastModel.forecastHorizonDays: Int
    get() = availableForecastDays.coerceIn(1, DEFAULT_FORECAST_DAYS)

/**
 * The days a request for [requestedModel] over [forecastDays] asked of [resolvedModel]: a fallback model is
 * asked for its own horizon.
 */
fun forecastDaysAsked(requestedModel: ForecastModel, resolvedModel: ForecastModel, forecastDays: Int): Int =
    if (resolvedModel == requestedModel) forecastDays else resolvedModel.forecastHorizonDays

data class ForecastSnapshot(
    val updatedAtUtcMillis: Long,
    /** Hourly, pressure-level and daily data. */
    val hourlyData: HourlyForecastData? = null,
    /** The weather model that was actually used (may differ from requested after fallback). */
    val resolvedModel: ForecastModel? = null,
    /** The days the download asked for; days after a gap in the data are missing from [hourlyData]. */
    val forecastDays: Int = DEFAULT_FORECAST_DAYS,
    /** The model run of the data, or null when it is not known. */
    val modelRun: ModelRun? = null,
)
