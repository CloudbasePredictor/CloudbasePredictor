package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.firstShownDateAt
import com.cloudbasepredictor.data.forecast.isoDateAfter
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.forecast.isOutdatedFor
import com.cloudbasepredictor.data.forecast.selectedDayIndex
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.DailyForecast
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.ForecastSnapshot
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.forecastHorizonDays

internal data class ForecastChartContext(
    val selectedForecastMode: ForecastMode,
    /** The selected calendar date (yyyy-MM-dd), or null for today. */
    val selectedDate: String?,
    val chartViewport: ForecastChartViewport,
    val stuveHour: Int = 12,
)

internal data class ForecastUiInputs(
    val place: SavedPlace?,
    val snapshot: ForecastSnapshot?,
    val chartContext: ForecastChartContext,
    val isLoading: Boolean,
    val error: ForecastLoadError?,
    val nowMillis: Long,
    /** The first day shown, or that of the last forecast known while another one is loading. */
    val firstDate: String? = snapshot?.hourlyData?.firstShownDateAt(nowMillis),
    val chartRequestedModel: ForecastModel? = null,
    /** Foehn at the place; null outside the region or with the setting off. */
    val foehn: FoehnState? = null,
) {
    val selectedDayIndex: Int
        get() = firstDate?.let { selectedDayIndex(chartContext.selectedDate, it) } ?: 0
    val selectedDate: String?
        get() = firstDate?.let { isoDateAfter(it, selectedDayIndex) }
}

internal data class MapAndUnitPreferences(
    val mapLayer: MapLayerPreference,
    val unitPreset: UnitPreset,
    val displayUnits: DisplayUnits,
)

/**
 * State reduction for the forecast screen. Extracted from the [ForecastViewModel.uiState]
 * `combine` so the branching (no-place, stale-cache preservation, loading, incomplete data,
 * day-index coercion and the ready happy path) is unit-testable without constructing the view
 * model or touching Android/coroutine machinery. Mirrors the map module's `shouldRequestLaunchSites`.
 *
 * Days that are over at the forecast location are dropped here, so index 0 is the first day that
 * can still be flown. [buildDayChip] and [buildSummary] resolve the localized texts; callers pass
 * resource-backed implementations in production and plain lambdas in tests.
 */
@Suppress("LongParameterList")
internal fun reduceForecastUiState(
    inputs: ForecastUiInputs,
    selectedModel: ForecastModel,
    favoritePlaces: List<SavedPlace>,
    preferences: MapAndUnitPreferences,
    chartCache: ForecastChartCache = ForecastChartCache(),
    buildDayChip: (date: String, isToday: Boolean) -> ForecastDayChipUiModel,
    buildSummary: (
        mode: ForecastMode,
        place: SavedPlace,
        days: List<DailyForecast>,
        dayIndex: Int,
        today: String,
    ) -> String,
): ForecastUiState {
    val chartContext = inputs.chartContext
    val place = inputs.place
        ?: return ForecastNoPlaceUiState(
            selectedForecastMode = chartContext.selectedForecastMode,
            selectedDayIndex = inputs.selectedDayIndex,
            selectedModel = selectedModel,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
        )

    return reduceReadyState(
        inputs, place, selectedModel, favoritePlaces, preferences, chartCache, buildDayChip, buildSummary,
    )
        ?: reduceStateWithoutForecast(inputs, place, selectedModel, favoritePlaces, preferences)
}

/** The state with charts, or null when there is nothing to draw for the selected day. */
@Suppress("LongParameterList")
private fun reduceReadyState(
    inputs: ForecastUiInputs,
    place: SavedPlace,
    selectedModel: ForecastModel,
    favoritePlaces: List<SavedPlace>,
    preferences: MapAndUnitPreferences,
    chartCache: ForecastChartCache,
    buildDayChip: (date: String, isToday: Boolean) -> ForecastDayChipUiModel,
    buildSummary: (ForecastMode, SavedPlace, List<DailyForecast>, Int, String) -> String,
): ForecastReadyUiState? {
    val chartContext = inputs.chartContext
    val snapshot = inputs.snapshot
    val hourlyData = snapshot?.hourlyData?.let { chartCache.currentDays(it, inputs.nowMillis) }
        ?.takeIf { it.dailyForecasts.isNotEmpty() }
        ?: return null
    val days = hourlyData.dailyForecasts
    val today = hourlyData.localDateAt(inputs.nowMillis)
    // The days follow the model that answered, see [forecastHorizonDays].
    val dayChips = days.take((snapshot.resolvedModel ?: selectedModel).forecastHorizonDays)
        .map { day -> buildDayChip(day.date, day.date == today) }
    val dayIndex = inputs.selectedDayIndex.coerceIn(dayChips.indices)
    return buildForecastReadyUiStateOrNull(
        ForecastRenderInput(
            hourlyData = hourlyData,
            place = place,
            requestedModel = selectedModel,
            resolvedModel = snapshot.resolvedModel,
            selectedForecastMode = chartContext.selectedForecastMode,
            selectedDayIndex = dayIndex,
            stuveHour = chartContext.stuveHour,
            chartViewport = chartContext.chartViewport,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
            fetchedAtMillis = snapshot.updatedAtUtcMillis,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            modelRun = snapshot.modelRun,
            isStale = snapshot.isOutdatedFor(inputs.chartRequestedModel ?: selectedModel, dayIndex, inputs.nowMillis),
            refreshError = inputs.error,
            dayChips = dayChips,
            forecastText = buildSummary(chartContext.selectedForecastMode, place, days, dayIndex, today),
            foehn = inputs.foehn,
        ),
        chartCache,
    )?.copy(
        isRefreshing = inputs.isLoading,
        chartRequestedModel = inputs.chartRequestedModel,
    )
}

/** The selected day is on its way, or loading it failed, or its data has a gap. */
private fun reduceStateWithoutForecast(
    inputs: ForecastUiInputs,
    place: SavedPlace,
    selectedModel: ForecastModel,
    favoritePlaces: List<SavedPlace>,
    preferences: MapAndUnitPreferences,
): ForecastUiState {
    val dayIndex = inputs.selectedDayIndex
    return if (inputs.isLoading || (inputs.snapshot == null && inputs.error == null)) {
        ForecastLoadingUiState(
            selectedPlace = place,
            selectedForecastMode = inputs.chartContext.selectedForecastMode,
            selectedDayIndex = dayIndex,
            selectedDate = inputs.selectedDate,
            selectedModel = selectedModel,
            resolvedModel = inputs.snapshot?.resolvedModel,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
        )
    } else {
        ForecastErrorUiState(
            error = inputs.error ?: ForecastLoadError.InvalidData,
            selectedPlace = place,
            selectedForecastMode = inputs.chartContext.selectedForecastMode,
            selectedDayIndex = dayIndex,
            selectedDate = inputs.selectedDate,
            selectedModel = selectedModel,
            resolvedModel = inputs.snapshot?.resolvedModel,
            favoritePlaces = favoritePlaces,
            mapLayer = preferences.mapLayer,
            unitPreset = preferences.unitPreset,
            displayUnits = preferences.displayUnits,
        )
    }
}
