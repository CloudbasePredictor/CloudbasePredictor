package com.cloudbasepredictor.data.forecast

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

/** Waits for a wall-clock time and survives a suspended device, see [forecastClock]. */
internal suspend fun delayUntil(deadlineMillis: Long, nowMillis: () -> Long) {
    while (true) {
        val remaining = deadlineMillis - nowMillis()
        if (remaining <= 0) return
        delay(remaining.coerceAtMost(MAX_SLEEP_MILLIS))
    }
}

private const val MAX_SLEEP_MILLIS = 60_000L
