package com.cloudbasepredictor.data.network

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/**
 * Counts the returns of the network after a loss. A loss is remembered while nobody watches, so a return meanwhile
 * counts as soon as [watch] is collected again.
 *
 * Not thread-safe: use it from one thread, such as the main one.
 */
class NetworkReturns(private val connection: NetworkConnection, private val timeSource: TimeSource) {
    private var isLost = false
    private var lastReturn: TimeMark? = null

    /**
     * Something failed without the network, or may fail while nobody watches. Android can tell of the loss later or not
     * at all, so the next return or the next start of [watch] counts.
     */
    fun noteLoss() {
        isLost = true
    }

    /**
     * Emits once per return, when the network has stayed for [SETTLE_TIME] and at least [MIN_INTERVAL] after the
     * return before, so a flickering network causes no series of requests. First it waits for [awaitIdle], such as for
     * the end of a running load; a return that is not emitted before the watch ends stays for the next one.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun watch(awaitIdle: suspend () -> Unit): Flow<Unit> = connection.isOnline()
        .distinctUntilChanged()
        .transformLatest { isOnline ->
            if (!isOnline) {
                isLost = true
            } else if (isLost) {
                val untilNext = lastReturn?.let { MIN_INTERVAL - it.elapsedNow() } ?: Duration.ZERO
                delay(maxOf(SETTLE_TIME, untilNext))
                awaitIdle()
                isLost = false
                lastReturn = timeSource.markNow()
                emit(Unit)
            }
        }

    internal companion object {
        val SETTLE_TIME = 2.seconds
        val MIN_INTERVAL = 30.seconds
    }
}
