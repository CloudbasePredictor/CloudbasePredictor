package com.cloudbasepredictor.data.forecast

/** Shared retry timing of [ForecastLoadController]. */
object ForecastRefreshScheduler {
    /** Retry transient failures after 30 seconds, doubling up to five minutes. */
    fun retryDelayMillis(failures: Int): Long =
        (INITIAL_RETRY_MILLIS * (1L shl (failures - 1).coerceIn(0, MAX_BACKOFF_SHIFT)))
            .coerceAtMost(MAX_RETRY_MILLIS)

    /** The same delay, or longer when the service asked for a longer wait. */
    fun retryDelayMillis(failures: Int, error: ForecastLoadError?): Long = maxOf(
        retryDelayMillis(failures),
        error?.retryAfterMillis ?: 0,
    )

    private const val INITIAL_RETRY_MILLIS = 30_000L
    private const val MAX_RETRY_MILLIS = 300_000L
    private const val MAX_BACKOFF_SHIFT = 4
}
