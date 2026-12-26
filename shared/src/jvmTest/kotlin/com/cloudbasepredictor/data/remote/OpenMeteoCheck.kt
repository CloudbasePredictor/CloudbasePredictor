package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.forecastHorizonDays
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import java.time.LocalDate
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * One of the requests the app sends to Open-Meteo, for the daily check that the answer still fits the app.
 *
 * @property neverDelivered what the app asks for although the service has only nulls for it; no reason for an alarm
 * @property send asks through the code of the app and tells what it could use of the answer
 */
internal class OpenMeteoCheckRequest(
    val id: String,
    val name: String,
    val neverDelivered: Set<String> = emptySet(),
    val send: suspend (OpenMeteoRemoteDataSource) -> UsableAnswer,
)

/** The hours, and for a forecast the days, that the app read from an answer. */
internal class UsableAnswer(val hours: Int, val days: Int? = null)

internal sealed interface OpenMeteoVerdict {
    class Fits(val summary: String) : OpenMeteoVerdict
    class Changed(val problems: List<String>) : OpenMeteoVerdict
    class Unreachable(val reason: String, val retryAfter: Duration? = null) : OpenMeteoVerdict
}

private class NeverDelivered(val surface: Set<String>, val levelsHpa: Set<Int>)

private val ICON_NEVER_DELIVERED = NeverDelivered(
    surface = setOf("lifted_index", "boundary_layer_height"),
    levelsHpa = setOf(875, 750, 650, 550, 450, 350),
)

/** What a model has only nulls for at the place of the check, although the app asks for it; checked on 2026-12-26. */
private val NEVER_DELIVERED = mapOf(
    ForecastModel.METEOFRANCE_AROME to NeverDelivered(
        surface = setOf(
            "surface_pressure", "shortwave_radiation", "precipitation_probability", "lifted_index",
            "convective_inhibition", "boundary_layer_height", "freezing_level_height", "sunshine_duration",
            "weather_code",
        ),
        levelsHpa = STANDARD_PRESSURE_LEVELS.toSet(),
    ),
    ForecastModel.METEOFRANCE_ARPEGE to NeverDelivered(
        surface = setOf(
            "precipitation_probability", "lifted_index", "convective_inhibition", "boundary_layer_height",
            "freezing_level_height",
        ),
        levelsHpa = setOf(975, 875),
    ),
    ForecastModel.ICON_D2 to ICON_NEVER_DELIVERED,
    ForecastModel.ICON_EU to ICON_NEVER_DELIVERED,
    ForecastModel.ICON_GLOBAL to NeverDelivered(
        surface = ICON_NEVER_DELIVERED.surface + "convective_inhibition",
        levelsHpa = ICON_NEVER_DELIVERED.levelsHpa,
    ),
)

private fun neverDelivered(model: ForecastModel): Set<String> {
    val missing = NEVER_DELIVERED[model] ?: return emptySet()
    val levels = missing.levelsHpa.map { "_${it}hPa" }
    return missing.surface + forecastVariables(model).hourly.filter { name -> levels.any(name::endsWith) }
}

/** Every model of the app and every foehn sector, in the order of their days. */
internal val OPEN_METEO_CHECK_REQUESTS: List<OpenMeteoCheckRequest> =
    ForecastModel.entries.map(::forecastRequest) + FoehnSector.entries.map(::foehnRequest)

private fun forecastRequest(model: ForecastModel) = OpenMeteoCheckRequest(
    id = model.apiName,
    name = model.displayName,
    neverDelivered = neverDelivered(model),
) { source ->
    // Without the fallback of the app: another model that answers instead is what the check has to notice.
    val data = source.getHourlyForecast(CHECK_LATITUDE, CHECK_LONGITUDE, model, model.forecastHorizonDays)
    UsableAnswer(hours = data.hourlyPoints.count { it.temperature2mC != null }, days = data.dailyForecasts.size)
}

private fun foehnRequest(sector: FoehnSector) = OpenMeteoCheckRequest(
    id = "foehn-${sector.key}",
    name = "foehn pressure ${sector.key}",
) { source ->
    val series = source.getFoehnPressure(sector)
    UsableAnswer(hours = series.hours.count { hour -> hour.pressureHpa.all { it != null } })
}

