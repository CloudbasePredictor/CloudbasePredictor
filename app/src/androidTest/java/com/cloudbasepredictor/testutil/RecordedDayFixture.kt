package com.cloudbasepredictor.testutil

import androidx.test.platform.app.InstrumentationRegistry

/**
 * The recorded Brauneck day of 18 April 2026 that the tests pin their numbers to, from the assets of the test APK
 * (`app/src/fixtures/simulated/`). The simulated data source of the app shows the showcase days instead.
 */
object RecordedDayFixture {
    const val PATH = "simulated/brauneck_icon_seamless_20260418.json"

    fun read(): String = InstrumentationRegistry.getInstrumentation().context.assets.open(PATH)
        .bufferedReader().use { it.readText() }
}
