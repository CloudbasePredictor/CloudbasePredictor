package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.model.ForecastModel
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import java.io.IOException
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The judgement of the daily check, on made-up answers in the format of the service. Sends nothing. */
@OptIn(ExperimentalCoroutinesApi::class)
class OpenMeteoCheckTest {
    private val sent = mutableListOf<Url>()

    @Test
    fun aFullAnswerFitsWithOneRequest() = runTest {
        for (request in OPEN_METEO_CHECK_REQUESTS) {
            sent.clear()
            assertIs<OpenMeteoVerdict.Fits>(check(request.id) { answer(it) }, request.id)
            assertEquals(1, sent.size, request.id)
        }
    }

    @Test
    fun aRenamedValueIsNamed() = runTest {
        val verdict = check("icon_seamless") { answer(it, rename = mapOf("cape" to "cape_new")) }

        assertEquals(listOf("Missing in `hourly`: `cape`"), problems(verdict))
    }

    @Test
    fun aValueThatIsAlwaysNullIsNamedUnlessTheModelNeverHadIt() = runTest {
        val empty = setOf("cape", "boundary_layer_height", "temperature_750hPa", "weather_code")

        assertEquals(
            listOf(
                "Only nulls in `hourly`: `cape`, `boundary_layer_height`, `temperature_750hPa`",
                "Only nulls in `daily`: `weather_code`",
            ),
            problems(check("gfs_seamless") { answer(it, empty = empty) }),
        )
        assertEquals(
            listOf("Only nulls in `hourly`: `cape`", "Only nulls in `daily`: `weather_code`"),
            problems(check("icon_d2") { answer(it, empty = empty) }),
        )
    }

    @Test
    fun aRefusedModelIsAChangeAndNoOtherModelIsAsked() = runTest {
        val verdict = check("icon_eu") {
            respond("""{"error":true,"reason":"Invalid model `icon_eu`."}""", HttpStatusCode.BadRequest, JSON)
        }

        assertContains(problems(verdict).single(), "HTTP 400: Invalid model icon_eu .")
        assertEquals(1, sent.size)
    }

    @Test
    fun anAnswerTheAppCannotReadIsAChange() = runTest {
        val answers = listOf(
            "<html>Moved</html>",
            """{"latitude":47.2,"longitude":11.4,"hours":[]}""",
            "[]",
        )
        for (content in answers) {
            val verdict = check("best_match") { respond(content, HttpStatusCode.OK, JSON) }
            assertContains(problems(verdict).single(), "The app cannot read the answer", message = content)
        }
    }

    @Test
    fun otherUnitsAreAChange() = runTest {
        val verdict = check("ecmwf_ifs025") { answer(it, units = mapOf("wind_speed_10m" to "m/s")) }

        assertEquals(listOf("Other units in `hourly`: `wind_speed_10m in 'm/s' instead of 'km/h'`"), problems(verdict))
    }

    @Test
    fun tooFewHoursOrAnotherTimeFormatAreAChange() = runTest {
        assertEquals(
            listOf("Only 48 usable hours for 7 days", "Only 2 usable days of 7"),
            problems(check("icon_seamless") { answer(it, days = 2) }),
        )
        assertEquals(
            listOf("Only 0 usable hours for 7 days"),
            problems(check("icon_seamless") { answer(it, timeSeparator = " ") }),
        )
    }

    @Test
    fun aFoehnPointWithoutPressureIsAChange() = runTest {
        val verdict = check("foehn-lugano-zurich") { url ->
            answer(url, emptyAtSecondPoint = setOf("pressure_msl"))
        }

        assertEquals(
            listOf("Only nulls in `hourly`: `pressure_msl` at point 2", "Only 0 usable hours for 5 days"),
            problems(verdict),
        )
    }

    @Test
    fun aServiceInTroubleIsAskedAgainWithGrowingPausesAndIsNoChange() = runTest {
        val troubles = listOf<MockRequestHandler>(
            { throw IOException("no route") },
            { respond("", HttpStatusCode.BadGateway) },
            { respond("", HttpStatusCode.TooManyRequests) },
        )
        for (trouble in troubles) {
            val start = currentTime
            assertIs<OpenMeteoVerdict.Unreachable>(checkWith("icon_seamless", trouble))
            assertTrue(currentTime - start >= 12.minutes.inWholeMilliseconds)
        }
    }

    @Test
    fun aServiceThatComesBackIsJudged() = runTest {
        val verdict = check("icon_seamless") {
            if (sent.size == 1) respond("", HttpStatusCode.TooManyRequests) else answer(it)
        }

        assertIs<OpenMeteoVerdict.Fits>(verdict)
        assertEquals(2, sent.size)
    }

    @Test
    fun aLongNamedWaitEndsTheCheck() = runTest {
        val verdict = check("icon_seamless") {
            respond("", HttpStatusCode.TooManyRequests, headersOf(HttpHeaders.RetryAfter, "3600"))
        }

        assertIs<OpenMeteoVerdict.Unreachable>(verdict)
        assertEquals(1, sent.size)
    }

