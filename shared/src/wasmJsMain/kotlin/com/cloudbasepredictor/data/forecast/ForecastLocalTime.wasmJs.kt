@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.data.forecast

internal actual fun utcOffsetSecondsAt(timeZoneId: String, epochMillis: Long): Int? =
    browserUtcOffsetSeconds(timeZoneId, epochMillis.toDouble()).takeUnless(Double::isNaN)?.toInt()

/** Reads the local clock of the zone from Intl and subtracts UTC; NaN when the browser rejects the zone. */
private fun browserUtcOffsetSeconds(timeZoneId: String, epochMillis: Double): Double = js(
    """{
        try {
            const parts = {};
            new Intl.DateTimeFormat("en-US", {
                timeZone: timeZoneId, hourCycle: "h23", year: "numeric", month: "numeric", day: "numeric",
                hour: "numeric", minute: "numeric", second: "numeric"
            }).formatToParts(new Date(epochMillis)).forEach((part) => { parts[part.type] = Number(part.value); });
            const local = Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute, parts.second);
            return Math.round((local - Math.floor(epochMillis / 1000) * 1000) / 1000);
        } catch (error) {
            return NaN;
        }
    }""",
)
