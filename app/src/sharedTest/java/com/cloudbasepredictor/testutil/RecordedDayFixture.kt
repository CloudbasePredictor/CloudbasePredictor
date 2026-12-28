package com.cloudbasepredictor.testutil

/**
 * The recorded Brauneck day of 18 April 2026 that the tests pin their numbers to, from the Java resources of the
 * tests on the host and on a device alike (`app/src/fixtures/simulated/`). The simulated data source of the app shows
 * the showcase days instead.
 */
object RecordedDayFixture {
    const val PATH = "simulated/brauneck_icon_seamless_20260418.json"

    fun read(): String = checkNotNull(javaClass.classLoader?.getResourceAsStream(PATH)) { "No $PATH" }
        .bufferedReader().use { it.readText() }
}
