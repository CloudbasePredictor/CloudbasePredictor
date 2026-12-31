package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.forecast.withoutPastDays
import com.cloudbasepredictor.data.remote.HourlyForecastData

/** Keeps one forecast window and one day's charts. Use on the owning screen's UI thread. */
class ForecastChartCache {
    private var window: ForecastWindow? = null
    private var charts: ForecastDayCharts? = null

    fun currentDays(data: HourlyForecastData, nowMillis: Long): HourlyForecastData {
        val today = data.localDateAt(nowMillis)
        val last = window
        if (last != null && last.source === data && last.today == today) return last.visibleDays
        return data.withoutPastDays(nowMillis).also { window = ForecastWindow(data, today, it) }
    }

    internal fun chartsFor(data: HourlyForecastData, dayIndex: Int): ForecastDayCharts {
        val last = charts
        if (last != null && last.data === data && last.dayIndex == dayIndex) return last
        return ForecastDayCharts(data, dayIndex).also { charts = it }
    }

    private class ForecastWindow(
        val source: HourlyForecastData,
        val today: String,
        val visibleDays: HourlyForecastData,
    )
}

internal class ForecastDayCharts(val data: HourlyForecastData, val dayIndex: Int) {
    val thermic by lazy(LazyThreadSafetyMode.NONE) { buildThermicChartFromData(data, dayIndex) }
    val cloud by lazy(LazyThreadSafetyMode.NONE) { buildCloudChartFromData(data, dayIndex) }
    private var stuve: Pair<Int, StuveForecastChartUiModel>? = null
    private var wind: Pair<Float, WindForecastChartUiModel>? = null

    fun stuve(hour: Int): StuveForecastChartUiModel =
        stuve?.takeIf { it.first == hour }?.second
            ?: buildStuveChartFromData(data, dayIndex, hour).also { stuve = hour to it }

    fun wind(visibleTopAltitudeKm: Float): WindForecastChartUiModel =
        wind?.takeIf { it.first == visibleTopAltitudeKm }?.second
            ?: buildWindChartFromData(data, dayIndex, visibleTopAltitudeKm).also { wind = visibleTopAltitudeKm to it }
}
