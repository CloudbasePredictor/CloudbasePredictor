package com.cloudbasepredictor.ui.preview

import com.cloudbasepredictor.data.remote.OpenMeteoStop
import com.cloudbasepredictor.data.remote.OpenMeteoStopReason
import com.cloudbasepredictor.data.remote.OpenMeteoUsage
import com.cloudbasepredictor.ui.screens.about.OpenMeteoUsageStrings

/** The app stopped a tap at the limit of a minute; the service refused a request the day before. */
object OpenMeteoUsagePreviewData {
    val usage = OpenMeteoUsage(
        dayCalls = 120,
        dayStop = 5_000,
        lastStop = OpenMeteoStop(1_783_756_800_000, OpenMeteoStopReason.MINUTE, limit = 300),
        refusedAtMillis = 1_783_670_400_000,
    )
    internal const val TIME = "11.07.2026 10:00AM"
    internal val strings = OpenMeteoUsageStrings(
        dayCalls = "Requests in the last 24 hours: %s of %s",
        stoppedMinute = "Last request stopped by the app: %s (limit: %s per minute)",
        stoppedHour = "Last request stopped by the app: %s (limit: %s per hour)",
        stoppedDay = "Last request stopped by the app: %s (limit: %s per day)",
        stoppedBusyAddress = "Last request stopped by the app: %s (many requests from your network)",
        refused = "Last request refused by Open-Meteo: %s (too many requests)",
    )
}
