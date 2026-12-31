package com.cloudbasepredictor.data.remote

import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlin.system.exitProcess
import kotlinx.coroutines.runBlocking

/**
 * Sends one real forecast request and tells whether the answer still fits the app: `./gradlew :shared:openMeteoCheck`,
 * with `--args=<request id>` for another request than the one of the day. In GitHub Actions the result goes to the
 * outputs of the step, for the alert issue of the request (`.github/workflows/open-meteo-check.yml`).
 */
fun main(args: Array<String>) {
    val request = openMeteoCheckRequest(args.firstOrNull(), LocalDate.now(ZoneOffset.UTC))
    println("Asking Open-Meteo for ${request.name} (${request.id})")
    val verdict = runBlocking { OkHttp.create().use { checkOpenMeteo(request, it, log = ::println) } }
    println(verdict.logText())
    System.getenv("GITHUB_OUTPUT")?.let { File(it).appendText(openMeteoCheckOutputs(request, verdict)) }
    exitProcess(if (verdict is OpenMeteoVerdict.Changed) 1 else 0)
}

private fun OpenMeteoVerdict.logText(): String = when (this) {
    is OpenMeteoVerdict.Fits -> "The answer fits the app: $summary."
    is OpenMeteoVerdict.Changed -> problems.joinToString("\n", "The answer does not fit the app:\n") { "- $it" }
    is OpenMeteoVerdict.Unreachable ->
        "::warning title=Open-Meteo not checked::$reason. This says nothing about the format; no issue is changed."
}

/** `title`, `status` and `details` for `.github/actions/ci-alert`, which leaves the issue alone on `unreachable`. */
internal fun openMeteoCheckOutputs(request: OpenMeteoCheckRequest, verdict: OpenMeteoVerdict): String {
    val status = when (verdict) {
        is OpenMeteoVerdict.Fits -> "success"
        is OpenMeteoVerdict.Changed -> "failure"
        is OpenMeteoVerdict.Unreachable -> "unreachable"
    }
    val details = (verdict as? OpenMeteoVerdict.Changed)?.let { issueText(request, it) }.orEmpty()
    return ciAlertOutputs("Open-Meteo answer does not fit the app: ${request.name}", status, details)
}

internal fun ciAlertOutputs(title: String, status: String, details: String): String {
    val end = "end-${UUID.randomUUID()}"
    return "title=$title\nstatus=$status\ndetails<<$end\n$details\n$end\n"
}

private fun issueText(request: OpenMeteoCheckRequest, verdict: OpenMeteoVerdict.Changed): String = """
    |Asked: the request of the app for ${request.name} (`${request.id}`).
    |
    |What is wrong:
    |
    |${verdict.problems.joinToString("\n|") { "- $it" }}
    |
    |Where to look:
    |
    |- repeat it with `./gradlew :shared:openMeteoCheck --args=${request.id}`;
    |- names, models and format of the service: https://open-meteo.com/en/docs and its model pages;
    |- in `shared/src/commonMain/kotlin/com/cloudbasepredictor/`: `data/remote/ForecastVariables.kt` (names),
    |  `model/ForecastModel.kt` (models), `data/remote/OpenMeteoApi.kt` and `OpenMeteoHourlyForecastResponse.kt` (format);
    |- values a model stopped delivering: `MISSING_VALUES` in `ForecastVariables.kt`, if the app can do without them.
""".trimMargin()
