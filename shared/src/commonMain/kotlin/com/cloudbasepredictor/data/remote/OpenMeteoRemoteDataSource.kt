package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.foehn.FOEHN_TIME_ZONE
import com.cloudbasepredictor.data.foehn.FoehnPressureSeries
import com.cloudbasepredictor.data.foehn.toFoehnPressureSeries
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.forecastDaysAsked
import io.ktor.http.HttpStatusCode

class OpenMeteoRemoteDataSource(
    private val openMeteoApi: OpenMeteoApi,
) {
    /**
     * Fetch hourly + pressure-level forecast for a specific weather model.
     *
     * If [model] is [ForecastModel.BEST_MATCH], the `models` query parameter is omitted
     * so Open-Meteo auto-selects the best model for the location.
     *
     * @return [HourlyForecastData] ready for chart construction.
     * @throws RemoteApiException on an API error (e.g. 400 if a model is unavailable for a region).
     */
    suspend fun getHourlyForecast(
        latitude: Double,
        longitude: Double,
        model: ForecastModel,
        forecastDays: Int = 7,
    ): HourlyForecastData = getHourlyForecast(latitude, longitude, model, forecastDays, forecastVariables(model))

    private suspend fun getHourlyForecast(
        latitude: Double,
        longitude: Double,
        model: ForecastModel,
        forecastDays: Int,
        variables: ForecastVariables,
    ): HourlyForecastData {
        val modelParam = if (model == ForecastModel.BEST_MATCH) null else model.apiName
        val response = openMeteoApi.getHourlyForecast(
            latitude = latitude,
            longitude = longitude,
            hourly = variables.hourly.joinToString(","),
            daily = variables.daily.joinToString(","),
            models = modelParam,
            forecastDays = forecastDays,
        )
        return try {
            response.toHourlyForecastData()
        } catch (exception: IllegalArgumentException) {
            throw InvalidRemoteDataException(exception)
        }
    }

    /**
     * The sea-level pressure, the 2 m relative humidity and, for the cold-air step, the 2 m temperature at the fixed
     * points of [sector] for the days with foehn levels, always from `icon_seamless`: one request of one weighted call
     * per point (the variables and the 5 days stay within one call). No coordinate of the user goes into this request.
     */
    suspend fun getFoehnPressure(sector: FoehnSector): FoehnPressureSeries {
        val answers = openMeteoApi.getSeaLevelPressure(
            points = sector.points.map { point -> GeoPoint(point.coordinate.latitude, point.coordinate.longitude) },
            model = ForecastModel.ICON_SEAMLESS.apiName,
            forecastDays = FOEHN_FORECAST_DAYS,
            timezone = FOEHN_TIME_ZONE,
            withHumidity = sector.needsHumidity,
            withTemperature = sector.needsTemperature,
        )
        return try {
            answers.toFoehnPressureSeries(sector)
        } catch (exception: IllegalArgumentException) {
            throw InvalidRemoteDataException(exception)
        }
    }

    /**
     * Fetch hourly forecast, falling back through the model's fallback chain
     * if the requested model is not available for that location: the service refuses it, or, at the edge of
     * the area of a regional model, answers without any temperature. When the service rejects a
     * variable name instead, the request is repeated once with the reduced variable list.
     *
     * The requested model is asked for [forecastDays]; a fallback model for its own horizon, so the days
     * follow the model that answers (see [forecastDaysAsked]).
     *
     * Returns a pair of (actualModel, forecastData).
     */
    @Suppress("ThrowsCount")
    suspend fun getHourlyForecastWithFallback(
        latitude: Double,
        longitude: Double,
        requestedModel: ForecastModel,
        forecastDays: Int = 7,
    ): Pair<ForecastModel, HourlyForecastData> {
        var currentModel = requestedModel
        var variables = forecastVariables(currentModel)
        while (true) {
            try {
                val days = forecastDaysAsked(requestedModel, currentModel, forecastDays)
                val data = getHourlyForecast(latitude, longitude, currentModel, days, variables)
                val hours = data.hourlyPoints
                val isOutsideArea = hours.isNotEmpty() && hours.all { it.temperature2mC == null }
                if (!isOutsideArea || currentModel == ForecastModel.BEST_MATCH) return currentModel to data
                currentModel = ForecastModel.fallbackFor(currentModel)
                variables = forecastVariables(currentModel)
            } catch (exception: RemoteApiException) {
                if (exception.statusCode != HttpStatusCode.BadRequest.value) throw exception
                val rejected = variables.namesIn(exception.reason)
                when {
                    rejected.isNotEmpty() && variables.isReduced -> throw InvalidRemoteDataException(exception)
                    rejected.isNotEmpty() -> variables = variables.reducedWithout(rejected)
                    currentModel != ForecastModel.BEST_MATCH -> {
                        currentModel = ForecastModel.fallbackFor(currentModel)
                        variables = forecastVariables(currentModel)
                    }
                    else -> throw exception
                }
            }
        }
    }
}
