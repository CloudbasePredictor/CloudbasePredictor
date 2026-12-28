package com.cloudbasepredictor.ui.text

import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.WeatherCondition
import com.cloudbasepredictor.ui.screens.forecast.ForecastDate
import com.cloudbasepredictor.ui.screens.forecast.ForecastTexts

/** The forecast day and summary texts from the Android string resources, read anew on every call. */
class AndroidForecastTexts(private val resources: AppStringResources) : ForecastTexts {
    override val today: String get() = resources.getString(R.string.forecast_summary_today)

    override fun weekday(date: ForecastDate): String = resources.formatWeekday(date)

    override fun dayMonth(date: ForecastDate): String = resources.formatDayMonth(date)

    override fun weather(condition: WeatherCondition): String = resources.getString(
        when (condition) {
            WeatherCondition.CLEAR_SKY -> R.string.weather_clear_sky
            WeatherCondition.PARTLY_CLOUDY -> R.string.weather_partly_cloudy
            WeatherCondition.OVERCAST -> R.string.weather_overcast
            WeatherCondition.FOG -> R.string.weather_fog
            WeatherCondition.DRIZZLE -> R.string.weather_drizzle
            WeatherCondition.RAIN -> R.string.weather_rain
            WeatherCondition.SNOW -> R.string.weather_snow
            WeatherCondition.RAIN_SHOWERS -> R.string.weather_rain_showers
            WeatherCondition.SNOW_SHOWERS -> R.string.weather_snow_showers
            WeatherCondition.THUNDERSTORM -> R.string.weather_thunderstorm
            WeatherCondition.UNKNOWN -> R.string.weather_unknown
        },
    )

    override fun celsius(value: String): String =
        resources.getString(R.string.forecast_summary_temperature_celsius, value)

    override fun pending(mode: ForecastMode, place: String): String = resources.getString(
        when (mode) {
            ForecastMode.THERMIC -> R.string.forecast_summary_pending_thermic
            ForecastMode.STUVE -> R.string.forecast_summary_pending_stuve
            ForecastMode.WIND -> R.string.forecast_summary_pending_wind
            ForecastMode.CLOUD -> R.string.forecast_summary_pending_cloud
        },
        place,
    )

    override fun summary(
        mode: ForecastMode,
        day: String,
        place: String,
        weather: String,
        high: String,
        low: String,
    ): String = when (mode) {
        ForecastMode.THERMIC -> resources.getString(R.string.forecast_summary_thermic, day, place, weather, high, low)
        ForecastMode.STUVE -> resources.getString(R.string.forecast_summary_stuve, day, place, weather)
        ForecastMode.WIND -> resources.getString(R.string.forecast_summary_wind, day, place, weather)
        ForecastMode.CLOUD -> resources.getString(R.string.forecast_summary_cloud, day, place, weather)
    }
}
