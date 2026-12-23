package com.cloudbasepredictor.web.i18n

/** One message per type of forecast load error, with the same wording as the Android app. */
data class WebForecastErrorStrings(
    val offline: String,
    val timeout: String,
    val rateLimited: String,
    val server: String,
    val modelUnavailable: String,
    val invalidData: String,
)
