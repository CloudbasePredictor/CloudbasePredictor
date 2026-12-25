package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.foehn.FoehnPressureHour
import com.cloudbasepredictor.data.foehn.sectorDifferenceHpa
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
    fun tyrolAsksForTheSixPointsWithTheirTemperaturesInTheSameRequest() = runTest {
        val series = source { json(TYROL_ANSWER) }.getFoehnPressure(FoehnSector.TYROL)

        val url = requests.single().url
        assertEquals(
            "46.50000,47.26000,47.00000,47.21000,47.14000,46.67000",
            url.parameters["latitude"],
            "Bolzano, Innsbruck, Brenner, Patscherkofel, Landeck, Merano",
        )
        assertEquals("11.35000,11.39000,11.51000,11.46000,10.57000,11.16000", url.parameters["longitude"])
        assertEquals("pressure_msl,temperature_2m", url.parameters["hourly"])
        assertEquals(
            setOf("latitude", "longitude", "hourly", "models", "forecast_days", "timezone"),
            url.parameters.names(),
        )
        assertEquals(listOf("Bolzano", "Innsbruck", "Brenner", "Patscherkofel", "Landeck", "Merano"), series.points)
        assertEquals(listOf(262.0, 578.0, 1370.0, 2246.0, 816.0, 325.0), series.elevationsM)
        val hour = series.hours.single()
        assertEquals(listOf(1010.0, 1014.5, 1012.0, 1013.0, 1015.0, 1011.0), hour.pressureHpa)
        assertEquals(listOf(8.0, 2.0, -3.0, -9.0, null, 7.0), hour.temperatureC)
        val values = series.valuesAt(hour)
        assertEquals(-4.5, values.sectorDifferenceHpa(FoehnSector.TYROL)!!, 1e-9)
        assertEquals(
            setOf("Bolzano", "Innsbruck", "Brenner", "Patscherkofel", "Merano"),
            values.potentialTemperatureK.keys,
            "Landeck has no temperature in this answer",
        )
    }

    @Test
    fun tyrolWithoutTemperaturesIsInvalid() = runTest {
        assertFailsWith<InvalidRemoteDataException> {
            source { json("[" + List(6) { POINT_SOUTH }.joinToString(",") + "]") }.getFoehnPressure(FoehnSector.TYROL)
        }
    }

    @Test
    fun theAnswersArePairedByTheirTimes() = runTest {
        val series = source { json(ANSWER) }.getFoehnPressure(FoehnSector.SWISS)

        assertEquals("lugano-zurich", series.sectorKey)
        assertEquals(listOf("Lugano", "Zurich-Kloten"), series.points)
        assertEquals(
            listOf(
                FoehnPressureHour("2026-12-24", 0, pressureHpa = listOf(1026.3, 1029.5)),
                FoehnPressureHour("2026-12-24", 1, pressureHpa = listOf(1026.4, null)),
                FoehnPressureHour("2026-12-24", 2, pressureHpa = listOf(null, 1029.0)),
            ),
            series.hours,
        )
        assertEquals(-3.2, series.valuesAt(series.hours[0]).sectorDifferenceHpa(FoehnSector.SWISS)!!, 1e-9)
        assertEquals(null, series.valuesAt(series.hours[1]).sectorDifferenceHpa(FoehnSector.SWISS))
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

        fun tyrolPoint(elevation: Double, pressure: Double, temperature: Double?) =
            """{"elevation":$elevation,"hourly":{"time":["2026-12-24T12:00"],"pressure_msl":[$pressure],""" +
                """"temperature_2m":[$temperature]}}"""

        val TYROL_ANSWER = listOf(
            tyrolPoint(262.0, 1010.0, 8.0),
            tyrolPoint(578.0, 1014.5, 2.0),
            tyrolPoint(1370.0, 1012.0, -3.0),
            tyrolPoint(2246.0, 1013.0, -9.0),
            tyrolPoint(816.0, 1015.0, null),
            tyrolPoint(325.0, 1011.0, 7.0),
        ).joinToString(",", prefix = "[", postfix = "]")
    }
}

private fun MockRequestHandleScope.json(content: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(content, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
