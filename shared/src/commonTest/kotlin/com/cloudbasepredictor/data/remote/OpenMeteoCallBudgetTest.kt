package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.toForecastLoadError
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.storage.StorageUnavailableException
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.data.forecast.KeyModel
import com.cloudbasepredictor.model.forecastHorizonDays
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json

@OptIn(ExperimentalCoroutinesApi::class)
class OpenMeteoCallBudgetTest {
    private var now = START
    private val storage = InMemoryKeyValueStorage()
    private val sent = mutableListOf<HttpRequestData>()
    private var answer: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { json(it) }

    @Test
    fun theWeightOfEveryRequestTheAppSends() = runTest {
        val app = app()
        suspend fun weightOf(request: suspend () -> Unit): Double? {
            sent.clear()
            request()
            return openMeteoWeight(sent.single().url)
        }

        val expected = mapOf(ForecastModel.ICON_SEAMLESS to 8.5, ForecastModel.ECMWF_IFS to 6.3)
        for (model in ForecastModel.entries) {
            assertEquals(expected[model] ?: 11.7, weightOf { app.forecast(model) }!!, 1e-9, model.name)
        }
        // One call for each point: Lugano and Zurich; Bolzano, Innsbruck and the Brenner pass point.
        assertEquals(2.0, weightOf { app.foehn(FoehnSector.SWISS) })
        assertEquals(3.0, weightOf { app.foehn(FoehnSector.TYROL) })
        assertEquals(1.0, weightOf { app.search() })
        assertEquals(0.0, weightOf { app.modelRun() })
    }

    @Test
    fun theWeightGrowsWithDaysModelsAndLocations() {
        val names = List(20) { "v$it" }.joinToString(",")
        val base = "https://api.open-meteo.com/v1/forecast"

        assertEquals(1.0, openMeteoWeight(Url("$base?latitude=1&hourly=a,b&forecast_days=16")))
        assertEquals(2.0, openMeteoWeight(Url("$base?latitude=1&hourly=$names&forecast_days=14")))
        // What the service answered as X-RateLimit-Cost on 2026-12-26.
        assertEquals(2.2857, openMeteoWeight(Url("$base?latitude=1&hourly=$names&forecast_days=16"))!!, 1e-4)
        assertEquals(4.0, openMeteoWeight(Url("$base?latitude=1&hourly=$names&models=a,b")))
        assertEquals(6.0, openMeteoWeight(Url("$base?latitude=1,2,3&hourly=$names")))
        assertNull(openMeteoWeight(Url("https://cloudbasepredictor.github.io/data/x.json")))
    }

    @Test
    fun fortyLoadsInAMinuteNeverCountMoreThan300AndTheRestIsNotSent() = runTest {
        val app = app()

        val errors = (1..40).map {
            now += SECOND
            runCatching { app.forecast() }.exceptionOrNull()?.toForecastLoadError()
        }

        assertEquals(35, sent.size)
        assertTrue(sent.sumOf { openMeteoWeight(it.url)!! } <= 300)
        assertEquals(List(35) { null }, errors.take(35))
        assertTrue(errors.drop(35).all { it is ForecastLoadError.RateLimited })

        // The wait it names is the right one.
        now += errors.last()!!.retryAfterMillis!!
        app.forecast()
        assertEquals(36, sent.size)
    }

    @Test
    fun aRequestHeavierThanTheStopIsRefused() = runTest {
        val budget = OpenMeteoCallBudget(storage, nowMillis = { now })

        val refusal = assertFailsWith<RemoteApiException> { budget.take(weight = 301.0, unasked = false) }

        assertEquals(429, refusal.statusCode)
        assertEquals(60 * SECOND, refusal.retryAfterMillis)
        budget.take(weight = 300.0, unasked = false)
    }

    @Test
    fun twoMinutesTogetherStayBelowTheLimitOfTheService() = runTest {
        val app = app()
        now = START + 59 * SECOND
        repeat(40) { runCatching { app.forecast() } }
        now = START + 61 * SECOND
        repeat(40) { runCatching { app.forecast() } }

        assertTrue(sent.sumOf { openMeteoWeight(it.url)!! } < 600 / 2 + 8.5)
    }

