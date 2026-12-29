package com.cloudbasepredictor.data.foehn

import kotlinx.coroutines.flow.Flow

/** Where the screens get the foehn at a place from: null outside the region or while it is not shown. */
fun interface FoehnStateSource {
    fun observe(latitude: Double, longitude: Double): Flow<FoehnState?>

    /**
     * The user asked for the forecast again: a foehn on screen whose last request failed is asked for again at
     * once. Otherwise nothing is sent: not while a request runs, for a current answer, or before a wait that the
     * service named ends.
     */
    fun retryFailed() = Unit

    /** Call when the network is back: a foehn on screen that failed without it is asked for once, and nothing else. */
    fun retryAfterOffline() = Unit
}