    @Test
    fun everyRequestHasItsDayAndATitleOfItsOwn() {
        val requests = OPEN_METEO_CHECK_REQUESTS
        val start = LocalDate.of(2026, 12, 27)
        val turns = requests.indices.map { openMeteoCheckRequest(null, start.plusDays(it.toLong())) }

        assertEquals(requests.toSet(), turns.toSet())
        assertEquals(requests.size, requests.map { it.id }.toSet().size)
        assertEquals(requests.size, requests.map { it.name }.toSet().size)
        assertEquals("icon_eu", openMeteoCheckRequest("icon_eu", start).id)
        assertEquals(turns.first(), openMeteoCheckRequest("", start))
        assertContains(
            assertFailsWith<IllegalArgumentException> { openMeteoCheckRequest("icon_d3", start) }.message.orEmpty(),
            "icon_d2",
        )
    }

    @Test
    fun theListsOfTheCheckFollowTheRequestOfTheApp() {
        for (model in ForecastModel.entries) {
            val asked = forecastVariables(model).run { hourly + daily }
            asked.forEach { assertNotNull(expectedUnit(it), it) }
            val neverDelivered = openMeteoCheckRequest(model.apiName, LocalDate.EPOCH).neverDelivered
            assertEquals(emptySet(), neverDelivered - asked.toSet(), model.name)
        }
    }

    @Test
    fun theOutputsTellTheAlertWhatToDo() {
        val request = openMeteoCheckRequest("icon_eu", LocalDate.EPOCH)
        val title = "title=Open-Meteo answer does not fit the app: ICON EU"

        val changed = openMeteoCheckOutputs(request, OpenMeteoVerdict.Changed(listOf("One", "Two"))).lines()
        assertEquals(listOf(title, "status=failure"), changed.take(2))
        assertTrue(changed.containsAll(listOf("- One", "- Two")))
        assertEquals(
            listOf(title, "status=success"),
            openMeteoCheckOutputs(request, OpenMeteoVerdict.Fits("")).lines().take(2),
        )
        assertEquals(
            listOf(title, "status=unreachable"),
            openMeteoCheckOutputs(request, OpenMeteoVerdict.Unreachable("")).lines().take(2),
        )
    }

    private suspend fun check(
        id: String,
        reply: MockRequestHandleScope.(Url) -> HttpResponseData,
    ) = checkWith(id) { request -> reply(request.url) }

    private suspend fun checkWith(id: String, handler: MockRequestHandler): OpenMeteoVerdict {
        sent.clear()
        val engine = MockEngine { request ->
            sent += request.url
            handler(request)
        }
        return checkOpenMeteo(openMeteoCheckRequest(id, LocalDate.EPOCH), engine)
    }

    private fun problems(verdict: OpenMeteoVerdict) = assertIs<OpenMeteoVerdict.Changed>(verdict).problems
}

private val JSON = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

/** An answer with a value for everything [url] asks for, changed as the other parameters say. */
@Suppress("LongParameterList")
private fun MockRequestHandleScope.answer(
    url: Url,
    days: Int = url.parameters["forecast_days"]!!.toInt(),
    timeSeparator: String = "T",
    rename: Map<String, String> = emptyMap(),
    empty: Set<String> = emptySet(),
    emptyAtSecondPoint: Set<String> = emptySet(),
    units: Map<String, String> = emptyMap(),
): HttpResponseData {
    val dates = List(days) { LocalDate.of(2026, 12, 26).plusDays(it.toLong()).toString() }
    val times = mapOf(
        "hourly" to dates.flatMap { date -> List(24) { "$date$timeSeparator${"%02d".format(it)}:00" } },
        "daily" to dates,
    )
    fun place(allNull: Set<String>) = JsonObject(
        mapOf("latitude" to JsonPrimitive(47.2), "longitude" to JsonPrimitive(11.4)) +
            times.filterKeys { url.parameters[it] != null }.flatMap { (block, time) ->
                val names = url.parameters[block]!!.split(',')
                val values = names.associate { name ->
                    val value = if (name in allNull) JsonNull else JsonPrimitive(1)
                    (rename[name] ?: name) to JsonArray(time.map { value })
                }
                val unitTexts = (names + "time").associateWith { JsonPrimitive(units[it] ?: expectedUnit(it)) }
                listOf(
                    block to JsonObject(values + ("time" to JsonArray(time.map(::JsonPrimitive)))),
                    "${block}_units" to JsonObject(unitTexts),
                )
            },
    )
    val points = url.parameters["latitude"]!!.split(',').size
    val content = if (points == 1) {
        place(empty)
    } else {
        JsonArray(List(points) { place(if (it == 1) emptyAtSecondPoint else empty) })
    }
    return respond(content.toString(), HttpStatusCode.OK, JSON)
}
