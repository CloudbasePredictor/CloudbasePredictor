package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.ForecastModel
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ForecastVariablesTest {
    @Test
    fun noModelIsAskedForHumidityOrCloudCoverOnTheLevels() {
        for (model in ForecastModel.entries) {
            val names = forecastVariables(model).hourly
            assertEquals(names.distinct(), names)
            assertTrue(names.none { it.endsWith("hPa") && (it.startsWith("relative") || it.startsWith("cloud")) })
        }
    }

    @Test
    fun aModelIsNotAskedForWhatItNeverDelivers() {
        assertEquals(
            listOf(1000, 975, 950, 925, 900, 850, 800, 700, 600, 500, 400, 300, 250),
            levelsOf(ForecastModel.ICON_SEAMLESS),
        )
        assertEquals(listOf(1000, 925, 850, 700, 600, 500, 400, 300, 250), levelsOf(ForecastModel.ECMWF_IFS))

        for (model in listOf(ForecastModel.ICON_D2, ForecastModel.ICON_EU, ForecastModel.ICON_GLOBAL)) {
            assertEquals(levelsOf(ForecastModel.ICON_SEAMLESS), levelsOf(model))
        }
        for (model in listOf(ForecastModel.METEOFRANCE_AROME, ForecastModel.METEOFRANCE_ARPEGE)) {
            assertEquals(listOf(975, 875), levelsOf(ForecastModel.BEST_MATCH) - levelsOf(model).toSet())
        }

        val all = surfaceOf(ForecastModel.BEST_MATCH)
        assertEquals(setOf("lifted_index", "boundary_layer_height"), all - surfaceOf(ForecastModel.ICON_SEAMLESS))
        assertEquals(
            setOf("lifted_index", "convective_inhibition", "boundary_layer_height", "freezing_level_height"),
            all - surfaceOf(ForecastModel.ECMWF_IFS),
        )
    }

    @Test
    fun aForecastCostsWhatItsVariablesCost() {
        val names = ForecastModel.entries.associateWith { model ->
            forecastVariables(model).run { hourly.size + daily.size }
        }

        // Every ten of them count as one call.
        assertEquals(
            mapOf(
                ForecastModel.BEST_MATCH to 117,
                ForecastModel.ICON_SEAMLESS to 85,
                ForecastModel.ECMWF_IFS to 63,
                ForecastModel.GFS_SEAMLESS to 117,
                ForecastModel.METEOFRANCE_AROME to 102,
                ForecastModel.METEOFRANCE_ARPEGE to 102,
                ForecastModel.ICON_D2 to 85,
                ForecastModel.ICON_EU to 85,
                ForecastModel.ICON_GLOBAL to 84,
            ),
            names,
        )
    }

    @Test
    fun aFallbackModelIsAskedForItsOwnValues() = runTest {
        val asked = answers { url -> if (url.parameters["models"] == "ecmwf_ifs025") "No data" else null }

        source(asked).getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ECMWF_IFS)

        assertEquals(
            listOf(ForecastModel.ECMWF_IFS, ForecastModel.BEST_MATCH).map { forecastVariables(it).hourly },
            asked.hourly,
        )
    }

    @Test
    fun afterARejectedNameTheShortListHasNoHumidityEither() = runTest {
        val asked = answers { url -> "Invalid String value cape.".takeIf { "cape" in url.hourlyNames() } }

        source(asked).getHourlyForecastWithFallback(46.5, 7.8, ForecastModel.ICON_SEAMLESS)

        val short = asked.hourly.last()
        assertEquals(2, asked.hourly.size)
        assertEquals(50, short.size)
        assertTrue(short.all { it in asked.hourly.first() })
        assertTrue("dew_point_850hPa" in short)
    }

    private fun levelsOf(model: ForecastModel) = forecastVariables(model).hourly
        .filter { it.startsWith("temperature_") && it.endsWith("hPa") }
        .map { it.removePrefix("temperature_").removeSuffix("hPa").toInt() }

    private fun surfaceOf(model: ForecastModel) =
        forecastVariables(model).hourly.filterNot { it.endsWith("hPa") }.toSet()

    private class Asked(val rejection: (Url) -> String?) {
        val hourly = mutableListOf<List<String>>()
    }

    private fun answers(rejection: (Url) -> String?) = Asked(rejection)

    private fun source(asked: Asked): OpenMeteoRemoteDataSource {
        val engine = MockEngine { request ->
            asked.hourly += request.url.hourlyNames()
            val reason = asked.rejection(request.url)
            respond(
                content = reason?.let { """{"error":true,"reason":"$it"}""" }
                    ?: """{"latitude":46.5,"longitude":7.8,"hourly":{"time":[]}}""",
                status = if (reason == null) HttpStatusCode.OK else HttpStatusCode.BadRequest,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        return OpenMeteoRemoteDataSource(
            KtorOpenMeteoApi(createCloudbaseHttpClient(engine, Json { ignoreUnknownKeys = true })),
        )
    }
}

private fun Url.hourlyNames(): List<String> = parameters["hourly"].orEmpty().split(',')