/** The request of [id], or of the day when there is none. */
internal fun openMeteoCheckRequest(id: String?, today: LocalDate): OpenMeteoCheckRequest {
    val requests = OPEN_METEO_CHECK_REQUESTS
    if (id.isNullOrBlank()) return requests[Math.floorMod(today.toEpochDay(), requests.size)]
    return requireNotNull(requests.firstOrNull { it.id == id.trim() }) {
        "Unknown request '$id'. Known: ${requests.joinToString { it.id }}"
    }
}

/** Asks again after each of [pauses] while the service cannot be reached. */
internal suspend fun checkOpenMeteo(
    request: OpenMeteoCheckRequest,
    engine: HttpClientEngine,
    pauses: List<Duration> = RETRY_PAUSES,
    log: (String) -> Unit = {},
): OpenMeteoVerdict {
    var verdict = askOnce(request, engine)
    for (pause in pauses) {
        val trouble = verdict as? OpenMeteoVerdict.Unreachable ?: break
        if (trouble.retryAfter != null && trouble.retryAfter > pause) return trouble
        log("${trouble.reason}. Next attempt in $pause.")
        delay(pause)
        verdict = askOnce(request, engine)
    }
    return verdict
}

private suspend fun askOnce(request: OpenMeteoCheckRequest, engine: HttpClientEngine): OpenMeteoVerdict {
    var url: Url? = null
    var body = ""
    val recorder = createClientPlugin("OpenMeteoCheckRecorder") {
        onResponse { response ->
            url = response.request.url
            body = response.bodyAsText()
        }
    }
    return checkClient(engine).config { install(recorder) }.use { client ->
        try {
            val usable = request.send(OpenMeteoRemoteDataSource(KtorOpenMeteoApi(client)))
            judge(request, checkNotNull(url), body, usable)
        } catch (exception: RemoteApiException) {
            exception.toVerdict()
        } catch (exception: InvalidRemoteDataException) {
            exception.toVerdict()
        } catch (exception: IOException) {
            OpenMeteoVerdict.Unreachable("Open-Meteo could not be reached: ${exception.oneLine()}")
        }
    }
}

/** The client of the apps, with their JSON settings and without their call budget. */
private fun checkClient(engine: HttpClientEngine): HttpClient = createCloudbaseHttpClient(
    engine,
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    },
)

private fun RemoteApiException.toVerdict(): OpenMeteoVerdict {
    val isServiceTrouble = statusCode >= HttpStatusCode.InternalServerError.value ||
        statusCode == HttpStatusCode.TooManyRequests.value ||
        statusCode == HttpStatusCode.RequestTimeout.value
    return if (isServiceTrouble) {
        OpenMeteoVerdict.Unreachable("Open-Meteo is not available: ${oneLine()}", retryAfterMillis?.milliseconds)
    } else {
        OpenMeteoVerdict.Changed(listOf("The request was refused: `${oneLine()}`"))
    }
}

/** An answer that broke off on the way is no other format. */
private fun InvalidRemoteDataException.toVerdict(): OpenMeteoVerdict {
    val brokenOff = generateSequence<Throwable>(this) { it.cause }.firstOrNull { it is IOException }
    return if (brokenOff != null) {
        OpenMeteoVerdict.Unreachable("The answer broke off: ${brokenOff.oneLine()}")
    } else {
        OpenMeteoVerdict.Changed(listOf("The app cannot read the answer: `${(cause ?: this).oneLine()}`"))
    }
}

/** Compares the answer with what [url] asked for, so that the check has no list of variables of its own. */
private fun judge(request: OpenMeteoCheckRequest, url: Url, body: String, usable: UsableAnswer): OpenMeteoVerdict {
    val answer = Json.parseToJsonElement(body)
    val places = if (answer is JsonArray) answer.toList() else listOf(answer)
    val problems = places.flatMapIndexed { index, place ->
        val where = if (places.size > 1) " at point ${index + 1}" else ""
        BLOCKS.flatMap { block ->
            val asked = url.parameters[block]?.split(',').orEmpty()
            blockProblems(place as JsonObject, block, asked, request.neverDelivered).map { it + where }
        }
    } + sizeProblems(url.parameters["forecast_days"]?.toInt() ?: 0, usable)
    val size = "${usable.hours} hours" + usable.days?.let { ", $it days" }.orEmpty()
    return if (problems.isEmpty()) OpenMeteoVerdict.Fits(size) else OpenMeteoVerdict.Changed(problems)
}

