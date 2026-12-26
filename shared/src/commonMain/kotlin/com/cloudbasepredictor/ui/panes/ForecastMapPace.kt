package com.cloudbasepredictor.ui.panes

/**
 * The downloads caused by moving a map, and the pause after each of them, which grows while the user keeps exploring.
 * One for the whole app: every map counts here, and a map that is made anew, as after a turn of the phone, goes on
 * at the same pace. In memory only; use it on the main thread.
 *
 * Times are of any one clock. One that only goes forward is best; when it is set back, the last pause starts again.
 */
class ForecastMapPace {
    /** When the counted loads started, the last one at the end. */
    private var loads = emptyList<Long>()

    internal fun countLoad(nowMs: Long) {
        followClock(nowMs)
        loads = loads.filter { nowMs - it < COUNTED_MS } + nowMs
    }

    /** The pause since the last load, null when it is over. */
    internal fun pauseAt(nowMs: Long): ForecastMapPause? {
        followClock(nowMs)
        val pauseMs = when {
            loads.size < LOADS_WITH_SHORT_PAUSE -> SHORT_PAUSE_MS
            loads.size < LOADS_WITH_MEDIUM_PAUSE -> MEDIUM_PAUSE_MS
            else -> LONG_PAUSE_MS
        }
        return loads.lastOrNull()?.let { ForecastMapPause(it, it + pauseMs) }?.takeIf { nowMs < it.endMs }
    }

    /** After the clock was set back, the last load counts as started now, and the others keep their distance to it. */
    private fun followClock(nowMs: Long) {
        val aheadMs = (loads.lastOrNull() ?: return) - nowMs
        if (aheadMs > 0) loads = loads.map { it - aheadMs }
    }
}

internal data class ForecastMapPause(val startMs: Long, val endMs: Long)

/** The first loads wait [SHORT_PAUSE_MS] for each other, the next ones up to [LOADS_WITH_MEDIUM_PAUSE] longer. */
private const val LOADS_WITH_SHORT_PAUSE = 5
private const val LOADS_WITH_MEDIUM_PAUSE = 30
private const val SHORT_PAUSE_MS = 2_000L
private const val MEDIUM_PAUSE_MS = 5_000L
private const val LONG_PAUSE_MS = 10_000L
private const val COUNTED_MS = 15 * 60 * 1_000L
