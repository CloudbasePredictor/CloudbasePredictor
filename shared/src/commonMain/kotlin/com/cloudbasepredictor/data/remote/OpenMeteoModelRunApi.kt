package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.data.forecast.ModelRun
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Reads the latest run of a model from its Open-Meteo metadata file. The forecast answer itself
 * names no run, and metadata calls do not count against the request limits. The client follows
 * the redirect the DWD paths answer with. The answer names no cache lifetime, so a browser could
 * keep it from its last-modified date: with [cacheBustingMillis], every request carries the time
 * and is fresh. A custom header would cost a CORS preflight instead.
 */
class KtorModelRunApi(
    private val httpClient: HttpClient,
    baseUrl: String = OPEN_METEO_BASE_URL,
    private val cacheBustingMillis: (() -> Long)? = null,
) {
    private val dataEndpoint = "${baseUrl.trimEnd('/')}/data"

    /** Throws like the forecast requests do, see [executeJsonRequest]. */
    suspend fun latestRun(keyModel: KeyModel): ModelRun {
        val metadata: OpenMeteoModelMetadata = executeJsonRequest {
            httpClient.get("$dataEndpoint/${keyModel.metaPath}/static/meta.json") {
                cacheBustingMillis?.let { parameter(CACHE_BUSTING_PARAMETER, it()) }
            }
        }
        val isPlausible = metadata.updateIntervalSeconds > 0 &&
            metadata.availabilityTimeSeconds >= metadata.initialisationTimeSeconds
        if (!isPlausible) {
            throw InvalidRemoteDataException(IllegalArgumentException("Implausible model run metadata"))
        }
        return ModelRun(
            keyModel = keyModel,
            initialisedAtMillis = metadata.initialisationTimeSeconds * MILLIS_PER_SECOND,
            availableAtMillis = metadata.availabilityTimeSeconds * MILLIS_PER_SECOND,
            updateIntervalMillis = metadata.updateIntervalSeconds * MILLIS_PER_SECOND,
        )
    }
}

@Serializable
internal data class OpenMeteoModelMetadata(
    @SerialName("last_run_initialisation_time") val initialisationTimeSeconds: Long,
    @SerialName("last_run_availability_time") val availabilityTimeSeconds: Long,
    @SerialName("update_interval_seconds") val updateIntervalSeconds: Long,
)

private const val MILLIS_PER_SECOND = 1_000L
private const val CACHE_BUSTING_PARAMETER = "t"
