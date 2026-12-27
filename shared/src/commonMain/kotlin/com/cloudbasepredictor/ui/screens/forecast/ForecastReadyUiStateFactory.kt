@file:Suppress(
    "LongParameterList",
    "MagicNumber",
    "MatchingDeclarationName",
    "MaxLineLength",
    "ReturnCount",
)

package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.forecast.validatedSelection
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.remote.HourlyForecastData
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace

/** All platform-neutral inputs needed to prepare the shared forecast renderer. */
data class ForecastRenderInput(
    val hourlyData: HourlyForecastData,
    val place: SavedPlace,
    val requestedModel: ForecastModel,
    val resolvedModel: ForecastModel? = requestedModel,
    val selectedForecastMode: ForecastMode = ForecastMode.THERMIC,
    val selectedDayIndex: Int = 0,
    val stuveHour: Int = 12,
    val chartViewport: ForecastChartViewport = ForecastChartViewport(),
    val unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    val displayUnits: DisplayUnits = unitPreset.resolveDisplayUnits(),
    val fetchedAtMillis: Long,
    val modelRun: ModelRun? = null,
    val favoritePlaces: List<SavedPlace> = emptyList(),
    val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
    /** Date (yyyy-MM-dd) at the forecast location now; only this day is called "Today". */
    val today: String? = null,
    val isStale: Boolean = false,
    val refreshError: ForecastLoadError? = null,
    /** Optional shell-provided labels; defaults to labels derived from hourly daily data. */
    val dayChips: List<ForecastDayChipUiModel>? = null,
    /** Optional localized shell summary; defaults to a deterministic English summary. */
    val forecastText: String? = null,
    /** Foehn at the place; null outside the region or with the setting off. */
    val foehn: FoehnState? = null,
)

/** Builds a validated ready-state, or throws [IncompleteForecastDataException]. */
fun buildForecastReadyUiState(input: ForecastRenderInput): ForecastReadyUiState =
    buildForecastReadyUiStateOrNull(input) ?: throw IncompleteForecastDataException()

/**
 * Builds all four charts only when the selected daily date has their required hourly inputs.
 *
 * Shells may supply localized labels, including progressive day chips whose data has not loaded
 * yet. Selecting such a day returns null; hourly data from another date is never substituted.
 */
fun buildForecastReadyUiStateOrNull(input: ForecastRenderInput): ForecastReadyUiState? {
    val resolvedDayChips = input.dayChips
        ?: buildForecastDayChips(input.hourlyData.dailyForecasts, input.today, EnglishForecastTexts)
    if (resolvedDayChips.isEmpty()) return null
    val safeDayIndex = input.selectedDayIndex.coerceIn(0, resolvedDayChips.lastIndex)
    val selection = input.hourlyData.validatedSelection(safeDayIndex, input.stuveHour) ?: return null
    val foehn = buildForecastFoehn(input.foehn, resolvedDayChips, safeDayIndex)

    return ForecastReadyUiState(
        selectedPlace = input.place,
        selectedForecastMode = input.selectedForecastMode,
        selectedDayIndex = safeDayIndex,
        chartViewport = input.chartViewport,
        thermicChart = buildThermicChartFromData(input.hourlyData, dayIndex = selection.hourlyDayIndex),
        stuveChart = buildStuveChartFromData(
            hourlyData = input.hourlyData,
            dayIndex = selection.hourlyDayIndex,
            hour = selection.stuveHour,
        ),
        windChart = buildWindChartFromData(
            hourlyData = input.hourlyData,
            dayIndex = selection.hourlyDayIndex,
            maxAltitudeKm = input.chartViewport.visibleTopAltitudeKm,
        ),
        cloudChart = buildCloudChartFromData(input.hourlyData, dayIndex = selection.hourlyDayIndex),
        dayChips = foehn?.dayChips ?: resolvedDayChips,
        forecastText = input.forecastText ?: buildForecastSummary(
            texts = EnglishForecastTexts,
            mode = input.selectedForecastMode,
            place = input.place,
            days = input.hourlyData.dailyForecasts,
            selectedDayIndex = safeDayIndex,
            today = input.today,
        ),
        selectedModel = input.requestedModel,
        resolvedModel = input.resolvedModel,
        forecastUpdatedAtMillis = input.fetchedAtMillis,
        modelRun = input.modelRun,
        elevationKm = (input.hourlyData.elevation ?: 0.0).toFloat() / METERS_PER_KILOMETER,
        favoritePlaces = input.favoritePlaces,
        mapLayer = input.mapLayer,
        unitPreset = input.unitPreset,
        displayUnits = input.displayUnits,
        isStale = input.isStale,
        refreshError = input.refreshError,
        foehn = foehn?.foehn,
        isTerrainMissing = input.hourlyData.isTerrainMissing,
    )
}

private const val METERS_PER_KILOMETER = 1000f