    @Test
    fun anUnaskedLoadStopsAtHalfAndATapStillLoads() = runTest {
        val app = app()
        repeat(17) { app.forecast() }

        val error = assertFailsWith<RemoteApiException> { unaskedLoad { app.forecast() } }
        assertEquals(ForecastLoadError.RateLimited(retryAfterMillis = null), error.toForecastLoadError())
        assertEquals(17, sent.size)

        app.forecast()
        assertEquals(18, sent.size)
    }

    @Test
    fun theHourAndTheDaySurviveARestartAndAreSharedByTabs() = runTest {
        val tabs = listOf(app(), app())
        var refused: ForecastLoadError? = null
        while (refused == null) {
            now += 5 * SECOND
            refused = runCatching { tabs[sent.size % 2].forecast() }.exceptionOrNull()?.toForecastLoadError()
        }
        assertTrue(refused is ForecastLoadError.RateLimited)
        assertCalls(2_500.0)

        val inTheHour = sent.size
        assertFails { app().forecast() }
        assertEquals(inTheHour, sent.size)

        // Hour after hour the day fills up.
        repeat(4) {
            now += 90 * 60 * SECOND
            val restarted = app()
            while (runCatching { restarted.forecast() }.isSuccess) now += 5 * SECOND
        }
        assertCalls(5_000.0)
    }

    @Test
    fun aRequestThatDidNotReachTheServiceIsGivenBack() = runTest {
        val app = app()
        answer = { throw IOException("No network") }
        repeat(50) { assertFailsWith<IOException> { app.search() } }

        answer = { json(it) }
        repeat(300) { app.search() }
        assertFailsWith<RemoteApiException> { app.search() }
    }

    @Test
    fun aRequestNobodyWaitedForStillCounts() = runTest {
        val app = app()
        answer = { throw SocketTimeoutException("Silent", null) }
        repeat(100) { assertFails { app.search() } }
        val arrived = Channel<Unit>()
        answer = {
            arrived.send(Unit)
            awaitCancellation()
        }
        repeat(100) {
            val search = launch { app.search() }
            arrived.receive()
            search.cancel()
            search.join()
        }

        answer = { json(it) }
        repeat(100) { app.search() }
        assertFailsWith<RemoteApiException> { app.search() }
    }

    @Test
    fun everyRepeatCounts() = runTest {
        val app = app()
        answer = { json(it, HttpStatusCode.BadGateway) }
        repeat(11) { assertFails { app.forecast() } }

        // Three attempts each: 33 of the 35 forecasts that fit.
        answer = { json(it) }
        repeat(2) { app.forecast() }
        assertFailsWith<RemoteApiException> { app.forecast() }
        assertEquals(35, sent.size)
    }

    @Test
    fun theReportedCostReplacesTheComputedWeight() = runTest {
        val app = app()
        answer = { json(it, HttpStatusCode.OK, "X-RateLimit-Cost" to "100") }
        repeat(3) { app.search() }

        assertFailsWith<RemoteApiException> { app.search() }
    }

    @Test
    fun aBusyAddressHoldsBackOnlyLoadsNobodyAskedFor() = runTest {
        val app = app()
        fun left(calls: Int): suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = {
            json(
                it, HttpStatusCode.OK,
                "X-RateLimit-Cost" to "1.0", "X-RateLimit-Limit" to "600.0", "X-RateLimit-Remaining" to "$calls",
                "X-RateLimit-Reset" to "${START / SECOND + 40}", "X-RateLimit-Window" to "60",
            )
        }
        answer = left(299)
        app.search()

        assertFailsWith<RemoteApiException> { unaskedLoad { app.search() } }
        app.search()
        assertEquals(2, sent.size)

        now += 40 * SECOND
        answer = left(300)
        unaskedLoad { app.search() }
        unaskedLoad { app.search() }
        assertEquals(4, sent.size)
    }

    @Test
    fun anAnswer429StopsEveryKindOfRequestUntilItsWaitIsOver() = runTest {
        val app = app()
        answer = { json(it, HttpStatusCode.TooManyRequests, HttpHeaders.RetryAfter to "120") }
        assertFailsWith<RemoteApiException> { app.forecast() }
        answer = { json(it) }

        now += 119 * SECOND
        for (restarted in listOf(app, app())) {
            val requests = listOf<suspend () -> Unit>(
                { restarted.forecast() }, { restarted.foehn() }, { restarted.search() }, { restarted.modelRun() },
            )
            for (request in requests) {
                val error = assertFailsWith<RemoteApiException> { request() }
                assertEquals(429, error.statusCode)
                assertEquals(SECOND, error.retryAfterMillis)
            }
        }
        assertEquals(1, sent.size)

        now += SECOND
        app.forecast()
        assertEquals(2, sent.size)
    }

