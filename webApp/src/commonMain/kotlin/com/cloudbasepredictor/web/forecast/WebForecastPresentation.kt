@file:Suppress("LongParameterList")

package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.forecast.isForecastTooOld
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartCache
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartViewport
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastRenderInput
import com.cloudbasepredictor.ui.screens.forecast.buildForecastDayChips
import com.cloudbasepredictor.ui.screens.forecast.buildForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.buildForecastSummary
import com.cloudbasepredictor.web.i18n.WebForecastStrings

data class WebForecastPresentationInput(
    val location: PlaceLocation,
    val requestedModel: ForecastModel,
    val result: WebForecastResult,
    val mode: ForecastMode,
    val dayIndex: Int,
    val hour: Int,
    val visibleTopAltitudeKm: Float,
    val unitPreset: UnitPreset,
    val mapLayer: MapLayerPreference,
    val favoritePlaces: List<SavedPlace>,
    val forecastStrings: WebForecastStrings,
    val nowMillis: Long,
    val refreshError: ForecastLoadError? = null,
    val foehn: FoehnState? = null,
)

/** Throws [IncompleteForecastDataException] when the forecast has a gap or is too old to be shown. */
fun buildWebForecastReadyState(
    input: WebForecastPresentationInput,
    chartCache: ForecastChartCache = ForecastChartCache(),
): ForecastReadyUiState {
    if (isForecastTooOld(input.result.fetchedAtMillis, input.nowMillis)) throw IncompleteForecastDataException()
    val place = input.location.resolveWebForecastPlace(input.favoritePlaces)
    val hourlyData = chartCache.currentDays(input.result.hourlyData, input.nowMillis)
    val today = hourlyData.localDateAt(input.nowMillis)
    val days = hourlyData.dailyForecasts
    val dayChips = buildForecastDayChips(days, today, input.forecastStrings)
    val safeDayIndex = input.dayIndex.coerceIn(0, dayChips.lastIndex.coerceAtLeast(0))

    return buildForecastReadyUiState(
        ForecastRenderInput(
            hourlyData = hourlyData,
            place = place,
            requestedModel = input.requestedModel,
            resolvedModel = input.result.resolvedModel,
            selectedForecastMode = input.mode,
            selectedDayIndex = safeDayIndex,
            stuveHour = input.hour,
            chartViewport = ForecastChartViewport(
                visibleTopAltitudeKm = input.visibleTopAltitudeKm,
            ),
            unitPreset = input.unitPreset,
            fetchedAtMillis = input.result.fetchedAtMillis,
            favoritePlaces = input.favoritePlaces,
            mapLayer = input.mapLayer,
            dayChips = dayChips,
            forecastText = buildForecastSummary(
                texts = input.forecastStrings,
                mode = input.mode,
                place = place,
                days = days,
                selectedDayIndex = safeDayIndex,
                today = today,
            ),
            modelRun = input.result.modelRun,
            isStale = input.result.isOutdatedFor(safeDayIndex, input.nowMillis),
            refreshError = input.refreshError,
            foehn = input.foehn,
        ),
        chartCache,
    )
}
