package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.foehn.FoehnPressureHour
import com.cloudbasepredictor.domain.foehn.FoehnSector
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class FoehnPressureRequestTest {
    private val requests = mutableListOf<HttpRequestData>()

    @Test
    fun oneRequestAsksForThePressureAtTheTwoFixedPointsOfTheSector() = runTest {
        source { json(ANSWER) }.getFoehnPressure(FoehnSector.SWISS)

        val url = requests.single().url
        assertEquals("/v1/forecast", url.encodedPath)
        assertEquals("46.00000,47.48000", url.parameters["latitude"], "Lugano, then Zurich-Kloten")
        assertEquals("8.96000,8.54000", url.parameters["longitude"])
        assertEquals("pressure_msl", url.parameters["hourly"])
        assertEquals("icon_seamless", url.parameters["models"])
        assertEquals("5", url.parameters["forecast_days"])
        assertEquals("Europe/Zurich", url.parameters["timezone"])
        assertEquals(
            setOf("latitude", "longitude", "hourly", "models", "forecast_days", "timezone"),
            url.parameters.names(),
            "nothing about the place of the user",
        )
    }

    @Test
    fun tyrolAsksForBolzanoAndInnsbruck() = runTest {
        source { json(ANSWER) }.getFoehnPressure(FoehnSector.TYROL)

        assertEquals("46.50000,47.26000", requests.single().url.parameters["latitude"])
        assertEquals("11.35000,11.39000", requests.single().url.parameters["longitude"])
    }

    @Test
    fun theAnswersArePairedByTheirTimes() = runTest {
        val series = source { json(ANSWER) }.getFoehnPressure(FoehnSector.SWISS)

        assertEquals("lugano-zurich", series.sectorKey)
        assertEquals(
            listOf(
                FoehnPressureHour("2026-12-24", 0, southHpa = 1026.3, northHpa = 1029.5),
                FoehnPressureHour("2026-12-24", 1, southHpa = 1026.4, northHpa = null),
                FoehnPressureHour("2026-12-24", 2, southHpa = null, northHpa = 1029.0),
            ),
            series.hours,
        )
        assertEquals(-3.2, series.hours[0].differenceHpa!!, 1e-9)
        assertEquals(null, series.hours[1].differenceHpa)
    }

    @Test
    fun anAnswerOfAnotherShapeIsInvalid() = runTest {
        listOf(
            "[$POINT_SOUTH]",
            """{"hourly":{"time":[],"pressure_msl":[]}}""",
            """[{"hourly":{"time":["2026-12-24T00:00"],"pressure_msl":[]}},$POINT_NORTH]""",
            """[{"hourly":{"time":["yesterday"],"pressure_msl":[1.0]}},$POINT_NORTH]""",
        ).forEach { answer ->
            assertFailsWith<InvalidRemoteDataException>(answer) {
                source { json(answer) }.getFoehnPressure(FoehnSector.SWISS)
            }
        }
    }

    private fun source(handler: MockRequestHandler): OpenMeteoRemoteDataSource {
        requests.clear()
        val engine = MockEngine { request ->
            requests += request
            handler(request)
        }
        return OpenMeteoRemoteDataSource(
            KtorOpenMeteoApi(
                createCloudbaseHttpClient(engine, Json { ignoreUnknownKeys = true }),
                "https://open-meteo.test",
            ),
        )
    }

    private companion object {
        // The shape of a real answer of 2026-12-24, shortened to three hours.
        const val POINT_SOUTH = """{"latitude":45.99724,"longitude":8.945581,"utc_offset_seconds":3600,""" +
            """"timezone":"Europe/Zurich","elevation":270.0,"hourly_units":{"time":"iso8601","pressure_msl":"hPa"},""" +
            """"hourly":{"time":["2026-12-24T00:00","2026-12-24T01:00","2026-12-24T02:00"],""" +
            """"pressure_msl":[1026.3,1026.4,null]}}"""
        const val POINT_NORTH = """{"latitude":47.470825,"longitude":8.540748,"utc_offset_seconds":3600,""" +
            """"timezone":"Europe/Zurich","elevation":424.0,"location_id":1,""" +
            """"hourly":{"time":["2026-12-24T00:00","2026-12-24T01:00","2026-12-24T02:00"],""" +
            """"pressure_msl":[1029.5,null,1029.0]}}"""
        const val ANSWER = "[$POINT_SOUTH,$POINT_NORTH]"
    }
}

private fun MockRequestHandleScope.json(content: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(content, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