private fun blockProblems(
    place: JsonObject,
    block: String,
    asked: List<String>,
    neverDelivered: Set<String>,
): List<String> {
    val values = place[block] as? JsonObject
        ?: return if (asked.isEmpty()) emptyList() else listOf("No `$block` block")
    val units = place["${block}_units"] as? JsonObject
    val needed = asked - neverDelivered
    val (present, absent) = needed.partition { it in values }
    val (delivered, empty) = present.partition { name -> (values[name] as? JsonArray).orEmpty().any { it != JsonNull } }
    val otherUnits = (delivered + "time").mapNotNull { name ->
        val unit = (units?.get(name) as? JsonPrimitive)?.contentOrNull
        val expected = expectedUnit(name)
        "$name in '$unit' instead of '$expected'".takeIf { unit != null && unit != expected }
    }
    return listOfNotNull(
        absent.describe("Missing in `$block`"),
        empty.describe("Only nulls in `$block`"),
        otherUnits.describe("Other units in `$block`"),
    )
}

private fun List<String>.describe(what: String): String? {
    if (isEmpty()) return null
    val more = if (size > NAMES_SHOWN) " and ${size - NAMES_SHOWN} more" else ""
    return "$what: ${take(NAMES_SHOWN).joinToString { "`${it.plain()}`" }}$more"
}

/** The last run of a short model may end before the last day does, and a day has 23 hours when the clocks change. */
private fun sizeProblems(askedDays: Int, usable: UsableAnswer): List<String> {
    val leastHours = askedDays * HOURS_PER_DAY * LEAST_SHARE_PERCENT / 100
    val leastDays = maxOf(1, askedDays - 1)
    return listOfNotNull(
        "Only ${usable.hours} usable hours for $askedDays days".takeIf { usable.hours < leastHours },
        "Only ${usable.days} usable days of $askedDays".takeIf { usable.days != null && usable.days < leastDays },
    )
}

/** The unit the app takes a value to be in; null for a name without one here. */
internal fun expectedUnit(name: String): String? =
    UNITS.firstOrNull { (prefix, _) -> name.startsWith(prefix) }?.second

private val UNITS = listOf(
    "time" to "iso8601",
    "temperature_" to "°C",
    "dew_point_" to "°C",
    "wind_speed_" to "km/h",
    "wind_gusts_" to "km/h",
    "wind_direction_" to "°",
    "geopotential_height_" to "m",
    "boundary_layer_height" to "m",
    "freezing_level_height" to "m",
    "surface_pressure" to "hPa",
    "pressure_msl" to "hPa",
    "relative_humidity_" to "%",
    "cloud_cover_" to "%",
    "precipitation_probability" to "%",
    "precipitation" to "mm",
    "shortwave_radiation" to "W/m²",
    "sunshine_duration" to "s",
    "cape" to "J/kg",
    "convective_inhibition" to "J/kg",
    "lifted_index" to "",
    "is_day" to "",
    "weather_code" to "wmo code",
)

private fun Throwable.oneLine(): String =
    (message ?: this::class.simpleName.orEmpty()).plain()

/** Text of the service for the log and for a code span of an issue: one short line. */
private fun String.plain(): String =
    replace(Regex("[\\s`]+"), " ").trim().let { if (it.length > TEXT_SHOWN) it.take(TEXT_SHOWN) + "..." else it }

/** Innsbruck: every model of the app covers it. */
private const val CHECK_LATITUDE = 47.2692
private const val CHECK_LONGITUDE = 11.4041

/** The app itself repeats a failed request twice within seconds. */
private val RETRY_PAUSES = listOf(2.minutes, 10.minutes)

private val BLOCKS = listOf("hourly", "daily")
private const val HOURS_PER_DAY = 24
private const val LEAST_SHARE_PERCENT = 75
private const val NAMES_SHOWN = 12
private const val TEXT_SHOWN = 300
