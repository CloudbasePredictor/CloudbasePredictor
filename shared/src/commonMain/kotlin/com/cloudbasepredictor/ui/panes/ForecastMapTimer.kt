package com.cloudbasepredictor.ui.panes

/**
 * What the timer on the map shows: the wait for the next forecast and then its loading, and nothing for a wait of only
 * the second of rest or for a forecast that did not wait. Without a clock and without drawing, for Compose and HTML.
 *
 * Give it the wait of [RestingMapFollower.waitAt] when the map starts to move, when it rests and when the wait ends,
 * null included; it counts down by itself in between.
 */
class ForecastMapTimer {
    private var lastWait: ForecastMapWait? = null
    private var isLoading = false

    private var count: Count? = null

    /** When the wait that was shown gave way to its load, until that load is over. */
    private var handedOverMs: Long? = null

    /** The same [wait] object again changes nothing: it goes on counting down. */
    fun update(wait: ForecastMapWait?, isLoading: Boolean, nowMs: Long) {
        if (wait !== lastWait) {
            lastWait = wait
            if (wait == null) endCount(nowMs) else startCount(wait, nowMs)
        }
        if (isLoading != this.isLoading) {
            // The load after the wait is over; one that starts now is another one.
            if (isLoading && handedOverMs?.let { nowMs < it + LOAD_REPORT_MS } != true) handedOverMs = null
            this.isLoading = isLoading
        }
    }

    /** What to show, null for nothing: then it stays so until the next [update]. */
    fun faceAt(nowMs: Long): ForecastMapTimerFace? {
        val count = count?.takeIf { it.isShownAt(nowMs) }
        return when {
            count != null -> ForecastMapTimerFace.Waiting(
                leftMs = (count.endMs - nowMs).coerceAtLeast(0),
                totalMs = count.totalMs,
                firstSeconds = count.firstSeconds,
            )
            handedOverMs != null && (isLoading || isHandover(nowMs)) -> ForecastMapTimerFace.Loading
            else -> null
        }
    }

    private fun startCount(wait: ForecastMapWait, nowMs: Long) {
        val shown = count?.takeIf { it.isShownAt(nowMs) }
        val endMs = nowMs + wait.leftMs
        count = when {
            // The second of rest can outlast the pause: the ring must not fill up again for it.
            shown != null -> shown.copy(endMs = endMs, totalMs = maxOf(shown.totalMs, wait.totalMs))
            wait.leftMs > MAP_REST_MS -> Count(endMs, wait.totalMs, wholeSeconds(wait.leftMs))
            else -> null
        }
    }

    /** Without a wait either its load starts, or it was cancelled before its end. */
    private fun endCount(nowMs: Long) {
        val isOver = count?.let { it.isShownAt(nowMs) && it.endMs - nowMs <= HANDOVER_MS } == true
        if (isOver) handedOverMs = nowMs
        count = null
    }

    private fun isHandover(nowMs: Long) = handedOverMs?.let { nowMs < it + HANDOVER_MS } == true

    private data class Count(val endMs: Long, val totalMs: Long, val firstSeconds: Int) {
        /** A little longer than the wait, so that nothing blinks until the load starts. */
        fun isShownAt(nowMs: Long) = nowMs < endMs + HANDOVER_MS
    }
}

sealed interface ForecastMapTimerFace {
    /** [firstSeconds] is what was left when the timer appeared: the screen reader says only that. */
    data class Waiting(val leftMs: Long, val totalMs: Long, val firstSeconds: Int) : ForecastMapTimerFace {
        /** The number to show: never 0, the load comes then. */
        val seconds: Int get() = wholeSeconds(leftMs)

        /** The part of the ring that is left; [inSteps] of whole seconds for reduced motion. */
        fun ringPart(inSteps: Boolean): Float {
            val shownMs = if (inSteps) seconds * MILLIS_PER_SECOND else leftMs
            return (shownMs.toFloat() / totalMs.coerceAtLeast(1)).coerceAtMost(1f)
        }
    }

    data object Loading : ForecastMapTimerFace
}

/** What the screen reader says about the timer; it hears each text once, not the running seconds. */
data class ForecastMapTimerStrings(
    /** The forecast updates in this many seconds. */
    val waiting: (seconds: Int) -> String,
    val loading: String,
)

private fun wholeSeconds(ms: Long): Int = ((ms + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND).toInt().coerceAtLeast(1)

private const val MILLIS_PER_SECOND = 1_000L

/** The end of the wait and the start of its load are told apart by a few frames, on either side. */
private const val HANDOVER_MS = 250L

/** A busy device tells only after this time that the forecast loads. */
private const val LOAD_REPORT_MS = 2_000L
