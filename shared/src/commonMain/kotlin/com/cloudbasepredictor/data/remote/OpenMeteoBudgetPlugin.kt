package com.cloudbasepredictor.data.remote

import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext

/** Counts every request to Open-Meteo in [budget], repeats included, and stops the ones that do not fit. */
@Suppress("TooGenericExceptionCaught") // A failed fetch in the browser is a plain Error.
internal fun openMeteoBudgetPlugin(budget: OpenMeteoCallBudget) = createClientPlugin("OpenMeteoCallBudget") {
    on(Send) { request ->
        val weight = openMeteoWeight(request.url.build()) ?: return@on proceed(request)
        budget.take(weight, unasked = currentCoroutineContext()[UnaskedLoad] != null)
        val call = try {
            proceed(request)
        } catch (failure: Throwable) {
            if (!failure.mayHaveReachedTheService()) withContext(NonCancellable) { budget.giveBack(weight) }
            throw failure
        }
        val headers = call.response.headers
        withContext(NonCancellable) {
            if (call.response.status == HttpStatusCode.TooManyRequests) {
                budget.onRateLimited(headers[HttpHeaders.RetryAfter]?.let(::parseRetryAfterMillis))
            } else {
                budget.onAnswer(weight, headers.toCallReport())
            }
        }
        call
    }
}

/** The service counts a request when it has worked on it, also when nobody waits for the answer any more. */
private fun Throwable.mayHaveReachedTheService() =
    this is CancellationException || this is SocketTimeoutException || this is HttpRequestTimeoutException

private fun Headers.toCallReport(): OpenMeteoCallReport {
    fun number(name: String) = this[name]?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    fun millis(name: String) = ((number(name) ?: 0.0) * SECOND_MILLIS).toLong()
    return OpenMeteoCallReport(
        cost = number("X-RateLimit-Cost"),
        limit = number("X-RateLimit-Limit"),
        remaining = number("X-RateLimit-Remaining"),
        resetAtMillis = millis("X-RateLimit-Reset"),
        windowMillis = millis("X-RateLimit-Window").coerceAtMost(DAY_MILLIS),
    )
}

/**
 * The calls Open-Meteo counts for a request to [url]; null for another host. A forecast costs a call for each location,
 * more with over ten variables and, on top of that, with over 14 days. The file of a model run is free.
 */
internal fun openMeteoWeight(url: Url): Double? {
    fun names(parameter: String) = url.parameters[parameter]?.split(',')?.size ?: 0
    return when {
        url.host == GEOCODING_HOST -> 1.0
        url.host != FORECAST_HOST -> null
        url.encodedPath.startsWith("/data/") -> 0.0
        else -> {
            val variables = names("hourly") + names("daily") + names("current")
            val days = url.parameters["forecast_days"]?.toDoubleOrNull() ?: 0.0
            val perLocation = variables * maxOf(1, names("models")) / FREE_VARIABLES * maxOf(1.0, days / FREE_DAYS)
            maxOf(1, names("latitude")) * maxOf(1.0, perLocation)
        }
    }
}

private val FORECAST_HOST = Url(OPEN_METEO_BASE_URL).host
private val GEOCODING_HOST = Url(OPEN_METEO_GEOCODING_BASE_URL).host
private const val FREE_VARIABLES = 10.0
private const val FREE_DAYS = 14
private const val DAY_MILLIS = 86_400_000L
private const val SECOND_MILLIS = 1_000
