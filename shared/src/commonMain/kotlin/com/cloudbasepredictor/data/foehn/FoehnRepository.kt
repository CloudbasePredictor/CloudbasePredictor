package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastRefreshScheduler
import com.cloudbasepredictor.data.forecast.RetryWait
import com.cloudbasepredictor.data.forecast.delayUntil
import com.cloudbasepredictor.data.forecast.forecastRefreshAtMillis
import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.forecast.isForecastTooOld
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.forecast.nextExpectedModelUpdateMillis
import com.cloudbasepredictor.data.forecast.toForecastLoadError
import com.cloudbasepredictor.data.forecast.utcOffsetSecondsAt
import com.cloudbasepredictor.data.remote.unaskedLoad
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnChart
import com.cloudbasepredictor.domain.foehn.FoehnDayInput
import com.cloudbasepredictor.domain.foehn.FoehnPlace
import com.cloudbasepredictor.domain.foehn.FoehnPointValues
import com.cloudbasepredictor.domain.foehn.FoehnProbability
import com.cloudbasepredictor.domain.foehn.FoehnRuleHour
import com.cloudbasepredictor.domain.foehn.FoehnRegion
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.centralEuropeanUtcOffsetHours
import com.cloudbasepredictor.model.ForecastModel
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/** Foehn at a place of the region, as the screens can show it. */
sealed interface FoehnState {
    val place: FoehnPlace

    /** The pressure is being asked for. */
    data class Loading(override val place: FoehnPlace) : FoehnState

    /**
     * The values at the fixed points for today and the next 4 days, one entry per day. [isStale] when a newer
     * download failed and these come from the saved answer.
     */
    data class Ready(
        override val place: FoehnPlace,
        val days: List<FoehnDay>,
        val fetchedAtMillis: Long,
        val isStale: Boolean,
    ) : FoehnState {
        /** The days with levels at the place, with the signal of each hour of the answer and the day's numbers. */
        fun levelDays(): List<FoehnLevelDay> = days.mapNotNull { day ->
            val dayInput = day.input
            if (!place.hasLevels(dayInput)) return@mapNotNull null
            val levels = place.day(dayInput, day.hours.map { FoehnRuleHour(it.hour, it.points) })
            FoehnLevelDay(
                date = day.date,
                dayIndex = day.dayIndex,
                chart = levels.chart,
                daySignal = levels.daySignal,
                levelHours = dayInput.localDayHours,
                probability = levels.probability,
                hours = day.hours.map { hour ->
                    FoehnHour(
                        hour = hour.hour,
                        pressureDifferenceHpa = hour.points.sectorDifferenceHpa(place.sector),
                        signal = levels.signals[hour.hour] ?: FoehnSignal.NO_DATA,
                    )
                },
            )
        }

        /**
         * The signal of a local hour: null on a day without levels, [FoehnSignal.NO_DATA] on a day with levels but
         * without a value for that hour.
         */
        fun signalAt(date: String, hour: Int): FoehnSignal? =
            levelDays().firstOrNull { it.date == date }?.let { day ->
                day.hours.firstOrNull { it.hour == hour }?.signal ?: FoehnSignal.NO_DATA
            }
    }

    /** The download failed and nothing usable is saved: every day with levels has no data. */
    data class Unavailable(override val place: FoehnPlace) : FoehnState
}

/**
 * A local day of the answer: its date, index from today and hours. [ruleDate] is the date whose month and clock the
 * rule takes: the day's own, but for a recorded day of the simulated data, which keeps the season it was recorded in.
 */
data class FoehnDay(
    val date: String,
    val dayIndex: Int,
    val hours: List<FoehnPointHour>,
    val ruleDate: String = date,
) {
    val month: Int get() = ruleDate.substring(MONTH_START, MONTH_END).toInt()

    /** What the rule needs to know about the day itself. */
    val input: FoehnDayInput get() = FoehnDayInput(month, dayIndex, centralEuropeanUtcOffsetHours(ruleDate))
}

