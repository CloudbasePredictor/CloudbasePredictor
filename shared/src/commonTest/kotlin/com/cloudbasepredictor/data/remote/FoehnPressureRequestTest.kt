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
        assertEquals("pressure_msl,relative_humidity_2m", url.parameters["hourly"], "humidity for the dry-air step")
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
    fun tyrolAsksForItsPairAndThePassWithHumidityAndTemperatureInTheSameRequest() = runTest {
        val series = source { json(TYROL_ANSWER) }.getFoehnPressure(FoehnSector.TYROL)

        val url = requests.single().url
        assertEquals("46.50000,47.26000,47.00000", url.parameters["latitude"], "Bolzano, Innsbruck, then Brenner")
        assertEquals("11.35000,11.39000,11.51000", url.parameters["longitude"])
        assertEquals("pressure_msl,relative_humidity_2m,temperature_2m", url.parameters["hourly"])
        assertEquals(
            setOf("latitude", "longitude", "hourly", "models", "forecast_days", "timezone"),
            url.parameters.names(),
        )
        assertEquals(listOf("Bolzano", "Innsbruck", "Brenner"), series.points)
        assertEquals(true, series.withTemperature)
        val hour = series.hours.single()
        assertEquals(listOf(1010.0, 1014.5, 1012.0), hour.pressureHpa)
        assertEquals(listOf(35.0, null, 80.0), hour.humidityPercent)
        assertEquals(listOf(21.0, 12.0, null), hour.temperatureC)
        val values = series.valuesAt(hour)
        assertEquals(-4.5, values.sectorDifferenceHpa(FoehnSector.TYROL)!!, 1e-9)
        assertEquals(mapOf("Bolzano" to 35.0, "Brenner" to 80.0), values.humidityPercent, "none at Innsbruck")
        assertEquals(mapOf("Bolzano" to 21.0, "Innsbruck" to 12.0), values.temperatureC, "none at Brenner")
    }

    @Test
    fun aTyrolAnswerWithoutTemperatureIsInvalidButTheSwissOneNeedsNone() = runTest {
        val withoutTemperature = listOf(tyrolPoint(1010.0, 35.0), tyrolPoint(1014.5, 60.0), tyrolPoint(1012.0, 80.0))
            .joinToString(",", prefix = "[", postfix = "]")
        assertFailsWith<InvalidRemoteDataException> {
            source { json(withoutTemperature) }.getFoehnPressure(FoehnSector.TYROL)
        }

        source { json(ANSWER) }.getFoehnPressure(FoehnSector.SWISS)
        assertEquals("pressure_msl,relative_humidity_2m", requests.single().url.parameters["hourly"])
    }

    @Test
    fun anAnswerWithoutHumidityIsInvalid() = runTest {
        assertFailsWith<InvalidRemoteDataException> {
            source { json(ANSWER_WITHOUT_HUMIDITY) }.getFoehnPressure(FoehnSector.SWISS)
        }
    }

    @Test
    fun theAnswersArePairedByTheirTimes() = runTest {
        val series = source { json(ANSWER) }.getFoehnPressure(FoehnSector.SWISS)

        assertEquals("lugano-zurich", series.sectorKey)
        assertEquals(listOf("Lugano", "Zurich-Kloten"), series.points)
        assertEquals(
            listOf(
                FoehnPressureHour("2026-12-24", 0, listOf(1026.3, 1029.5), listOf(48.0, 91.0)),
                FoehnPressureHour("2026-12-24", 1, listOf(1026.4, null), listOf(47.0, 92.0)),
                FoehnPressureHour("2026-12-24", 2, listOf(null, 1029.0), listOf(null, 93.0)),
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
            """[{"hourly":{"time":["2026-12-24T00:00"],"pressure_msl":[1.0],"relative_humidity_2m":[]}},""" +
                "$POINT_NORTH]",
            """{"hourly":{"time":[],"pressure_msl":[]}}""",
            """[{"hourly":{"time":["2026-12-24T00:00"],"pressure_msl":[],"relative_humidity_2m":[1.0]}},""" +
                "$POINT_NORTH]",
            """[{"hourly":{"time":["yesterday"],"pressure_msl":[1.0],"relative_humidity_2m":[1.0]}},""" +
                "$POINT_NORTH]",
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
            """"timezone":"Europe/Zurich","elevation":270.0,"hourly_units":{"time":"iso8601","pressure_msl":"hPa",""" +
            """"relative_humidity_2m":"%"},"hourly":{"time":["2026-12-24T00:00","2026-12-24T01:00",""" +
            """"2026-12-24T02:00"],"pressure_msl":[1026.3,1026.4,null],"relative_humidity_2m":[48,47,null]}}"""
        const val POINT_NORTH = """{"latitude":47.470825,"longitude":8.540748,"utc_offset_seconds":3600,""" +
            """"timezone":"Europe/Zurich","elevation":424.0,"location_id":1,""" +
            """"hourly":{"time":["2026-12-24T00:00","2026-12-24T01:00","2026-12-24T02:00"],""" +
            """"pressure_msl":[1029.5,null,1029.0],"relative_humidity_2m":[91,92,93]}}"""
        const val ANSWER = "[$POINT_SOUTH,$POINT_NORTH]"

        /** The first version of the request: the pressure alone. */
        const val ANSWER_WITHOUT_HUMIDITY =
            """[{"hourly":{"time":["2026-12-24T00:00"],"pressure_msl":[1026.3]}},""" +
                """{"hourly":{"time":["2026-12-24T00:00"],"pressure_msl":[1029.5]}}]"""

        fun tyrolPoint(
            pressure: Double,
            humidity: Double?,
            temperature: Double? = null,
            withTemperature: Boolean = false,
        ) =
            """{"hourly":{"time":["2026-12-24T12:00"],"pressure_msl":[$pressure],""" +
                """"relative_humidity_2m":[$humidity]""" +
                (if (withTemperature) ""","temperature_2m":[$temperature]""" else "") + "}}"

        val TYROL_ANSWER = listOf(
            tyrolPoint(1010.0, 35.0, 21.0, withTemperature = true),
            tyrolPoint(1014.5, null, 12.0, withTemperature = true),
            tyrolPoint(1012.0, 80.0, null, withTemperature = true),
        ).joinToString(",", prefix = "[", postfix = "]")
    }
}

private fun MockRequestHandleScope.json(content: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(content, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
