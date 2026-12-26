package com.cloudbasepredictor.data.remote

import io.ktor.client.engine.mock.MockEngine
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class TerrainHeightsRequestTest {
    private val requests = mutableListOf<HttpRequestData>()

    @Test
    fun samplePointsAreThePlaceAndThreeRingsClockwiseFromNorth() {
        val points = terrainSamplePoints(latitude = 60.0, longitude = 10.0)

        assertEquals(25, points.size)
        assertEquals(GeoPoint(60.0, 10.0), points.first())
        assertEquals(60.0 + 2 / 111.195, points[1].latitude, 1e-9)
        assertEquals(10.0, points[1].longitude, 1e-9)
        // At 60 degrees north a degree of longitude is half as long.
        assertEquals(10.0 + 2 * 5 / 111.195, points[9 + 2].longitude, 1e-9)
        assertEquals(60.0 - 10 / 111.195, points[17 + 4].latitude, 1e-9)
    }

    @Test
    fun samplePointsStayOnTheGlobe() {
        val points = terrainSamplePoints(latitude = -16.8, longitude = 179.99) + terrainSamplePoints(89.99, 0.0)

        assertTrue(points.all { it.latitude in -90.0..90.0 && it.longitude in -180.0..180.0 })
        assertTrue(points.any { it.longitude < -179.0 })
    }

    @Test
    fun oneRequestAsksForAllHeightsOfAPlace() = runTest {
        val source = source { json(HEIGHTS_ANSWER) }

        assertEquals(HEIGHTS, source.getTerrainHeights(46.5, 7.8))

        val request = requests.single()
        assertEquals("/v1/elevation", request.url.encodedPath)
        val latitudes = request.url.parameters["latitude"].orEmpty().split(",")
        assertEquals(25, latitudes.size)
        assertEquals("46.50000", latitudes.first())
        assertEquals(25, request.url.parameters["longitude"].orEmpty().split(",").size)
    }

    @Test
    fun everyFailureGivesNoHeightsAfterASingleRequest() = runTest {
        val failures = listOf<MockRequestHandler>(
            { json("{}", HttpStatusCode.BadGateway) },
            { json("<html>") },
            { json("""{"elevation":[1.0,2.0]}""") },
            { json(HEIGHTS_ANSWER.replaceFirst("100.0", "null")) },
            { throw IllegalStateException("offline") },
        )
        failures.forEach { failure ->
            assertNull(source(failure).getTerrainHeights(46.5, 7.8))
            assertEquals(1, requests.size)
        }
    }

    @Test
    fun anAnswer429IsPassedOnForTheWaitItAsksFor() = runTest {
        val limited = source { json("""{"error":true,"reason":"limit"}""", HttpStatusCode.TooManyRequests) }

        val failure = assertFailsWith<RemoteApiException> { limited.getTerrainHeights(46.5, 7.8) }

        assertEquals(429, failure.statusCode)
        assertEquals(1, requests.size)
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
        val HEIGHTS = List(25) { 100.0 + it }
        val HEIGHTS_ANSWER = """{"elevation":[${HEIGHTS.joinToString(",")}]}"""
    }
}

private fun io.ktor.client.engine.mock.MockRequestHandleScope.json(
    content: String,
    status: HttpStatusCode = HttpStatusCode.OK,
) = respond(content, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
