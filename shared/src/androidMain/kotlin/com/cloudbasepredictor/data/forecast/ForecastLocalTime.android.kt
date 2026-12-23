package com.cloudbasepredictor.data.forecast

import java.util.TimeZone

internal actual fun utcOffsetSecondsAt(timeZoneId: String, epochMillis: Long): Int? {
    val zone = TimeZone.getTimeZone(timeZoneId)
    // Java answers GMT for a zone it does not know.
    if (zone.id != timeZoneId && !timeZoneId.equals("UTC", ignoreCase = true)) return null
    return zone.getOffset(epochMillis) / MILLIS_PER_SECOND
}

private const val MILLIS_PER_SECOND = 1_000
