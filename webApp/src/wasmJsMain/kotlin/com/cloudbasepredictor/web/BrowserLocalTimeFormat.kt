@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
// Detekt cannot see parameters referenced from Kotlin/Wasm js(...) bodies.
@file:Suppress("UnusedParameter")

package com.cloudbasepredictor.web

import com.cloudbasepredictor.ui.places.LocalTimeFormat

/** The days and times of the Recent sheet in the time zone of the browser and the language of the app. */
internal class BrowserLocalTimeFormat(private val languageTag: String) : LocalTimeFormat {
    override fun localDay(epochMillis: Long): Long = localDayNumber(epochMillis.toDouble()).toLong()

    override fun timeOfDay(epochMillis: Long): String = formatTime(epochMillis.toDouble(), languageTag)

    override fun weekday(epochMillis: Long): String = formatWeekday(epochMillis.toDouble(), languageTag)

    override fun date(epochMillis: Long): String = formatShortDate(epochMillis.toDouble(), languageTag)
}

private fun localDayNumber(millis: Double): Double = js(
    "Math.floor((millis - new Date(millis).getTimezoneOffset() * 60000) / 86400000)",
)

/** AM and PM only where both the language of the app and the region of the browser use them. */
private fun formatTime(millis: Double, tag: String): String = js(
    """
    (function() {
      var options = { hour: '2-digit', minute: '2-digit' };
      if (!new Intl.DateTimeFormat(undefined, { hour: 'numeric' }).resolvedOptions().hour12) options.hourCycle = 'h23';
      return new Date(millis).toLocaleTimeString(tag, options);
    })()
    """,
)

private fun formatWeekday(millis: Double, tag: String): String = js(
    "new Date(millis).toLocaleDateString(tag, { weekday: 'short' })",
)

private fun formatShortDate(millis: Double, tag: String): String = js(
    "new Date(millis).toLocaleDateString(tag, { day: 'numeric', month: 'short' })",
)
