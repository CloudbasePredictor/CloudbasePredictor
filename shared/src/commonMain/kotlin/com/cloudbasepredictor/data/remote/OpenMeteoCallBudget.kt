package com.cloudbasepredictor.data.remote

import com.cloudbasepredictor.data.storage.KeyValueStorage
import io.ktor.http.HttpStatusCode
import kotlin.coroutines.CoroutineContext
import kotlin.math.ceil
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The app's own stop on Open-Meteo calls and the one wait after an answer 429, for every kind of request. The free
 * service allows 600 calls a minute, 5,000 an hour and 10,000 a day to one address; the app stops at half of each,
 * and loads nobody asked for ([unaskedLoad]) at half of that.
 *
 * The hour, the day, the wait and the last stops are kept in [storage], which browser tabs share; the minute lasts as
 * long as the process. A [storage] that fails costs only that. Safe from any thread: the work happens on [dispatcher].
 */
class OpenMeteoCallBudget(
    private val storage: KeyValueStorage,
    private val nowMillis: () -> Long,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val mutex = Mutex()
    private var minute = Window()
    private var saved = Saved()

    /** Until then other devices behind the same address leave too little for loads nobody asked for. */
    private var addressBusyUntilMillis = 0L

    /**
     * Counts a request of [weight] calls before it is sent. Throws what an answer 429 throws when the service asked to
     * wait or the request does not fit any more.
     */
    suspend fun take(weight: Double, unasked: Boolean) = update { now ->
        val waitMillis = saved.waitUntilMillis - now
        if (waitMillis > 0) throw tooManyRequests("Open-Meteo asked to wait.", waitMillis)
        if (weight > 0) {
            // An unasked load names no wait: a tap may still load at once.
            if (unasked && now < addressBusyUntilMillis) {
                saved = saved.copy(lastStop = OpenMeteoStop(now, OpenMeteoStopReason.BUSY_ADDRESS))
                throw tooManyRequests("The address is busy.", null)
            }
            fun stopOf(span: Span) = if (unasked) span.stop * UNASKED_SHARE else span.stop
            fun millisUntilRoom(span: Span) = window(span).millisUntilRoom(weight, stopOf(span), span, now)
            val fullest = Span.entries.maxBy(::millisUntilRoom)
            val untilRoomMillis = millisUntilRoom(fullest)
            if (untilRoomMillis > 0) {
                saved = saved.copy(lastStop = OpenMeteoStop(now, fullest.reason, stopOf(fullest).toInt()))
                throw tooManyRequests("The app stops at half of the limit.", untilRoomMillis.takeUnless { unasked })
            }
            count(weight)
        }
    }

    /** A request of [weight] calls did not reach the service. */
    suspend fun giveBack(weight: Double) = update { count(-weight) }

    /** The service answered a request of [weight] calls. */
    internal suspend fun onAnswer(weight: Double, report: OpenMeteoCallReport) = update { now ->
        report.cost?.let { count(it - weight) }
        if (report.limit != null && report.remaining != null) {
            val isBusy = report.remaining < report.limit * STOP_SHARE
            addressBusyUntilMillis = if (isBusy) minOf(report.resetAtMillis, now + report.windowMillis) else 0
        }
    }

    /** The service answered 429: nothing is sent until its wait is over. */
    suspend fun onRateLimited(retryAfterMillis: Long?) = update { now ->
        val waitMillis = retryAfterMillis?.takeIf { it > 0 } ?: UNNAMED_WAIT_MILLIS
        saved = saved.copy(waitUntilMillis = maxOf(saved.waitUntilMillis, now + waitMillis), refusedAtMillis = now)
    }

    /** For the About screen; counts and stores nothing. */
    suspend fun usage(): OpenMeteoUsage = withContext(dispatcher) {
        mutex.withLock {
            val now = nowMillis()
            val state = (readStorage() ?: saved).at(now)
            OpenMeteoUsage(
                dayCalls = ceil(state.day.callsAt(now, Span.DAY)).toInt(),
                dayStop = Span.DAY.stop.toInt(),
                lastStop = state.lastStop,
                refusedAtMillis = state.refusedAtMillis,
            )
        }
    }

    private suspend fun update(change: (now: Long) -> Unit) = withContext(dispatcher) {
        mutex.withLock {
            val stored = readStorage()
            val now = nowMillis()
            saved = (stored ?: saved).at(now)
            minute = minute.at(now, Span.MINUTE)
            try {
                change(now)
            } finally {
                if (saved != stored) writeStorage()
            }
        }
    }

    private fun window(span: Span) = when (span) {
        Span.MINUTE -> minute
        Span.HOUR -> saved.hour
        Span.DAY -> saved.day
    }

    private fun count(weight: Double) {
        minute += weight
        saved = saved.copy(hour = saved.hour + weight, day = saved.day + weight)
    }

    // A request must not fail because the storage does; the count goes on in memory.
    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private fun readStorage(): Saved? = try {
        storage.getString(STORAGE_KEY)?.let { Json.decodeFromString(Saved.serializer(), it) }
    } catch (_: Exception) {
        null
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private fun writeStorage() = try {
        storage.putString(STORAGE_KEY, Json.encodeToString(Saved.serializer(), saved))
    } catch (_: Exception) {
        // See readStorage.
    }

    private fun tooManyRequests(message: String, retryAfterMillis: Long?) = RemoteApiException(
        statusCode = HttpStatusCode.TooManyRequests.value,
        message = "Not sent: $message",
        retryAfterMillis = retryAfterMillis,
    )

    @Suppress("MagicNumber") // The limits of the service, see above.
    private enum class Span(val millis: Long, val stop: Double, val reason: OpenMeteoStopReason) {
        MINUTE(60_000L, 600 * STOP_SHARE, OpenMeteoStopReason.MINUTE),
        HOUR(3_600_000L, 5_000 * STOP_SHARE, OpenMeteoStopReason.HOUR),
        DAY(86_400_000L, 10_000 * STOP_SHARE, OpenMeteoStopReason.DAY),
    }

    @Serializable
    private data class Saved(
        val hour: Window = Window(),
        val day: Window = Window(),
        val waitUntilMillis: Long = 0,
        val lastStop: OpenMeteoStop? = null,
        /** The last answer 429. */
        val refusedAtMillis: Long? = null,
    ) {
        /** A clock that was set back does not make the wait longer than the longest one, a day. */
        fun at(now: Long) = copy(
            hour = hour.at(now, Span.HOUR),
            day = day.at(now, Span.DAY),
            waitUntilMillis = minOf(waitUntilMillis, now + Span.DAY.millis),
        )
    }

    /**
     * The calls [used] in the minute, hour or day number [index] and in the one [before]. The share of the one before
     * that is less than its length ago still counts, so two of them never add up to a full limit.
     */
    @Serializable
    private data class Window(val index: Long = 0, val used: Double = 0.0, val before: Double = 0.0) {
        operator fun plus(weight: Double) = copy(used = (used + weight).coerceAtLeast(0.0))

        /** After a clock was set back, a later window goes on as the current one. */
        fun at(now: Long, span: Span): Window {
            val current = now.floorDiv(span.millis)
            return when {
                current <= index -> copy(index = current)
                current == index + 1 -> Window(current, before = used)
                else -> Window(current)
            }
        }

        fun callsAt(now: Long, span: Span) = used + before * (1 - now.mod(span.millis).toDouble() / span.millis)

        fun millisUntilRoom(weight: Double, stop: Double, span: Span, now: Long): Long {
            val elapsed = now.mod(span.millis)
            val room = stop - weight
            fun millisUntilShareFits(calls: Double, fits: Double) = ceil(span.millis * (1 - fits / calls)).toLong()
            return when {
                // Heavier than the stop itself: it never fits.
                room < 0 -> span.millis
                callsAt(now, span) <= room -> 0
                used <= room -> millisUntilShareFits(before, room - used) - elapsed
                else -> span.millis - elapsed + millisUntilShareFits(used, room)
            }.coerceIn(0, Span.DAY.millis)
        }
    }

    private companion object {
        const val STORAGE_KEY = "open_meteo_calls"
        const val STOP_SHARE = 0.5
        const val UNASKED_SHARE = 0.5

        /** For an answer 429 that names no wait: too many requests at once. A used up limit names one. */
        const val UNNAMED_WAIT_MILLIS = 60_000L
    }
}

/** What the About screen tells about the calls. */
data class OpenMeteoUsage(
    /** The calls of the last 24 hours that count towards [dayStop]. */
    val dayCalls: Int,
    val dayStop: Int,
    /** The last request the app did not send. */
    val lastStop: OpenMeteoStop?,
    /** When the service last answered 429. */
    val refusedAtMillis: Long?,
)

@Serializable
data class OpenMeteoStop(
    val atMillis: Long,
    val reason: OpenMeteoStopReason,
    /** The calls the app allows itself in that minute, hour or day; null for a busy address. */
    val limit: Int? = null,
)

/** The limit that a request did not fit, or the calls of other devices behind the same address. */
enum class OpenMeteoStopReason { MINUTE, HOUR, DAY, BUSY_ADDRESS }

/** What an answer tells about the calls: its own [cost], and what is left of the [limit] of the whole address. */
internal class OpenMeteoCallReport(
    val cost: Double?,
    val limit: Double?,
    val remaining: Double?,
    /** When [remaining] starts anew, by the clock of the service. */
    val resetAtMillis: Long,
    /** The length of the [limit]: a minute, an hour or a day. */
    val windowMillis: Long,
)

/** Marks the loads inside as not asked for by the user, such as a refresh by itself. */
suspend fun <T> unaskedLoad(block: suspend () -> T): T = withContext(UnaskedLoad) { block() }

internal object UnaskedLoad : CoroutineContext.Element, CoroutineContext.Key<UnaskedLoad> {
    override val key get() = this
}
