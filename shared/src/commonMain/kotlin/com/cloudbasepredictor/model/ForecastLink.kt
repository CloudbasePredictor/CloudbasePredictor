package com.cloudbasepredictor.model

/**
 * A forecast that a link opens in the web app. [date] (yyyy-MM-dd) names the day. Without it, as in links
 * of earlier versions, [dayIndex] counts from the first day that is not over at [location] when the link
 * is opened. Without an [hour] the Stüve chart opens at the one last chosen for the place, else at [DEFAULT_HOUR].
 */
data class ForecastLink(
    val location: PlaceLocation,
    val model: ForecastModel = ForecastModel.ICON_SEAMLESS,
    val mode: ForecastMode = ForecastMode.THERMIC,
    val dayIndex: Int = 0,
    val hour: Int? = null,
    val date: String? = null,
) {
    /** The link into the published web app. */
    fun toUrl(): String = "$WEB_APP_URL#/$SLUG?${toQuery()}"

    fun toQuery(): String {
        val parameters = buildList {
            add("lat" to location.latitude.toString())
            add("lon" to location.longitude.toString())
            location.name?.takeIf(String::isNotBlank)?.let { add("name" to it) }
            add("model" to model.apiName)
            add("view" to mode.name.lowercase())
            add(date?.let { "date" to it } ?: ("day" to dayIndex.coerceIn(DAY_INDICES).toString()))
            hour?.let { add("hour" to it.coerceIn(HOURS).toString()) }
        }
        return parameters.joinToString("&") { (key, value) -> "$key=${percentEncode(value)}" }
    }

    companion object {
        const val SLUG = "forecast"
        const val DEFAULT_HOUR = 12
        val DAY_INDICES = 0..13
        val HOURS = 6..22
    }
}

/** The published web app. */
internal const val WEB_APP_URL = "https://cloudbasepredictor.github.io/CloudbasePredictor/"

private fun percentEncode(value: String): String = buildString {
    value.encodeToByteArray().forEach { byte ->
        val unsigned = byte.toInt() and BYTE_MASK
        val char = unsigned.toChar()
        if (char in UNRESERVED) {
            append(char)
        } else {
            append('%')
            append(unsigned.toString(HEX_RADIX).uppercase().padStart(2, '0'))
        }
    }
}

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~"
private const val HEX_RADIX = 16
private const val BYTE_MASK = 0xFF
