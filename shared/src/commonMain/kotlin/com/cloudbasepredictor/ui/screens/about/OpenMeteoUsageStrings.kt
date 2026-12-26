package com.cloudbasepredictor.ui.screens.about

/** The texts of [OpenMeteoUsageLines]. Each `%s` stands for a value, in the order named. */
data class OpenMeteoUsageStrings(
    /** The calls, the stop of the app. */
    val dayCalls: String,
    /** The time, the limit; also the next two. */
    val stoppedMinute: String,
    val stoppedHour: String,
    val stoppedDay: String,
    /** The time. */
    val stoppedBusyAddress: String,
    /** The time. */
    val refused: String,
)
