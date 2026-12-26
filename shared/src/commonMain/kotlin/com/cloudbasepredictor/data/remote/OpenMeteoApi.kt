package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.util.toFixedDecimalString
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

interface OpenMeteoApi {
    /**
     * Fetch hourly forecast including surface and pressure-level variables.
     *
     * Use [models] to select a specific weather model (e.g. "icon_d2", "icon_eu").
     * Pass "best_match" or omit for automatic model selection.
     */
    suspend fun getHourlyForecast(
        latitude: Double,
        longitude: Double,
        hourly: String = forecastVariables(ForecastModel.BEST_MATCH).hourly.joinToString(","),
        daily: String = forecastVariables(ForecastModel.BEST_MATCH).daily.joinToString(","),
        forecastDays: Int = 7,
        timezone: String = "auto",
        models: String? = null,
    ): OpenMeteoHourlyForecastResponse

    /**
     * Hourly sea-level pressure, with [withHumidity] the 2 m relative humidity and with [withTemperature] the 2 m
     * temperature, at a few fixed points, one answer per point in the order of [points]. The service counts each point
     * as a call; a few more variables are free.
     */
    suspend fun getSeaLevelPressure(
        points: List<GeoPoint>,
        model: String,
        forecastDays: Int,
        timezone: String,
        withHumidity: Boolean = false,
        withTemperature: Boolean = false,
    ): List<OpenMeteoPressureResponse>
}

class KtorOpenMeteoApi(
    private val httpClient: HttpClient,
    baseUrl: String = OPEN_METEO_BASE_URL,
) : OpenMeteoApi {
    private val forecastEndpoint = "${baseUrl.trimEnd('/')}/v1/forecast"

    override suspend fun getHourlyForecast(
        latitude: Double,
        longitude: Double,
        hourly: String,
        daily: String,
        forecastDays: Int,
        timezone: String,
        models: String?,
    ): OpenMeteoHourlyForecastResponse {
        return executeJsonRequest(maxRetries = FORECAST_MAX_RETRIES) {
            httpClient.get(forecastEndpoint) {
                parameter("latitude", latitude)
                parameter("longitude", longitude)
                parameter("hourly", hourly)
                parameter("daily", daily)
                parameter("forecast_days", forecastDays)
                parameter("timezone", timezone)
                if (models != null) {
                    parameter("models", models)
                }
            }
        }
    }

    override suspend fun getSeaLevelPressure(
        points: List<GeoPoint>,
        model: String,
        forecastDays: Int,
        timezone: String,
        withHumidity: Boolean,
        withTemperature: Boolean,
    ): List<OpenMeteoPressureResponse> {
        val variables = listOfNotNull(
            PRESSURE_MSL,
            RELATIVE_HUMIDITY_2M.takeIf { withHumidity },
            TEMPERATURE_2M.takeIf { withTemperature },
        )
        return executeJsonRequest(maxRetries = FORECAST_MAX_RETRIES) {
            httpClient.get(forecastEndpoint) {
                parameter("latitude", points.joinToString(",") { it.latitude.toCoordinateText() })
                parameter("longitude", points.joinToString(",") { it.longitude.toCoordinateText() })
                parameter("hourly", variables.joinToString(","))
                parameter("models", model)
                parameter("forecast_days", forecastDays)
                parameter("timezone", timezone)
            }
        }
    }
}

/** The answer for one point of [OpenMeteoApi.getSeaLevelPressure]. */
@Serializable
data class OpenMeteoPressureResponse(val hourly: OpenMeteoPressureHourly)

/**
 * Local times as yyyy-MM-ddTHH:mm, the sea-level pressure at them, hPa, and when asked for the humidity, percent, and
 * the temperature, degrees Celsius.
 */
@Serializable
data class OpenMeteoPressureHourly(
    val time: List<String>,
    @SerialName(PRESSURE_MSL)
    val pressureMsl: List<Double?>,
    @SerialName(RELATIVE_HUMIDITY_2M)
    val relativeHumidity2m: List<Double?>? = null,
    @SerialName(TEMPERATURE_2M)
    val temperature2m: List<Double?>? = null,
)

internal const val PRESSURE_MSL = "pressure_msl"
internal const val RELATIVE_HUMIDITY_2M = "relative_humidity_2m"
internal const val TEMPERATURE_2M = "temperature_2m"

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Five decimals are about a metre. */
private fun Double.toCoordinateText(): String = toFixedDecimalString(COORDINATE_DECIMALS)

private const val COORDINATE_DECIMALS = 5

const val OPEN_METEO_BASE_URL = "https://api.open-meteo.com"
