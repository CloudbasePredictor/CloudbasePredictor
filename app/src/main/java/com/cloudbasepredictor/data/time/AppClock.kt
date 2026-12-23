package com.cloudbasepredictor.data.time

import dev.zacsweers.metro.Inject

/** Wall-clock time; replaced in tests that move it. */
fun interface AppClock {
    fun nowMillis(): Long
}

class SystemAppClock @Inject constructor() : AppClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
