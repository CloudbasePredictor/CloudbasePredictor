package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.remote.unaskedLoad
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * One forecast target's load state. Platform adapters supply fetching, clocks, expiry, and the
 * saved forecast shown while a download is slow or after it failed.
 *
 * Not thread-safe: call it from one thread, such as the main one.
 */
class ForecastLoadController<T : Any>(
    private val fetch: suspend (forceRefresh: Boolean) -> T,
    private val refreshAtMillis: (T, Long) -> Long,
    private val nowMillis: () -> Long,
    private val readSaved: suspend () -> T? = { null },
    private val timeSource: TimeSource = TimeSource.Monotonic,
    /** A forecast shown from the start, such as one still in memory; [runAutoRefresh] refreshes it when due. */
    initial: T? = null,
) {
    data class State<T>(
        val value: T? = null,
        val isLoading: Boolean = false,
        val error: ForecastLoadError? = null,
    ) {
        val failed: Boolean get() = error != null

        /** A shown forecast stays marked as not refreshed until a refresh succeeds. */
        internal fun loading() = copy(isLoading = true, error = if (value == null) null else error)
    }

    private val mutableState = MutableStateFlow(State(value = initial))
    val state = mutableState.asStateFlow()
    private val requestMutex = Mutex()
    private val scheduledRefresh = MutableStateFlow(
        initial?.let { value -> Schedule(generation = 0, deadlineMillis = { now -> refreshAtMillis(value, now) }) },
    )
    private var scheduleGeneration = 0L
    private var failures = 0
    private var serverWait: RetryWait? = null

    /**
     * A refresh the user asked for. Returns why it failed, or null. A wait that the service asked
     * for is respected: until it ends, the last failure is returned without a request.
     */
    suspend fun refresh(): ForecastLoadError? {
        if (isServerWaiting() || !load(forceRefresh = true)) {
            return mutableState.value.takeUnless { it.isLoading }?.error
        }
        return null
    }

    /** A busy controller ignores duplicate requests; cancellation always reaches its caller. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun load(forceRefresh: Boolean = false): Boolean {
        if (!requestMutex.tryLock()) return false
        var nextRefresh: ((Long) -> Long)? = null
        mutableState.update { it.loading() }
        return try {
            val value = fetchWithSavedFallback(::showSaved) { fetch(forceRefresh) }
            currentCoroutineContext().ensureActive()
            nextRefresh = refreshAfterSuccess(value)
            mutableState.value = State(value = value)
            true
        } catch (exception: CancellationException) {
            throw exception
        } catch (failure: Throwable) {
            // Any other failure, including a browser fetch Error, is a load error the user can retry.
            if (failure.isFatalRuntimeError()) throw failure
            failures++
            val error = failure.toForecastLoadError()
            serverWait = error.retryAfterMillis?.let { RetryWait(it, nowMillis, timeSource) }
            mutableState.update { it.copy(isLoading = false, error = error) }
            if (mutableState.value.value != null) {
                nextRefresh = refreshAfter(ForecastRefreshScheduler.retryDelayMillis(failures, error))
            }
            false
        } finally {
            mutableState.update { it.copy(isLoading = false) }
            if (nextRefresh == null && mutableState.value.value != null) {
                nextRefresh = refreshAfter(ForecastRefreshScheduler.retryDelayMillis(1))
            }
            val schedule = nextRefresh?.let { Schedule(++scheduleGeneration, it) }
            requestMutex.unlock()
            // Publish only after releasing the request: collectLatest can cancel its old attempt.
            if (schedule != null) {
                scheduledRefresh.update { current ->
                    if (current != null && current.generation > schedule.generation) current else schedule
                }
            }
        }
    }

    private fun refreshAfterSuccess(value: T): (Long) -> Long {
        val now = nowMillis()
        // A response that is already stale backs off like a failure instead of reloading in a loop.
        val deadline = refreshAtMillis(value, now)
        failures = if (deadline > now) 0 else failures + 1
        return if (failures == 0) {
            // Asked again while waiting: a corrected clock can make the forecast due earlier.
            { minOf(deadline, refreshAtMillis(value, it)) }
        } else {
            refreshAfter(ForecastRefreshScheduler.retryDelayMillis(failures))
        }
    }

    private fun isServerWaiting() = (serverWait?.remainingMillis ?: 0) > 0

    private fun refreshAfter(delayMillis: Long): (Long) -> Long {
        val wait = RetryWait(delayMillis, nowMillis, timeSource)
        return { now -> now + wait.remainingMillis }
    }

    private suspend fun showSaved() {
        if (mutableState.value.value != null) return
        val saved = readSaved() ?: return
        mutableState.update { it.copy(value = saved) }
    }

    /** Call when the network is back: loads once what failed without it, and nothing else. */
    suspend fun loadAfterOffline() {
        // A load that started without the network may still be about to fail.
        requestMutex.withLock { }
        if (mutableState.value.error == ForecastLoadError.Offline) unaskedLoad { load() }
    }

    /** Run in the platform lifecycle scope; leaving the target cancels delays and active requests. */
    suspend fun runAutoRefresh() {
        scheduledRefresh.filterNotNull().collectLatest { schedule ->
            delayUntil(nowMillis, schedule.deadlineMillis)
            unaskedLoad { load(forceRefresh = true) }
        }
    }

    private data class Schedule(val generation: Long, val deadlineMillis: (Long) -> Long)
}
