package com.cloudbasepredictor.ui.screens.forecast

import androidx.annotation.StringRes
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastLoadError

/** Short enough for a toast; the caption already shows how old the forecast is. */
@StringRes
internal fun forecastRefreshErrorMessage(error: ForecastLoadError): Int =
    if (error == ForecastLoadError.Offline) {
        R.string.forecast_refresh_failed_offline
    } else {
        R.string.forecast_refresh_failed
    }

@StringRes
internal fun forecastLoadErrorMessage(error: ForecastLoadError): Int = when (error) {
    ForecastLoadError.Offline -> R.string.forecast_error_offline
    ForecastLoadError.Timeout -> R.string.forecast_error_timeout
    is ForecastLoadError.RateLimited -> R.string.forecast_error_rate_limited
    is ForecastLoadError.ServerError -> R.string.forecast_error_server
    ForecastLoadError.ModelUnavailable -> R.string.forecast_error_model_unavailable
    ForecastLoadError.InvalidData -> R.string.forecast_error_invalid_data
}
