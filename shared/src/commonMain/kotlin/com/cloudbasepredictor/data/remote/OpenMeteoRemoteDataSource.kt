package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.foehn.FOEHN_TIME_ZONE
import com.cloudbasepredictor.data.foehn.FoehnPressureSeries
import com.cloudbasepredictor.data.foehn.toFoehnPressureSeries
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.forecastDaysAsked
import io.ktor.http.HttpStatusCode
import kotlinx.io.IOException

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
    ): HourlyForecastData = getHourlyForecast(latitude, longitude, model, forecastDays, ForecastVariables())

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
            hourly = variables.hourly,
            daily = variables.daily,
            models = modelParam,
            forecastDays = forecastDays,
        )
        return try {
            response.toHourlyForecastData()
        } catch (exception: IllegalArgumentException) {
            throw InvalidRemoteDataException(exception)
        }
    }

    /** The heights at the [terrainSamplePoints], or null when the service does not give all of them. */
    suspend fun getTerrainHeights(latitude: Double, longitude: Double): List<Double>? {
        val points = terrainSamplePoints(latitude, longitude)
        val answer = try {
            openMeteoApi.getElevations(points).elevation
        } catch (exception: RemoteApiException) {
            // The wait that the service asks for is for every request of the app, not only this one.
            if (exception.statusCode == HTTP_TOO_MANY_REQUESTS) throw exception
            emptyList()
        } catch (_: InvalidRemoteDataException) {
            emptyList()
        } catch (_: IOException) {
            emptyList()
        }
        return answer.filterNotNull().filter(Double::isFinite).takeIf { it.size == points.size }
    }

    /**
     * The sea-level pressure at the two fixed points of [sector] for the days with foehn levels, from `icon_seamless`.
     * No coordinate of the user goes into this request.
     */
    suspend fun getFoehnPressure(sector: FoehnSector): FoehnPressureSeries {
        val answers = openMeteoApi.getSeaLevelPressure(
            points = listOf(sector.south, sector.north).map { point ->
                GeoPoint(point.coordinate.latitude, point.coordinate.longitude)
            },
            model = ForecastModel.ICON_SEAMLESS.apiName,
            forecastDays = FOEHN_FORECAST_DAYS,
            timezone = FOEHN_TIME_ZONE,
        )
        return try {
            answers.toFoehnPressureSeries(sector)
        } catch (exception: IllegalArgumentException) {
            throw InvalidRemoteDataException(exception)
        }
    }

    /**
     * Fetch hourly forecast, falling back through the model's fallback chain
     * if the requested model is not available for that location. When the service rejects a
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
        var variables = ForecastVariables()
        while (true) {
            try {
                val days = forecastDaysAsked(requestedModel, currentModel, forecastDays)
                val data = getHourlyForecast(latitude, longitude, currentModel, days, variables)
                return currentModel to data
            } catch (exception: RemoteApiException) {
                if (exception.statusCode != HttpStatusCode.BadRequest.value) throw exception
                val rejected = variables.namesIn(exception.reason)
                when {
                    rejected.isNotEmpty() && variables.isReduced -> throw InvalidRemoteDataException(exception)
                    rejected.isNotEmpty() -> variables = variables.reducedWithout(rejected)
                    currentModel != ForecastModel.BEST_MATCH ->
                        currentModel = ForecastModel.fallbackFor(currentModel)
                    else -> throw exception
                }
            }
        }
    }
}

private class ForecastVariables(
    val hourly: String = HOURLY_VARIABLES,
    val daily: String = DAILY_VARIABLES,
    val isReduced: Boolean = false,
) {
    /** The requested variables that the error text of the service mentions. */
    fun namesIn(reason: String?): Set<String> {
        val words = reason.orEmpty().split(NOT_A_VARIABLE_NAME).toSet()
        return (hourly.split(',') + daily.split(',')).filterTo(mutableSetOf()) { it in words }
    }

    fun reducedWithout(rejected: Set<String>) = ForecastVariables(
        hourly = CORE_HOURLY_VARIABLES.filterNot { it in rejected }.joinToString(","),
        daily = daily.split(',').filterNot { it in rejected }.joinToString(","),
        isReduced = true,
    )
}

private val NOT_A_VARIABLE_NAME = Regex("[^A-Za-z0-9_]+")

private const val HTTP_TOO_MANY_REQUESTS = 429