/** The values at the fixed points in one local hour; an hour the answer does not have is missing from its day. */
data class FoehnPointHour(val hour: Int, val points: FoehnPointValues)

/**
 * A day with levels at a place: the curve and limits of the sheet, the level of the day and its numbers (null where
 * none is shown), both from the hours between 06 and 18 UTC ([levelHours], in local hours), and the hours with their
 * signals.
 */
data class FoehnLevelDay(
    val date: String,
    val dayIndex: Int,
    val chart: FoehnChart,
    val hours: List<FoehnHour>,
    val probability: FoehnProbability? = null,
    val daySignal: FoehnSignal = FoehnSignal.NO_DATA,
    val levelHours: IntRange? = null,
)

/** One local hour: the difference of the sector's pair, south minus north, hPa, and the signal for the place. */
data class FoehnHour(val hour: Int, val pressureDifferenceHpa: Double?, val signal: FoehnSignal)

/**
 * The foehn signals of places in the Alps. Only places of the [FoehnRegion] ask for anything, and only while
 * [enabled] is true. Each [FoehnSector] needs one request for its fixed points, so all places of a sector share
 * the answer; it is kept in [store] like a forecast and asked for again when the model is expected to have a newer
 * run or the first day is over.
 */
class FoehnRepository(
    private val store: ForecastCacheStore,
    private val fetch: suspend (FoehnSector) -> FoehnPressureSeries,
    private val enabled: Flow<Boolean>,
    private val nowMillis: () -> Long,
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : FoehnStateSource {
    private val mutex = Mutex()
    private val loaded = mutableMapOf<FoehnSector, SavedFoehnPressure>()

    /** Only a place that waits after a failure listens, so nothing is kept for later. */
    private val userRetries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** A return also counts if the current request has yet to report an offline failure. */
    private val networkReturns = MutableStateFlow(0)

    override fun retryFailed() {
        userRetries.tryEmit(Unit)
    }

    override fun retryAfterOffline() {
        networkReturns.update { it + 1 }
    }

    /**
     * The foehn at a place: null outside the region or while the setting is off. Otherwise the result, preceded by
     * [FoehnState.Loading] only when a request is needed. While collected it checks again when the answer expires or
     * the local day ends, and after a failure with the backoff of the forecast, so the days always start today.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observe(latitude: Double, longitude: Double): Flow<FoehnState?> {
        val place = FoehnRegion.locate(latitude, longitude) ?: return flowOf(null)
        return enabled.distinctUntilChanged().flatMapLatest { isEnabled ->
            if (isEnabled) checkedStates(place) else flowOf(null)
        }
    }

    private fun checkedStates(place: FoehnPlace): Flow<FoehnState> = flow {
        var result = current(place) ?: run {
            emit(FoehnState.Loading(place))
            load(place)
        }
        var failures = 0
        while (true) {
            emit(result.state)
            var isAsked: Boolean? = null
            failures = if (result.error != null) failures + 1 else 0
            // One long delay stands still while the device or the tab sleeps, so the wait follows the wall clock. A
            // retry also ends by the time waited; the check of an answer does not, so a clock set back by an hour
            // waits an hour longer, until the strip is shown again.
            if (result.error != null) {
                val retryMillis = ForecastRefreshScheduler.retryDelayMillis(failures, result.error)
                val wait = RetryWait(retryMillis, nowMillis, timeSource)
                val serverWait = result.error.retryAfterMillis?.let { RetryWait(it, nowMillis, timeSource) }
                isAsked = merge(
                    flow<Boolean?> {
                        delayUntil(nowMillis) { now -> now + wait.remainingMillis }
                        emit(null)
                    },
                    // The wait that the service named holds for the user too; the rest of the backoff does not.
                    userRetries.map { true }.filter { (serverWait?.remainingMillis ?: 0) <= 0 },
                    networkReturns
                        .filter { it != result.networkReturnsAtLoad && result.error == ForecastLoadError.Offline }
                        .map { false },
                ).first()
            } else {
                val checkAtMillis = maxOf(result.checkAtMillis, nowMillis() + MIN_CHECK_MILLIS)
                delayUntil(nowMillis) { checkAtMillis }
            }
            result = load(place, isAsked)
        }
    }

    /** A state and when to check again; after a failure, [error] decides that. */
    private class Checked(
        val state: FoehnState,
        val checkAtMillis: Long,
        val error: ForecastLoadError? = null,
        val networkReturnsAtLoad: Int = 0,
    )

    /** The saved answer when it is current, without a request. */
    private suspend fun current(place: FoehnPlace): Checked? = mutex.withLock {
        saved(place.sector)?.takeIf { it.isCurrent(nowMillis()) }?.let { place.checkedOf(it) }
    }

    private suspend fun saved(sector: FoehnSector): SavedFoehnPressure? =
        loaded[sector] ?: readSaved(sector)?.also { loaded[sector] = it }

    /**
     * The saved answer when it is current, otherwise a request. [isAsked] is true when the user asked for it, false for
     * a return of the network and null for a check by itself.
     */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun load(place: FoehnPlace, isAsked: Boolean? = null): Checked = mutex.withLock {
        val sector = place.sector
        val saved = saved(sector)
        if (saved != null && saved.isCurrent(nowMillis())) return@withLock place.checkedOf(saved)
        val networkReturnsAtLoad = networkReturns.value
        try {
            // The foehn is a warning: by itself only the renewal of an answer that can still be shown may be held back
            // first.
            val isUnasked = isAsked?.not() ?: (saved?.isUsableOffline(nowMillis()) == true)
            val pressure = if (isUnasked) unaskedLoad { fetch(sector) } else fetch(sector)
            val fresh = SavedFoehnPressure.of(pressure, nowMillis())
            loaded[sector] = fresh
            save(sector, fresh)
            place.checkedOf(fresh)
        } catch (exception: CancellationException) {
            throw exception
        } catch (failure: Throwable) {
            if (failure.isFatalRuntimeError()) throw failure
            val state = saved?.takeIf { it.isUsableOffline(nowMillis()) }?.let { place.stateOf(it, isStale = true) }
                ?: FoehnState.Unavailable(place)
            Checked(state, nowMillis(), failure.toForecastLoadError(), networkReturnsAtLoad)
        }
    }

    private fun FoehnPlace.checkedOf(saved: SavedFoehnPressure): Checked {
        val now = nowMillis()
        val checkAt = minOf(
            forecastRefreshAtMillis(saved.fetchedAtMillis, saved.expiresAtMillis, now),
            startOfLocalDayMillis(foehnLocalEpochDay(now) + 1),
        )
        return Checked(stateOf(saved, isStale = false), checkAt)
    }

    private fun FoehnPlace.stateOf(saved: SavedFoehnPressure, isStale: Boolean): FoehnState.Ready {
        val today = foehnLocalEpochDay(nowMillis())
        val series = saved.series
        val hoursByDate = series.hours.groupBy { it.date }
        val days = (0 until FOEHN_FORECAST_DAYS).map { dayIndex ->
            val date = isoDateOfEpochDay(today + dayIndex)
            FoehnDay(
                date = date,
                dayIndex = dayIndex,
                hours = hoursByDate[date].orEmpty().map { hour -> FoehnPointHour(hour.hour, series.valuesAt(hour)) },
                ruleDate = series.ruleDates[date] ?: date,
            )
        }
        return FoehnState.Ready(this, days, saved.fetchedAtMillis, isStale)
    }

    /** A saved answer that cannot be read is asked for again, like a missing one. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun readSaved(sector: FoehnSector): SavedFoehnPressure? = try {
        store.read(sector.storageId, ForecastModel.ICON_SEAMLESS.apiName)?.let { record ->
            json.decodeFromString(FoehnPressureSeries.serializer(), record.hourlyDataJson)
                .takeIf { it.matches(sector) }
                ?.let { SavedFoehnPressure(it, record.fetchedAtMillis, record.nextExpectedUpdateMillis) }
        }
    } catch (exception: CancellationException) {
        throw exception
    } catch (failure: Exception) {
        if (failure.isFatalRuntimeError()) throw failure
        null
    }

    /** The answer stays in memory when it cannot be saved. */
    @Suppress("TooGenericExceptionCaught")
    private suspend fun save(sector: FoehnSector, saved: SavedFoehnPressure) {
        val record = ForecastCacheRecord(
            placeId = sector.storageId,
            requestedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
            resolvedModelApiName = ForecastModel.ICON_SEAMLESS.apiName,
            forecastDays = FOEHN_FORECAST_DAYS,
            hourlyDataJson = json.encodeToString(FoehnPressureSeries.serializer(), saved.series),
            fetchedAtMillis = saved.fetchedAtMillis,
            nextExpectedUpdateMillis = saved.expiresAtMillis,
        )
        try {
            store.upsert(record)
        } catch (exception: CancellationException) {
            throw exception
        } catch (failure: Exception) {
            if (failure.isFatalRuntimeError()) throw failure
        }
    }

    private class SavedFoehnPressure(
        val series: FoehnPressureSeries,
        val fetchedAtMillis: Long,
        val expiresAtMillis: Long,
    ) {
        fun isCurrent(nowMillis: Long): Boolean =
            nowMillis < forecastRefreshAtMillis(fetchedAtMillis, expiresAtMillis, nowMillis)

        /** Not too old and still holding hours of today. */
        fun isUsableOffline(nowMillis: Long): Boolean {
            val today = isoDateOfEpochDay(foehnLocalEpochDay(nowMillis))
            return !isForecastTooOld(fetchedAtMillis, nowMillis) && series.hours.any { it.date == today }
        }

        companion object {
            /** Expires at the next expected run of the model or at the end of the local day, whichever is first. */
            fun of(series: FoehnPressureSeries, fetchedAtMillis: Long) = SavedFoehnPressure(
                series = series,
                fetchedAtMillis = fetchedAtMillis,
                expiresAtMillis = minOf(
                    nextExpectedModelUpdateMillis(fetchedAtMillis, ForecastModel.ICON_SEAMLESS),
                    startOfLocalDayMillis(foehnLocalEpochDay(fetchedAtMillis) + 1),
                ),
            )
        }
    }
}

/** The key of the saved answer of a sector among the forecasts; no place has an id like it. */
internal val FoehnSector.storageId: String get() = "foehn:$key"

private fun offsetMillisAt(epochMillis: Long): Long =
    (utcOffsetSecondsAt(FOEHN_TIME_ZONE, epochMillis) ?: CENTRAL_EUROPEAN_OFFSET_SECONDS) * SECOND_MILLIS

/** The day in [FOEHN_TIME_ZONE] at [epochMillis], counted from 1970-01-01. */
internal fun foehnLocalEpochDay(epochMillis: Long): Long =
    (epochMillis + offsetMillisAt(epochMillis)).floorDiv(DAY_MILLIS)

/** Clocks in the Alps change at 2 or 3 at night, so midnight has one offset. */
private fun startOfLocalDayMillis(epochDay: Long): Long {
    val localMidnight = epochDay * DAY_MILLIS
    return localMidnight - offsetMillisAt(localMidnight - CENTRAL_EUROPEAN_OFFSET_SECONDS * SECOND_MILLIS)
}

private const val CENTRAL_EUROPEAN_OFFSET_SECONDS = 3_600

/** A wrong clock must not turn the checks into a busy loop. */
private const val MIN_CHECK_MILLIS = 30_000L
private const val SECOND_MILLIS = 1_000L
private const val DAY_MILLIS = 86_400_000L
private const val MONTH_START = 5
private const val MONTH_END = 7
