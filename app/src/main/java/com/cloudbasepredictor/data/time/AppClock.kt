package com.cloudbasepredictor.data.time

import android.os.SystemClock
import dev.zacsweers.metro.Inject
import kotlin.time.AbstractLongTimeSource
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/** Wall-clock time; replaced in tests that move it. */
fun interface AppClock {
    fun nowMillis(): Long

    /** Time that goes on evenly when the wall clock is changed. */
    val timeSource: TimeSource get() = TimeSource.Monotonic
}

class SystemAppClock @Inject constructor() : AppClock {
    override fun nowMillis(): Long = System.currentTimeMillis()

    /** Unlike [TimeSource.Monotonic] it also counts while the device sleeps. */
    override val timeSource: TimeSource = object : AbstractLongTimeSource(DurationUnit.MILLISECONDS) {
        override fun read(): Long = SystemClock.elapsedRealtime()
    }
}