    @Test
    fun anAnswer429WithoutAWaitStopsForAMinute() = runTest {
        val app = app()
        answer = { json(it, HttpStatusCode.TooManyRequests) }
        assertFailsWith<RemoteApiException> { app.search() }

        assertEquals(60 * SECOND, assertFailsWith<RemoteApiException> { app.search() }.retryAfterMillis)
    }

    @Test
    fun aClockSetBackNeitherMakesTheWaitLongerThanADayNorEmptiesTheCount() = runTest {
        val app = app()
        repeat(35) { app.forecast() }
        now -= 10 * DAY
        assertFailsWith<RemoteApiException> { app.forecast() }
        now += 3 * 60 * SECOND

        answer = { json(it, HttpStatusCode.TooManyRequests, HttpHeaders.RetryAfter to "3600") }
        assertFailsWith<RemoteApiException> { app.forecast() }
        answer = { json(it) }
        now -= 10 * DAY
        assertEquals(DAY, assertFailsWith<RemoteApiException> { app.forecast() }.retryAfterMillis)
        now += DAY
        app.forecast()

        now += 10 * DAY
        app.forecast()
    }

    @Test
    fun theUsageNamesTheLimitThatStoppedARequest() = runTest {
        val app = app()
        assertEquals(OpenMeteoUsage(0, dayStop = 5_000, lastStop = null, refusedAtMillis = null), app.usage())

        repeat(17) { app.forecast() }
        assertFails { unaskedLoad { app.forecast() } }
        assertEquals(OpenMeteoStop(now, OpenMeteoStopReason.MINUTE, limit = 150), app.usage().lastStop)

        now += SECOND
        repeat(18) { app.forecast() }
        assertFails { app.forecast() }
        val inAMinute = OpenMeteoStop(now, OpenMeteoStopReason.MINUTE, limit = 300)
        assertEquals(inAMinute, app.usage().lastStop)
        assertEquals(inAMinute, app().usage().lastStop)

        while (runCatching { app.forecast() }.isSuccess || app.usage().lastStop?.reason == inAMinute.reason) {
            now += 5 * SECOND
        }
        assertEquals(OpenMeteoStopReason.HOUR to 2_500, app.usage().lastStop?.run { reason to limit })

        while (app.usage().lastStop?.reason != OpenMeteoStopReason.DAY) {
            now += 60 * SECOND
            runCatching { app.forecast() }
        }
        assertEquals(5_000, app.usage().lastStop?.limit)
        assertNull(app.usage().refusedAtMillis)
    }

    @Test
    fun theUsageTellsABusyAddressFromALimit() = runTest {
        val app = app()
        answer = {
            json(
                it, HttpStatusCode.OK,
                "X-RateLimit-Limit" to "600", "X-RateLimit-Remaining" to "299",
                "X-RateLimit-Reset" to "${START / SECOND + 40}", "X-RateLimit-Window" to "60",
            )
        }
        app.search()
        assertFails { unaskedLoad { app.search() } }

        assertEquals(OpenMeteoStop(now, OpenMeteoStopReason.BUSY_ADDRESS, limit = null), app.usage().lastStop)
    }

    @Test
    fun aStopOfTheAppKeepsTheRefusalOfTheServiceAndWaitingIsNeither() = runTest {
        val app = app()
        answer = { json(it, HttpStatusCode.TooManyRequests) }
        assertFails { app.search() }
        val refusedAt = now
        answer = { json(it) }

        now += 30 * SECOND
        assertFails { app.search() }
        assertEquals(OpenMeteoUsage(1, dayStop = 5_000, lastStop = null, refusedAt), app.usage())

        now += 30 * SECOND
        repeat(35) { app.forecast() }
        assertFails { app.forecast() }
        for (restarted in listOf(app, app())) {
            val usage = restarted.usage()
            assertEquals(OpenMeteoStop(now, OpenMeteoStopReason.MINUTE, limit = 300), usage.lastStop)
            assertEquals(refusedAt, usage.refusedAtMillis)
        }
    }

