package com.cloudbasepredictor.ui.panes

/** What the timer on the map shows, see [RestingMapLoader.timer]. Without drawing, for Compose and HTML. */
sealed interface ForecastMapTimer {
    /**
     * The forecast loads at [endMs] of the clock of [ForecastMapLoads], after a wait of [totalMs]. [firstSeconds] is
     * what was left when the timer appeared: the screen reader says only that.
     */
    data class Waiting(val endMs: Long, val totalMs: Long, val firstSeconds: Int) : ForecastMapTimer {
        /** The number to show: never 0, the load comes then. */
        fun secondsAt(nowMs: Long): Int = wholeSeconds(leftMs(nowMs))

        /** The part of the ring that is left; [inSteps] of whole seconds for reduced motion. */
        fun ringPartAt(nowMs: Long, inSteps: Boolean): Float {
            val shownMs = if (inSteps) secondsAt(nowMs) * MILLIS_PER_SECOND else leftMs(nowMs)
            return (shownMs.toFloat() / totalMs).coerceAtMost(1f)
        }

        private fun leftMs(nowMs: Long) = (endMs - nowMs).coerceIn(0, totalMs)
    }

    data object Loading : ForecastMapTimer
}

/** What the screen reader says about the timer; it hears each text once, not the running seconds. */
data class ForecastMapTimerStrings(
    /** The forecast updates in this many seconds. */
    val waiting: (seconds: Int) -> String,
    val loading: String,
)

internal fun wholeSeconds(ms: Long): Int = ((ms + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt().coerceAtLeast(1)

private const val MILLIS_PER_SECOND = 1_000L
