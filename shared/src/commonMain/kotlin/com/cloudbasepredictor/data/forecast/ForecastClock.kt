package com.cloudbasepredictor.data.forecast

import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Emits the current time now, at every [nextChangeMillis] and at least once a minute while collected.
 *
 * The minute step matters after a sleep: a coroutine delay stands still while the device or the
 * browser tab is suspended, so one long delay would keep yesterday's labels on screen.
 */
fun forecastClock(nowMillis: () -> Long, nextChangeMillis: (Long) -> Long): Flow<Long> = flow {
    while (true) {
        val now = nowMillis()
        emit(now)
        delay((nextChangeMillis(now) - now).coerceIn(1, MAX_SLEEP_MILLIS))
    }
}

/**
 * Waits for a wall-clock time and survives a suspended device, see [forecastClock]. [deadlineMillis]
 * gets the current time and is asked again at every step, so it can follow a corrected clock.
 */
internal suspend fun delayUntil(nowMillis: () -> Long, deadlineMillis: (Long) -> Long) {
    while (true) {
        val now = nowMillis()
        val remaining = deadlineMillis(now) - now
        if (remaining <= 0) return
        delay(remaining.coerceAtMost(MAX_SLEEP_MILLIS))
    }
}

/**
 * A wait of [millis] that starts now. The wall clock ends it on time after a sleep, and [timeSource]
 * keeps it from getting longer when the wall clock is set back.
 */
class RetryWait(private val millis: Long, private val nowMillis: () -> Long, timeSource: TimeSource) {
    private val deadlineMillis = nowMillis() + millis
    private val start = timeSource.markNow()

    val remainingMillis: Long
        get() = minOf(deadlineMillis - nowMillis(), millis - start.elapsedNow().inWholeMilliseconds).coerceAtLeast(0)
}

private const val MAX_SLEEP_MILLIS = 60_000L
