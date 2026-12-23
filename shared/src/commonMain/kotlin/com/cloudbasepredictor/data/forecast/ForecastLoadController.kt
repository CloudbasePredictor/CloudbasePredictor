package com.cloudbasepredictor.data.forecast

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/**
 * One forecast target's load state. Platform adapters supply fetching, clocks, expiry, and the
 * saved forecast shown while a download is slow or after it failed.
 */
class ForecastLoadController<T : Any>(
    private val fetch: suspend (forceRefresh: Boolean) -> T,
    private val refreshAtMillis: (T, Long) -> Long,
    private val nowMillis: () -> Long,
    private val readSaved: suspend () -> T? = { null },
) {
    data class State<T>(
        val value: T? = null,
        val isLoading: Boolean = false,
        val error: ForecastLoadError? = null,
    ) {
        val failed: Boolean get() = error != null
    }

    private val mutableState = MutableStateFlow(State<T>())
    val state = mutableState.asStateFlow()
    private val requestMutex = Mutex()
    private val scheduledRefresh = MutableStateFlow<Schedule?>(null)
    private var scheduleGeneration = 0L
    private var failures = 0

    /** A busy controller ignores duplicate requests; cancellation always reaches its caller. */
    @Suppress("TooGenericExceptionCaught")
    suspend fun load(forceRefresh: Boolean = false): Boolean {
        if (!requestMutex.tryLock()) return false
        var nextRefresh: Long? = null
        mutableState.update { it.copy(isLoading = true, error = null) }
        return try {
            val value = fetchWithSavedFallback(::showSaved) { fetch(forceRefresh) }
            currentCoroutineContext().ensureActive()
            val now = nowMillis()
            // A response that is already stale backs off like a failure instead of reloading in a loop.
            val deadline = refreshAtMillis(value, now)
            failures = if (deadline > now) 0 else failures + 1
            nextRefresh = if (failures == 0) deadline else now + ForecastRefreshScheduler.retryDelayMillis(failures)
            mutableState.value = State(value = value)
            true
        } catch (exception: CancellationException) {
            throw exception
        } catch (failure: Throwable) {
            // Any other failure, including a browser fetch Error, is a load error the user can retry.
            if (failure.isFatalRuntimeError()) throw failure
            failures++
            val error = failure.toForecastLoadError()
            mutableState.update { it.copy(isLoading = false, error = error) }
            if (mutableState.value.value != null) {
                nextRefresh = nowMillis() + ForecastRefreshScheduler.retryDelayMillis(failures, error)
            }
            false
        } finally {
            mutableState.update { it.copy(isLoading = false) }
            if (nextRefresh == null && mutableState.value.value != null) {
                nextRefresh = nowMillis() + ForecastRefreshScheduler.retryDelayMillis(1)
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

    private suspend fun showSaved() {
        if (mutableState.value.value != null) return
        val saved = readSaved() ?: return
        mutableState.update { it.copy(value = saved) }
    }

    /** Run in the platform lifecycle scope; leaving the target cancels delays and active requests. */
    suspend fun runAutoRefresh() {
        scheduledRefresh.filterNotNull().collectLatest { schedule ->
            delayUntil(schedule.deadlineMillis, nowMillis)
            load(forceRefresh = true)
        }
    }

    private data class Schedule(val generation: Long, val deadlineMillis: Long)
}
