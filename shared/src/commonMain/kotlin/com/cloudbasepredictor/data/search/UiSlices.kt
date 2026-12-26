package com.cloudbasepredictor.data.search

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Hands the thread back to the user interface. In a browser this must be a real macrotask (a timer), so the page
 * can draw and handle input; a coroutine `yield()` alone may resume in the same browser task. Elsewhere it is a
 * plain `yield()`. Either checks for cancellation.
 */
internal expect suspend fun yieldToUi()

/**
 * Splits a long loop into slices of about [SLICE] of work: call [check] often, it yields with [yieldToUi] once a
 * slice is used up. Time-based, so a slow device yields as often as it needs and a fast one barely pays for it.
 */
internal class UiSlicer {
    private var sliceStart = TimeSource.Monotonic.markNow()
    private var calls = 0

    suspend fun check() {
        if (++calls % CALLS_PER_CLOCK_READ != 0 || sliceStart.elapsedNow() < SLICE) return
        yieldToUi()
        sliceStart = TimeSource.Monotonic.markNow()
    }

    private companion object {
        val SLICE = 8.milliseconds
        const val CALLS_PER_CLOCK_READ = 16
    }
}
