package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.forecastHorizonDays
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** Saved forecasts stay this long as a fallback for a failed download. */
const val FORECAST_CACHE_RETENTION_MILLIS = 72L * 60L * 60L * 1000L

/** A download time that is later than now by more than this comes from a wrong device clock. */
const val CLOCK_TOLERANCE_MILLIS = 5L * 60L * 1000L

/** True when a forecast, saved or still in memory, is too old to be shown. */
fun isForecastTooOld(fetchedAtMillis: Long, nowMillis: Long): Boolean =
    nowMillis - fetchedAtMillis > FORECAST_CACHE_RETENTION_MILLIS

/** A download that takes longer than this shows the saved forecast meanwhile. */
const val SAVED_FORECAST_GRACE_MILLIS = 3_000L

/**
 * The end of the model's update interval that holds the download: a guess of when a newer run is
 * worth asking for, used when the run of the forecast is not known.
 */
fun nextExpectedModelUpdateMillis(fetchedAtMillis: Long, model: ForecastModel): Long =
    (fetchedAtMillis.floorDiv(model.updateIntervalMillis) + 1) * model.updateIntervalMillis

/** When a newer run than the one of the download is expected: from [modelRun] when known, else guessed. */
fun nextExpectedRunMillis(fetchedAtMillis: Long, model: ForecastModel, modelRun: ModelRun?): Long =
    modelRun.usableFor(fetchedAtMillis)?.nextRunExpectedAtMillis(fetchedAtMillis)
        ?: nextExpectedModelUpdateMillis(fetchedAtMillis, model)

/**
 * When a downloaded forecast needs a refresh: when a newer model run is expected, or earlier when
 * its first day ends at the forecast location.
 */
fun forecastExpiresAtMillis(
    hourlyData: HourlyForecastData?,
    fetchedAtMillis: Long,
    model: ForecastModel,
    modelRun: ModelRun? = null,
): Long = minOf(
    nextExpectedRunMillis(fetchedAtMillis, model, modelRun),
    hourlyData?.endOfFirstDayMillis() ?: Long.MAX_VALUE,
)

/**
 * True when the forecast of the day [dayIndex] days after today is outdated at [nowMillis]. Today
 * and tomorrow are from [expiresAtMillis] on. Later days, when the run is known and fits the
 * download, only once the run is older than [LATER_DAYS_MAX_RUN_AGE_MILLIS]: there a few hours make
 * no difference.
 */
fun isForecastOutdated(
    nowMillis: Long,
    fetchedAtMillis: Long,
    expiresAtMillis: Long,
    modelRun: ModelRun?,
    dayIndex: Int,
): Boolean {
    val run = modelRun.usableFor(fetchedAtMillis)
    val outdatedAtMillis = if (run != null && dayIndex >= FIRST_LATER_DAY_INDEX) {
        maxOf(run.laterDaysOutdatedAtMillis, fetchedAtMillis + MODEL_RUN_MARGIN_MILLIS)
    } else {
        expiresAtMillis
    }
    return nowMillis >= forecastRefreshAtMillis(fetchedAtMillis, outdatedAtMillis, nowMillis)
}

/**
 * When a forecast needs a refresh, seen at [nowMillis]: when it expires, or at once when it was
 * downloaded while the device clock was ahead, because then its age is unknown.
 */
fun forecastRefreshAtMillis(fetchedAtMillis: Long, expiresAtMillis: Long, nowMillis: Long): Long =
    if (fetchedAtMillis > nowMillis + CLOCK_TOLERANCE_MILLIS) nowMillis else expiresAtMillis

/**
 * True when a forecast that asked for [forecastDays] of [resolvedModel] serves a request for
 * [minimumForecastDays]: a fallback model with a shorter horizon was asked for all of its days.
 */
fun coversForecastDays(forecastDays: Int, resolvedModel: ForecastModel?, minimumForecastDays: Int): Boolean =
    forecastDays >= minOf(minimumForecastDays, resolvedModel?.forecastHorizonDays ?: minimumForecastDays)

/** A durable cache record decoded for display. */
data class SavedForecast(
    val hourlyData: HourlyForecastData,
    val resolvedModel: ForecastModel,
    val fetchedAtMillis: Long,
    val forecastDays: Int,
    val expiresAtMillis: Long,
    val modelRun: ModelRun? = null,
) {
    /** True when this record can be shown instead of downloading a new forecast. */
    fun isCurrent(minimumForecastDays: Int, nowMillis: Long): Boolean =
        nowMillis < forecastRefreshAtMillis(fetchedAtMillis, expiresAtMillis, nowMillis) &&
            coversForecastDays(forecastDays, resolvedModel, minimumForecastDays) &&
            hasCompleteDays()

    /** True when every day kept is still complete: an older version could save one with a gap. */
    fun hasCompleteDays(): Boolean =
        hourlyData.hasRequiredForecastWindow(minOf(forecastDays, hourlyData.dailyForecasts.size))

    /** True when this record is still worth showing after a failed download. */
    fun isUsableOffline(nowMillis: Long): Boolean =
        !isForecastTooOld(fetchedAtMillis, nowMillis) &&
            hourlyData.withoutPastDays(nowMillis).hasRequiredForecastWindow(forecastDays = 1)
}

/** Decodes the record, or returns null when its content cannot be read. */
fun ForecastCacheRecord.toSavedForecast(json: Json): SavedForecast? {
    val requestedModel = ForecastModel.fromApiName(requestedModelApiName)
    val model = ForecastModel.fromApiName(resolvedModelApiName) ?: requestedModel
    val hourlyData = try {
        json.decodeFromString(HourlyForecastData.serializer(), hourlyDataJson)
    } catch (_: IllegalArgumentException) {
        null
    }
    return if (model == null || hourlyData == null) null else SavedForecast(
        hourlyData = hourlyData,
        resolvedModel = model,
        fetchedAtMillis = fetchedAtMillis,
        forecastDays = forecastDays,
        expiresAtMillis = minOf(
            nextExpectedUpdateMillis,
            forecastExpiresAtMillis(hourlyData, fetchedAtMillis, model, modelRun),
        ),
        modelRun = modelRun,
    )
}

/**
 * Runs [fetch] and falls back to the saved forecast when it fails or is slow. [showSaved] may run
 * more than once and must not replace a forecast that is already shown. The failure is rethrown,
 * so the caller can mark the saved forecast as stale.
 */
@Suppress("TooGenericExceptionCaught")
suspend fun <T> fetchWithSavedFallback(showSaved: suspend () -> Unit, fetch: suspend () -> T): T = coroutineScope {
    val slowFetch = launch {
        delay(SAVED_FORECAST_GRACE_MILLIS)
        showSaved()
    }
    try {
        fetch()
    } catch (exception: CancellationException) {
        throw exception
    } catch (failure: Throwable) {
        if (failure.isFatalRuntimeError()) throw failure
        slowFetch.cancelAndJoin()
        showSaved()
        throw failure
    } finally {
        slowFetch.cancel()
    }
}
