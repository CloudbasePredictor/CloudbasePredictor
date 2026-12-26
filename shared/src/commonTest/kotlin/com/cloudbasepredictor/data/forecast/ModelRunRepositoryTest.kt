package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.remote.KtorModelRunApi
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.model.ForecastModel
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ModelRunRepositoryTest {
    @Test
    fun theApiFollowsTheRedirectAndReadsTheRun() = runTest {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            paths += request.url.encodedPath
            if (request.url.encodedPath == "/data/dwd_icon_d2/static/meta.json") {
                val target = headersOf(HttpHeaders.Location, "/data/dwd_icon_d2_native/static/meta.json")
                respond("", HttpStatusCode.TemporaryRedirect, target)
            } else {
                val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                respond(D2_META, HttpStatusCode.OK, json)
            }
        }
        val client = createCloudbaseHttpClient(engine, testJson)

        try {
            val run = KtorModelRunApi(client, BASE_URL).latestRun(KeyModel.ICON_D2)

            assertEquals(
                listOf("/data/dwd_icon_d2/static/meta.json", "/data/dwd_icon_d2_native/static/meta.json"),
                paths,
            )
            assertEquals(
                ModelRun(
                    keyModel = KeyModel.ICON_D2,
                    initialisedAtMillis = 1_798_146_000_000L,
                    availableAtMillis = 1_798_152_529_000L,
                    updateIntervalMillis = 10_800_000L,
                ),
                run,
            )
        } finally {
            client.close()
        }
    }

    @Test
    fun theWebApiAsksPastTheBrowserCache() = runTest {
        val queries = mutableListOf<String?>()
        val engine = MockEngine { request ->
            queries += request.url.parameters["t"]
            val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            respond(D2_META, HttpStatusCode.OK, json)
        }
        val client = createCloudbaseHttpClient(engine, testJson)
        try {
            KtorModelRunApi(client, BASE_URL).latestRun(KeyModel.ICON_D2)
            KtorModelRunApi(client, BASE_URL, cacheBustingMillis = { 1_234L }).latestRun(KeyModel.ICON_D2)

            assertEquals(listOf(null, "1234"), queries)
        } finally {
            client.close()
        }
    }

    @Test
    fun theApiRejectsAMissingFile() = runTest {
        val client = createCloudbaseHttpClient(MockEngine { respond("", HttpStatusCode.NotFound) }, testJson)
        try {
            assertFailsWith<RemoteApiException> { KtorModelRunApi(client, BASE_URL).latestRun(KeyModel.GFS) }
        } finally {
            client.close()
        }
    }

    @Test
    fun oneRunServesEveryPlaceOfTheModelUntilTheNextIsDue() = runTest {
        var now = 23 * HOUR
        val asked = mutableListOf<KeyModel>()
        val repository = ModelRunRepository(
            fetch = { keyModel -> asked += keyModel; d2Run },
            nowMillis = { now },
        )

        repository.latestRun(ForecastModel.ICON_SEAMLESS, 47.66, 11.52)
        repository.latestRun(ForecastModel.ICON_D2, 48.1, 11.6)
        now = d2Run.nextRunExpectedAtMillis(23 * HOUR) - 1
        repository.latestRun(ForecastModel.BEST_MATCH, 47.66, 11.52)
        assertEquals(listOf(KeyModel.ICON_D2), asked)

        now += 1
        assertEquals(d2Run, repository.latestRun(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
        repository.latestRun(ForecastModel.ECMWF_IFS, 47.66, 11.52)
        assertEquals(listOf(KeyModel.ICON_D2, KeyModel.ICON_D2, KeyModel.ECMWF_IFS), asked)
    }

    @Test
    fun theFreshRunsAreReadAgainAfterAMinuteAndServeTheNextLookup() = runTest {
        var now = 23 * HOUR
        val asked = mutableListOf<KeyModel>()
        val repository = ModelRunRepository(
            fetch = { keyModel -> asked += keyModel; d2Run.copy(keyModel = keyModel) },
            nowMillis = { now },
        )
        val members = listOf(KeyModel.ICON_EU, KeyModel.ICON_EU_EPS, KeyModel.ICON_GLOBAL, KeyModel.ICON_GLOBAL_EPS)
        repository.latestRun(ForecastModel.ICON_SEAMLESS, 60.0, 25.0)
        now += 60_000

        val runs = repository.freshRuns(ForecastModel.ICON_SEAMLESS, 60.0, 25.0)

        assertEquals(members, runs?.map(ModelRun::keyModel))
        assertEquals(listOf(KeyModel.ICON_EU) + members, asked)
        now += 59_999
        repeat(6) { repository.freshRuns(ForecastModel.ICON_SEAMLESS, 60.0, 25.0 + it / 10.0) }
        repository.latestRun(ForecastModel.ICON_SEAMLESS, 60.0, 25.0)
        assertEquals(5, asked.size, "several places within a minute read the runs once")
        now += 1
        repository.freshRuns(ForecastModel.ICON_SEAMLESS, 60.0, 25.0)
        assertEquals(9, asked.size)
    }

    @Test
    fun theFreshRunsAreReadSideBySideAndOneThatFailsGivesNone() = runTest {
        val hanging = ModelRunRepository(fetch = { awaitCancellation() }, nowMillis = { 0L })
        assertNull(hanging.freshRuns(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
        assertEquals(5_000, currentTime)

        val oneMissing = ModelRunRepository(
            fetch = { if (it == KeyModel.ICON_GLOBAL) throw RemoteApiException(500, "down") else d2Run },
            nowMillis = { 0L },
        )
        assertNull(oneMissing.freshRuns(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
    }

    @Test
    fun aFailedOrSlowRequestGivesNoRun() = runTest {
        val failing = ModelRunRepository(fetch = { throw RemoteApiException(500, "down") }, nowMillis = { 0L })
        val slow = ModelRunRepository(fetch = { awaitCancellation() }, nowMillis = { 0L })

        assertNull(failing.latestRun(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
        assertNull(slow.latestRun(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
    }

    @Test
    fun aSlowModelDoesNotHoldUpTheRunOfAnother() = runTest {
        val repository = ModelRunRepository(
            fetch = { keyModel ->
                if (keyModel == KeyModel.ECMWF_IFS) awaitCancellation() else d2Run
            },
            nowMillis = { 23 * HOUR },
        )

        val slow = async { repository.latestRun(ForecastModel.ECMWF_IFS, 47.66, 11.52) }
        runCurrent()
        val started = currentTime
        assertEquals(d2Run, repository.latestRun(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
        assertEquals(started, currentTime)
        assertNull(slow.await())
    }

    @Test
    fun theForecastWaitsOnlyBrieflyForItsRun() = runTest {
        val lookup = ModelRunLookup { _, _, _ -> awaitCancellation() }

        val download = fetchWithModelRun(lookup, ForecastModel.ICON_D2, 47.66, 11.52) {
            ForecastModel.ICON_D2 to emptyHourlyData()
        }

        assertNull(download.modelRun)
        assertEquals(MODEL_RUN_WAIT_AFTER_FORECAST_MILLIS, currentTime)
    }

    @Test
    fun aForecastThatFellBackTakesTheRunOfTheModelItCameFrom() = runTest {
        val looked = mutableListOf<ForecastModel>()
        val lookup = ModelRunLookup { model, _, _ ->
            looked += model
            d2Run.copy(keyModel = keyModelFor(model, 47.66, 11.52))
        }

        val download = fetchWithModelRun(lookup, ForecastModel.ICON_D2, 47.66, 11.52) {
            ForecastModel.ICON_EU to emptyHourlyData()
        }

        assertEquals(ForecastModel.ICON_EU, download.resolvedModel)
        assertEquals(KeyModel.ICON_EU, download.modelRun?.keyModel)
        assertEquals(ForecastModel.ICON_EU, looked.last())
    }

    private fun emptyHourlyData() = HourlyForecastData(
        latitude = 47.66,
        longitude = 11.52,
        elevation = null,
        hourlyPoints = emptyList(),
        dailyForecasts = emptyList(),
    )

    private companion object {
        const val HOUR = 3_600_000L
        const val BASE_URL = "https://open-meteo.test"
        val testJson = Json { ignoreUnknownKeys = true }
        val d2Run = ModelRun(KeyModel.ICON_D2, 21 * HOUR, 21 * HOUR + 6_480_000L, 3 * HOUR)
        const val D2_META =
            """{"chunk_time_length":121,"data_end_time":1798322400,"last_run_availability_time":1798152529,""" +
                """"last_run_initialisation_time":1798146000,"last_run_modification_time":1798152529,""" +
                """"temporal_resolution_seconds":3600,"update_interval_seconds":10800}"""
    }
}
