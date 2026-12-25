package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.WeatherCode
import com.cloudbasepredictor.model.WeatherCondition

/** Deterministic English texts for shared previews, tests and callers without a catalog. */
object EnglishForecastTexts : ForecastTexts {
    override val today = "Today"

    override fun weekday(date: ForecastDate) = WEEKDAY_LABELS[date.dayOfWeek]

    override fun dayMonth(date: ForecastDate) = "${date.day} ${MONTH_LABELS[date.month - 1]}"

    override fun weather(condition: WeatherCondition) = WeatherCode.present(condition).label

    override fun celsius(value: String) = "$value°C"

    override fun pending(mode: ForecastMode, place: String) = when (mode) {
        ForecastMode.THERMIC -> "Forecast content for $place will appear here."
        ForecastMode.STUVE -> "Stuve forecast content for $place will appear here."
        ForecastMode.WIND -> "Wind forecast content for $place will appear here."
        ForecastMode.CLOUD -> "Cloud forecast content for $place will appear here."
    }

    override fun summary(mode: ForecastMode, day: String, place: String, weather: String, high: String, low: String) =
        "$day in $place. $weather. " + when (mode) {
            ForecastMode.THERMIC -> "High $high, low $low. Thermic profile is ready for the selected altitude range."
            ForecastMode.STUVE -> "Stuve diagram is ready for the selected hour."
            ForecastMode.WIND -> "Wind profile is ready for the selected altitude range."
            ForecastMode.CLOUD -> "Cloud layers, radiation, sunshine, and precipitation are ready."
        }
}

private val WEEKDAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
private val MONTH_LABELS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
