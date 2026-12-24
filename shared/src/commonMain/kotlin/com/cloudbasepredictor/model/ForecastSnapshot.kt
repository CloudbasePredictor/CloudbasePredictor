package com.cloudbasepredictor.model

import com.cloudbasepredictor.data.remote.HourlyForecastData

const val DEFAULT_FORECAST_DAYS = 14

data class ForecastSnapshot(
    val days: List<DailyForecast>,
    val updatedAtUtcMillis: Long,
    /** Hourly + pressure-level data. Null for the "Fake" data source, which makes only daily values. */
    val hourlyData: HourlyForecastData? = null,
    /** The weather model that was actually used (may differ from requested after fallback). */
    val resolvedModel: ForecastModel? = null,
    /** Number of forecast days currently cached for this place/model. */
    val forecastDays: Int = DEFAULT_FORECAST_DAYS,
)
