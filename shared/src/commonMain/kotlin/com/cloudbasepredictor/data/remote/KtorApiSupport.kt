@file:Suppress("MatchingDeclarationName", "TooGenericExceptionCaught")

package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.fromHttpToGmtDate
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.util.date.GMTDate
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** An HTTP error answer. [reason] is the explanation Open-Meteo sends with it; log it, do not show it. */
class RemoteApiException(
    val statusCode: Int,
    message: String,
    cause: Throwable? = null,
    val reason: String? = null,
    val retryAfterMillis: Long? = null,
) : Exception(message, cause)

/** The service answered, but not with the expected data (for example a Wi-Fi sign-in page). */
class InvalidRemoteDataException(cause: Throwable) : Exception("Remote API returned unexpected data.", cause)

/** The request did not reach the service. Browsers report this as a plain error, not an [IOException]. */
class RemoteConnectionException(cause: Throwable) : IOException("Remote API could not be reached.", cause)

/** With [openMeteoBudget] every request to Open-Meteo counts in it and stops with it. */
fun createCloudbaseHttpClient(
    jsonConfiguration: Json,
    userAgent: String? = null,
    openMeteoBudget: OpenMeteoCallBudget? = null,
): HttpClient {
    return HttpClient {
        configureCloudbaseClient(jsonConfiguration, userAgent, openMeteoBudget)
    }
}

fun createCloudbaseHttpClient(
    engine: HttpClientEngine,
    jsonConfiguration: Json,
    userAgent: String? = null,
    requestTimeoutMillis: Long = REQUEST_TIMEOUT_MILLIS,
    openMeteoBudget: OpenMeteoCallBudget? = null,
): HttpClient {
    return HttpClient(engine) {
        configureCloudbaseClient(jsonConfiguration, userAgent, openMeteoBudget, requestTimeoutMillis)
    }
}

private fun HttpClientConfig<*>.configureCloudbaseClient(
    jsonConfiguration: Json,
    userAgent: String?,
    openMeteoBudget: OpenMeteoCallBudget?,
    requestTimeout: Long = REQUEST_TIMEOUT_MILLIS,
) {
    expectSuccess = false
    install(ContentNegotiation) {
        json(jsonConfiguration)
    }
    install(HttpTimeout) {
        connectTimeoutMillis = CONNECT_TIMEOUT_MILLIS
        socketTimeoutMillis = SOCKET_TIMEOUT_MILLIS
        requestTimeoutMillis = requestTimeout
    }
    defaultRequest {
        if (userAgent != null) {
            header(HttpHeaders.UserAgent, userAgent)
        }
    }
    if (openMeteoBudget != null) install(openMeteoBudgetPlugin(openMeteoBudget))
}

/** Sends the request and decodes the answer. [maxRetries] above zero repeats transient failures. */
internal suspend inline fun <reified T> executeJsonRequest(
    maxRetries: Int = 0,
    noinline request: suspend () -> HttpResponse,
): T {
    val response = sendRequest(maxRetries, request)
    return try {
        response.body()
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        throw InvalidRemoteDataException(exception)
    }
}

/**
 * Open-Meteo is a free service, so a request is repeated only when that can help: after a
 * connection failure or a server error, at most [maxRetries] times, after a jittered pause. A rate
 * limit is repeated only when the service names a short wait itself.
 */
internal suspend fun sendRequest(maxRetries: Int, request: suspend () -> HttpResponse): HttpResponse {
    var attempt = 0
    while (true) {
        val failure = try {
            val response = request()
            if (response.status.isSuccess()) return response
            response.toRemoteApiException()
        } catch (exception: IOException) {
            exception
        } catch (exception: RemoteApiException) {
            // The call budget stopped it.
            exception
        } catch (exception: ResponseException) {
            exception.response.toRemoteApiException()
        } catch (failure: Throwable) {
            // A cancelled caller stops here; a request the client itself aborted is a lost connection.
            currentCoroutineContext().ensureActive()
            if (failure.isFatalRuntimeError()) throw failure
            RemoteConnectionException(failure)
        }
        val pauseMillis = failure.retryPauseMillis(attempt).takeIf { attempt < maxRetries } ?: throw failure
        attempt++
        delay(pauseMillis)
    }
}

private fun Exception.retryPauseMillis(attempt: Int): Long? {
    val backoff = (RETRY_PAUSE_MILLIS shl attempt).let { it / 2 + Random.nextLong(it) }
    return when {
        // The whole request budget is already spent.
        this is HttpRequestTimeoutException -> null
        this is IOException -> backoff
        this !is RemoteApiException -> null
        retryAfterMillis != null && retryAfterMillis > MAX_RETRY_AFTER_MILLIS -> null
        statusCode >= HttpStatusCode.InternalServerError.value -> maxOf(backoff, retryAfterMillis ?: 0)
        statusCode == HttpStatusCode.TooManyRequests.value -> retryAfterMillis?.let { it + backoff }
        else -> null
    }
}

private suspend fun HttpResponse.toRemoteApiException(): RemoteApiException {
    val reason = try {
        Json.parseToJsonElement(bodyAsText()).jsonObject["reason"]?.jsonPrimitive?.contentOrNull
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IOException) {
        null
    }
    return RemoteApiException(
        statusCode = status.value,
        message = "Remote API returned HTTP ${status.value}" + (reason?.let { ": $it" } ?: "."),
        reason = reason,
        retryAfterMillis = headers[HttpHeaders.RetryAfter]?.let(::parseRetryAfterMillis),
    )
}

/** `Retry-After` is a number of seconds or an HTTP date; a wait longer than a day is cut to a day. */
internal fun parseRetryAfterMillis(value: String): Long? {
    value.trim().toLongOrNull()?.let { seconds ->
        return seconds.coerceIn(0, MAX_NAMED_WAIT_MILLIS / MILLIS_PER_SECOND) * MILLIS_PER_SECOND
    }
    return try {
        (value.fromHttpToGmtDate().timestamp - GMTDate().timestamp).coerceIn(0, MAX_NAMED_WAIT_MILLIS)
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** Two repeats at most, see [sendRequest]. */
internal const val FORECAST_MAX_RETRIES = 2

// Browsers support only the request timeout. It leaves room for a slow mobile connection, on which
// the data keeps arriving; a silent connection ends at the socket timeout.
private const val CONNECT_TIMEOUT_MILLIS = 10_000L
private const val SOCKET_TIMEOUT_MILLIS = 15_000L
private const val REQUEST_TIMEOUT_MILLIS = 45_000L
private const val RETRY_PAUSE_MILLIS = 600L
private const val MAX_RETRY_AFTER_MILLIS = 10_000L
private const val MAX_NAMED_WAIT_MILLIS = 86_400_000L
private const val MILLIS_PER_SECOND = 1_000L
