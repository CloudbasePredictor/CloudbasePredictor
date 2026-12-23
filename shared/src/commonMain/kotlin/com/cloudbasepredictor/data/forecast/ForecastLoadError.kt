package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.InvalidRemoteDataException
import com.cloudbasepredictor.data.remote.RemoteApiException
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.http.HttpStatusCode
import kotlinx.io.IOException

/** Why a forecast could not be loaded. Each platform has one translated message per type. */
sealed interface ForecastLoadError {
    /** The wait the service asked for, when it named one. */
    val retryAfterMillis: Long? get() = null

    data object Offline : ForecastLoadError

    data object Timeout : ForecastLoadError

    data class RateLimited(override val retryAfterMillis: Long? = null) : ForecastLoadError

    data class ServerError(
        val statusCode: Int,
        override val retryAfterMillis: Long? = null,
    ) : ForecastLoadError

    data object ModelUnavailable : ForecastLoadError

    data object InvalidData : ForecastLoadError
}

fun Throwable.toForecastLoadError(): ForecastLoadError = when (this) {
    is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException -> ForecastLoadError.Timeout
    is InvalidRemoteDataException, is IncompleteForecastDataException -> ForecastLoadError.InvalidData
    is RemoteApiException -> when (statusCode) {
        HttpStatusCode.TooManyRequests.value -> ForecastLoadError.RateLimited(retryAfterMillis)
        HttpStatusCode.BadRequest.value -> ForecastLoadError.ModelUnavailable
        else -> ForecastLoadError.ServerError(statusCode, retryAfterMillis)
    }
    is IOException -> ForecastLoadError.Offline
    else -> ForecastLoadError.InvalidData
}