    @Test
    fun theUsageCountsTheLast24HoursAndOpensACountSavedBefore() = runTest {
        val day = START / DAY
        val window = """{"index":$day,"used":10.2,"before":100.0}"""
        val saved = """{"hour":{"index":${day * 24}},"day":$window,"waitUntilMillis":5}"""
        storage.putString("open_meteo_calls", saved)
        now = START + DAY / 4

        // Three quarters of the day before still count.
        assertEquals(OpenMeteoUsage(86, dayStop = 5_000, lastStop = null, refusedAtMillis = null), app().usage())
        now += DAY
        assertEquals(8, app().usage().dayCalls)
        assertEquals(saved, storage.getString("open_meteo_calls"))
    }

    @Test
    fun aStorageThatFailsStopsNoRequest() = runTest {
        val broken = object : KeyValueStorage by storage {
            override fun getString(key: String): String? = throw StorageUnavailableException("Off")
            override fun putString(key: String, value: String): Unit = throw StorageUnavailableException("Full")
        }
        val app = app(broken)
        repeat(35) { app.forecast() }

        assertFailsWith<RemoteApiException> { app.forecast() }
        assertEquals(298, app.usage().dayCalls)
        assertEquals(300, app.usage().lastStop?.limit)
        storage.putString("open_meteo_calls", "not what the app wrote")
        app().forecast()
    }

    /** All that was sent stays below [stop], but not by more than one forecast. */
    private fun assertCalls(stop: Double) {
        val calls = sent.sumOf { openMeteoWeight(it.url)!! }
        assertTrue(calls <= stop && calls > stop - 8.5, "$calls of $stop")
    }

    private fun TestScope.app(storage: KeyValueStorage = this@OpenMeteoCallBudgetTest.storage) = App(
        MockEngine { request ->
            sent += request
            answer(request)
        },
        OpenMeteoCallBudget(storage, nowMillis = { now }, StandardTestDispatcher(testScheduler)),
    )

    /** The requests of the app through its own HTTP client. */
    private class App(engine: MockEngine, private val budget: OpenMeteoCallBudget) {
        private val client = createCloudbaseHttpClient(
            engine,
            Json { ignoreUnknownKeys = true },
            openMeteoBudget = budget,
        )
        private val source = OpenMeteoRemoteDataSource(KtorOpenMeteoApi(client))

        suspend fun forecast(model: ForecastModel = ForecastModel.ICON_SEAMLESS) {
            source.getHourlyForecast(46.5, 7.8, model, model.forecastHorizonDays)
        }

        suspend fun foehn(sector: FoehnSector = FoehnSector.SWISS) {
            source.getFoehnPressure(sector)
        }

        suspend fun search() {
            OpenMeteoGeocodingDataSource(client).search("Interlaken")
        }

        suspend fun usage() = budget.usage()

        suspend fun modelRun() {
            KtorModelRunApi(client).latestRun(KeyModel.entries.first())
        }
    }

    private companion object {
        const val SECOND = 1_000L
        const val DAY = 86_400_000L

        /** The start of a day, so of a minute and an hour too. */
        const val START = 20_600 * DAY
    }
}

private fun MockRequestHandleScope.json(
    request: HttpRequestData,
    status: HttpStatusCode = HttpStatusCode.OK,
    vararg headers: Pair<String, String>,
): HttpResponseData {
    val point = """{"hourly":{"time":["2026-12-24T00:00"],"pressure_msl":[1026.3],""" +
        """"relative_humidity_2m":[60.0],"temperature_2m":[5.0]}}"""
    val points = request.url.parameters["latitude"].orEmpty().split(',').joinToString(",") { point }
    val content = when {
        request.url.host.startsWith("geocoding") -> """{"results":[]}"""
        request.url.encodedPath.startsWith("/data/") ->
            """{"last_run_initialisation_time":1,"last_run_availability_time":2,"update_interval_seconds":3}"""
        request.url.parameters["hourly"]?.startsWith(PRESSURE_MSL) == true -> "[$points]"
        else -> """{"latitude":46.5,"longitude":7.8,"hourly":{"time":[]}}"""
    }
    val all = headers.toList() + (HttpHeaders.ContentType to ContentType.Application.Json.toString())
    return respond(content, status, headersOf(*all.map { (name, value) -> name to listOf(value) }.toTypedArray()))
}
