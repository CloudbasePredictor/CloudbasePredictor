package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastRefreshScheduler
import com.cloudbasepredictor.data.forecast.toForecastLoadError
import com.cloudbasepredictor.model.ForecastModel
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class KtorRemoteApiTest {
    @Test
    fun openMeteoApi_buildsForecastRequestAndDecodesResponse() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            respondJson(FORECAST_RESPONSE)
        }
        val client = createCloudbaseHttpClient(
            engine = engine,
            jsonConfiguration = testJson,
            userAgent = TEST_USER_AGENT,
        )

        try {
            val response = KtorOpenMeteoApi(
                httpClient = client,
                baseUrl = TEST_OPEN_METEO_BASE_URL,
            ).getHourlyForecast(
                latitude = 46.5,
                longitude = 7.8,
            )

            assertEquals(listOf("2026-07-11"), response.daily?.time)
            val request = requests.single()
            assertEquals("/v1/forecast", request.url.encodedPath)
            assertEquals("46.5", request.url.parameters["latitude"])
            assertEquals("7.8", request.url.parameters["longitude"])
            assertEquals("7", request.url.parameters["forecast_days"])
            assertEquals("auto", request.url.parameters["timezone"])
            assertEquals(TEST_USER_AGENT, request.headers[HttpHeaders.UserAgent])
        } finally {
            client.close()
        }
    }

    @Test
    fun hourlyForecast_fallsBackOnBadRequestAndOmitsBestMatchModel() = runTest {
        val requestedModels = mutableListOf<String?>()
        val engine = MockEngine { request ->
            val model = request.url.parameters["models"]
            requestedModels += model
            if (model == ForecastModel.ICON_D2.apiName) {
                respondJson(
                    content = ERROR_RESPONSE,
                    status = HttpStatusCode.BadRequest,
                )
            } else {
                respondJson(HOURLY_FORECAST_RESPONSE)
            }
        }
        val client = createCloudbaseHttpClient(engine, testJson)
        val dataSource = OpenMeteoRemoteDataSource(
            KtorOpenMeteoApi(client, TEST_OPEN_METEO_BASE_URL),
        )

        try {
            val (resolvedModel, forecast) = dataSource.getHourlyForecastWithFallback(
                latitude = 46.5,
                longitude = 7.8,
                requestedModel = ForecastModel.ICON_D2,
            )

            assertEquals(ForecastModel.ICON_EU, resolvedModel)
            assertEquals(listOf<String?>("icon_d2", "icon_eu"), requestedModels)
            assertEquals(46.5, forecast.latitude)

            requestedModels.clear()
            dataSource.getHourlyForecastWithFallback(
                latitude = 46.5,
                longitude = 7.8,
                requestedModel = ForecastModel.BEST_MATCH,
            )
            assertEquals(1, requestedModels.size)
            assertNull(requestedModels.single())
        } finally {
            client.close()
        }
    }

    @Test
    fun hourlyForecast_doesNotFallbackOnNonBadRequest() = runTest {
        val engine = MockEngine {
            respondJson(
                content = ERROR_RESPONSE,
                status = HttpStatusCode.InternalServerError,
            )
        }
        val client = createCloudbaseHttpClient(engine, testJson)
        val dataSource = OpenMeteoRemoteDataSource(
            KtorOpenMeteoApi(client, TEST_OPEN_METEO_BASE_URL),
        )

        try {
            val exception = assertFailsWith<RemoteApiException> {
                dataSource.getHourlyForecastWithFallback(
                    latitude = 46.5,
                    longitude = 7.8,
                    requestedModel = ForecastModel.ICON_D2,
                )
            }
            assertEquals(500, exception.statusCode)
        } finally {
            client.close()
        }
    }

    @Test
    fun hourlyForecast_retriesTheSameRequestAtMostTwiceAfterSocketTimeout() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        var failAllAttempts = false
        val engine = MockEngine { request ->
            requests += request
            if (requests.size == 1 || failAllAttempts) {
                throw SocketTimeoutException("Timed out reading response", null)
            }
            respondJson(HOURLY_FORECAST_RESPONSE)
        }
        val client = createCloudbaseHttpClient(engine, testJson)
        val api = KtorOpenMeteoApi(client, TEST_OPEN_METEO_BASE_URL)

        try {
            val response = api.getHourlyForecast(
                latitude = 46.5,
                longitude = 7.8,
                forecastDays = 6,
                models = ForecastModel.ICON_SEAMLESS.apiName,
            )

            assertEquals(46.5, response.latitude)
            assertEquals(2, requests.size)
            assertEquals(requests[0].url, requests[1].url)
            assertEquals("6", requests[1].url.parameters["forecast_days"])
            assertEquals("icon_seamless", requests[1].url.parameters["models"])

            requests.clear()
            failAllAttempts = true
            assertFailsWith<SocketTimeoutException> {
                api.getHourlyForecast(latitude = 46.5, longitude = 7.8)
            }
            assertEquals(3, requests.size)
        } finally {
            client.close()
        }
    }

    @Test
    fun rateLimitWithoutAShortWaitIsNotRepeated() = runTest {
        var requests = 0
        val api = api { _ ->
            requests++
            respondJson(ERROR_RESPONSE, HttpStatusCode.TooManyRequests, HttpHeaders.RetryAfter to "120")
        }

        val error = assertFailsWith<RemoteApiException> { api.getHourlyForecast(46.5, 7.8) }

        assertEquals(ForecastLoadError.RateLimited(retryAfterMillis = 120_000), error.toForecastLoadError())
        assertEquals(1, requests)
        assertEquals(0, currentTime)
    }

    @Test
    fun longWaitNamedByAnOverloadedServerIsReportedWithoutRepeatingTheRequest() = runTest {
        // The wait is cut to a day, also when it is given as a date.
        val waits = mapOf(
            "3600" to 3_600_000L,
            "9999999" to 86_400_000L,
            "Fri, 31 Dec 2100 23:59:59 GMT" to 86_400_000L,
        )
        for ((header, expectedWaitMillis) in waits) {
            var requests = 0
            val api = api { _ ->
                requests++
                respondJson(ERROR_RESPONSE, HttpStatusCode.ServiceUnavailable, HttpHeaders.RetryAfter to header)
            }

            val error = assertFailsWith<RemoteApiException> { api.getHourlyForecast(46.5, 7.8) }.toForecastLoadError()

            assertEquals(ForecastLoadError.ServerError(503, expectedWaitMillis), error)
            assertEquals(expectedWaitMillis, ForecastRefreshScheduler.retryDelayMillis(failures = 1, error = error))
            assertEquals(1, requests)
        }
    }

    @Test
    fun rateLimitIsRepeatedAfterTheShortWaitTheServiceNames() = runTest {
        var requests = 0
        val api = api { _ ->
            requests++
            if (requests == 1) {
                respondJson(ERROR_RESPONSE, HttpStatusCode.TooManyRequests, HttpHeaders.RetryAfter to "3")
            } else {
                respondJson(HOURLY_FORECAST_RESPONSE)
            }
        }

        api.getHourlyForecast(46.5, 7.8)

        assertEquals(2, requests)
        assertTrue(currentTime >= 3_000, "waited only $currentTime ms")
    }

    @Test
    fun serverErrorIsRepeatedAtMostTwice() = runTest {
        var requests = 0
        val api = api { _ -> requests++; respondJson("busy", HttpStatusCode.BadGateway) }

        val error = assertFailsWith<RemoteApiException> { api.getHourlyForecast(46.5, 7.8) }

        assertEquals(ForecastLoadError.ServerError(502), error.toForecastLoadError())
        assertEquals(3, requests)
    }

    @Test
    fun malformedBodyIsInvalidDataAndIsNotRepeated() = runTest {
        for (contentType in listOf(ContentType.Application.Json, ContentType.Text.Html)) {
            var requests = 0
            val api = api { _ ->
                requests++
                respond("<html>Sign in</html>", headers = headersOf(HttpHeaders.ContentType, contentType.toString()))
            }

            val error = assertFailsWith<InvalidRemoteDataException> { api.getHourlyForecast(46.5, 7.8) }

            assertEquals(ForecastLoadError.InvalidData, error.toForecastLoadError())
            assertEquals(1, requests)
        }
    }

    @Suppress("TooGenericExceptionThrown") // What the browser engine throws for a failed fetch.
    @Test
    fun lostConnectionIsOfflineEvenWhenTheEngineThrowsAPlainError() = runTest {
        val api = api { _ -> throw Error("Fail to fetch") }

        val error = assertFailsWith<RemoteConnectionException> { api.getHourlyForecast(46.5, 7.8) }

        assertEquals(ForecastLoadError.Offline, error.toForecastLoadError())
    }

    @Test
    fun silentServerEndsInATimeout() = runTest {
        val client = createCloudbaseHttpClient(MockEngine { awaitCancellation() }, testJson, requestTimeoutMillis = 50)
        val api = KtorOpenMeteoApi(client, TEST_OPEN_METEO_BASE_URL)

        val error = assertFails { api.getHourlyForecast(46.5, 7.8) }

        assertEquals(ForecastLoadError.Timeout, error.toForecastLoadError())
        client.close()
    }

    @Test
    fun rejectedVariableIsRepeatedOnceWithTheReducedListForTheSameModel() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val rejectedNames = mutableListOf("cape")
        val api = api { request ->
            requests += request
            val requested = request.url.parameters["hourly"].orEmpty().split(',')
            val rejected = rejectedNames.firstOrNull { it in requested }
            if (rejected == null) {
                respondJson(HOURLY_FORECAST_RESPONSE)
            } else {
                respondJson(
                    """{"error":true,"reason":"Cannot initialize Variable from invalid String value $rejected."}""",
                    HttpStatusCode.BadRequest,
                )
            }
        }
        val dataSource = OpenMeteoRemoteDataSource(api)

        val (model, _) = dataSource.getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ICON_D2)

        assertEquals(ForecastModel.ICON_D2, model)
        assertEquals(2, requests.size)
        assertTrue(requests[1].url.parameters["hourly"].orEmpty().contains("temperature_850hPa"))
        // The repeated request is for the same model, so it keeps its days.
        assertEquals(requests[0].url.parameters["forecast_days"], requests[1].url.parameters["forecast_days"])

        requests.clear()
        rejectedNames += "temperature_850hPa"
        rejectedNames += "wind_speed_850hPa"
        val error = assertFailsWith<InvalidRemoteDataException> {
            dataSource.getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ICON_D2)
        }
        assertEquals(2, requests.size)
        assertEquals(ForecastLoadError.InvalidData, error.toForecastLoadError())
        assertTrue(error.cause?.message.orEmpty().contains("temperature_850hPa"))
    }

    /** Open-Meteo answers so at the edge of the area of AROME, for example for Graz. */
    @Test
    fun anAnswerWithoutAnyTemperatureLeadsToTheFallbackModel() = runTest {
        val requests = mutableListOf<String?>()
        val emptyModels = mutableSetOf<String?>("meteofrance_arome_seamless")
        val api = api { request ->
            val model = request.url.parameters["models"]
            requests += model
            respondJson(if (model in emptyModels) EMPTY_FORECAST_RESPONSE else HOURLY_FORECAST_RESPONSE)
        }
        val dataSource = OpenMeteoRemoteDataSource(api)

        val (model, forecast) =
            dataSource.getHourlyForecastWithFallback(47.07, 15.44, ForecastModel.METEOFRANCE_AROME)
        assertEquals(ForecastModel.METEOFRANCE_ARPEGE, model)
        assertTrue(forecast.hourlyPoints.any { it.temperature2mC != null })
        assertEquals(listOf<String?>("meteofrance_arome_seamless", "meteofrance_arpege_europe"), requests)

        // The answer of a fallback model can be empty too; the last model has none.
        requests.clear()
        emptyModels += listOf("meteofrance_arpege_europe", null)
        val (last, _) = dataSource.getHourlyForecastWithFallback(47.07, 15.44, ForecastModel.METEOFRANCE_AROME)
        assertEquals(ForecastModel.BEST_MATCH, last)
        assertEquals(listOf("meteofrance_arome_seamless", "meteofrance_arpege_europe", null), requests)
    }

    @Test
    fun aFallbackModelIsAskedForItsOwnHorizon() = runTest {
        val requests = mutableListOf<Pair<String?, String?>>()
        val rejectedModels = setOf(ForecastModel.ICON_D2.apiName, ForecastModel.ECMWF_IFS.apiName)
        val api = api { request ->
            val model = request.url.parameters["models"]
            requests += model to request.url.parameters["forecast_days"]
            if (model in rejectedModels) {
                respondJson(ERROR_RESPONSE, HttpStatusCode.BadRequest)
            } else {
                respondJson(HOURLY_FORECAST_RESPONSE)
            }
        }
        val dataSource = OpenMeteoRemoteDataSource(api)

        val (longer, _) = dataSource.getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ICON_D2, forecastDays = 2)
        assertEquals(ForecastModel.ICON_EU, longer)
        assertEquals(listOf<Pair<String?, String?>>("icon_d2" to "2", "icon_eu" to "5"), requests)

        requests.clear()
        val (shorter, _) =
            dataSource.getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ECMWF_IFS, forecastDays = 10)
        assertEquals(ForecastModel.BEST_MATCH, shorter)
        assertEquals(listOf<Pair<String?, String?>>("ecmwf_ifs025" to "10", null to "7"), requests)
    }

    @Test
    fun placeWithoutDataInAnyModelIsModelUnavailable() = runTest {
        val api = api { _ ->
            respondJson(
                """{"error":true,"reason":"No data is available for this location"}""",
                HttpStatusCode.BadRequest,
            )
        }

        val error = assertFailsWith<RemoteApiException> {
            OpenMeteoRemoteDataSource(api).getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ICON_D2)
        }

        assertEquals("No data is available for this location", error.reason)
        assertEquals(ForecastLoadError.ModelUnavailable, error.toForecastLoadError())
    }

    private fun api(handler: MockRequestHandler) = KtorOpenMeteoApi(
        createCloudbaseHttpClient(MockEngine(handler), testJson),
        TEST_OPEN_METEO_BASE_URL,
    )

    private companion object {
        val testJson = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }

        const val TEST_USER_AGENT = "CloudbasePredictor/test"
        const val TEST_OPEN_METEO_BASE_URL = "https://open-meteo.test"
        const val FORECAST_RESPONSE =
            """{"latitude":46.5,"longitude":7.8,"hourly":{"time":[]},"daily":{"time":["2026-07-11"],"temperature_2m_max":[20.0],"temperature_2m_min":[10.0],"weather_code":[1]}}"""
        const val HOURLY_FORECAST_RESPONSE =
            """{"latitude":46.5,"longitude":7.8,"hourly":{"time":["2026-07-11T12:00"],"temperature_2m":[20.0]}}"""
        const val EMPTY_FORECAST_RESPONSE =
            """{"latitude":47.0,"longitude":15.4,"hourly":{"time":["2026-12-26T12:00"],"temperature_2m":[null]}}"""
        const val ERROR_RESPONSE = """{"error":true}"""
    }
}

private fun io.ktor.client.engine.mock.MockRequestHandleScope.respondJson(
    content: String,
    status: HttpStatusCode = HttpStatusCode.OK,
    vararg extraHeaders: Pair<String, String>,
) = respond(
    content = content,
    status = status,
    headers = headersOf(
        *(extraHeaders.toList() + (HttpHeaders.ContentType to ContentType.Application.Json.toString()))
            .map { (name, value) -> name to listOf(value) }
            .toTypedArray(),
    ),
)
