package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.expiresAtMillis
import com.cloudbasepredictor.data.forecast.isForecastOutdated
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot

/** A loaded forecast as the presentation of the web app takes it. */
data class WebForecastResult(
    val hourlyData: HourlyForecastData,
    val resolvedModel: ForecastModel,
    val fetchedAtMillis: Long,
    /** The next expected model update or midnight at the forecast location. */
    val expiresAtMillis: Long = Long.MAX_VALUE,
    /** The model run of the data, or null when it is not known. */
    val modelRun: ModelRun? = null,
) {
    /** True when the day [dayIndex] days after today is outdated at [nowMillis]; see [isForecastOutdated]. */
    fun isOutdatedFor(dayIndex: Int, nowMillis: Long): Boolean =
        isForecastOutdated(nowMillis, fetchedAtMillis, expiresAtMillis, modelRun, dayIndex)
}

/** This forecast, loaded for [requestedModel], for the presentation; null without hourly data. */
fun ForecastSnapshot.toWebForecastResult(requestedModel: ForecastModel): WebForecastResult? = hourlyData?.let {
    WebForecastResult(
        hourlyData = it,
        resolvedModel = resolvedModel ?: requestedModel,
        fetchedAtMillis = updatedAtUtcMillis,
        expiresAtMillis = expiresAtMillis(requestedModel),
        modelRun = modelRun,
    )
}
