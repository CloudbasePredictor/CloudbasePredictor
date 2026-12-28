package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ModelRun
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace

data class ForecastDayChipUiModel(
    val title: String,
    val subtitle: String,
    /** The calendar date (yyyy-MM-dd). */
    val date: String,
    /** The foehn mark of the day, see [foehnDayMark]; null without one. */
    val foehnMark: FoehnSignal? = null,
    /** On how many of 10 such days foehn came to the valley, beside a mark of a level; null without a number. */
    val foehnTenths: Int? = null,
)

/**
 * Platform-neutral screen state consumed by the shared forecast renderer.
 *
 * Loading and error states intentionally do not carry chart data. Chart models are created only
 * for [ForecastReadyUiState], after the forecast snapshot contains hourly data for the selected
 * place and model.
 */
sealed interface ForecastUiState {
    /** Currently selected place, or null while the app has no forecast location. */
    val selectedPlace: SavedPlace?

    /** Active forecast visualisation mode (thermic / stuve / wind / cloud). */
    val selectedForecastMode: ForecastMode

    /** Zero-based index of the selected forecast day (0 = first day that is not over). */
    val selectedDayIndex: Int

    /** The calendar date (yyyy-MM-dd) of the selected day, or null while it is not known. */
    val selectedDate: String?

    /** Weather model requested by the user. */
    val selectedModel: ForecastModel

    /** Model actually used after fallback (may differ from [selectedModel]). */
    val resolvedModel: ForecastModel?

    /** Favorite places to show on the forecast map panel. */
    val favoritePlaces: List<SavedPlace>

    /** Selected map base layer shared with the main map screen. */
    val mapLayer: MapLayerPreference

    /** Unit preset selected in Settings. */
    val unitPreset: UnitPreset

    /** Resolved display units for the active preset. */
    val displayUnits: DisplayUnits
}

data class ForecastLoadingUiState(
    override val selectedPlace: SavedPlace? = null,
    override val selectedForecastMode: ForecastMode = ForecastMode.THERMIC,
    override val selectedDayIndex: Int = 0,
    override val selectedDate: String? = null,
    override val selectedModel: ForecastModel = ForecastModel.ICON_SEAMLESS,
    override val resolvedModel: ForecastModel? = null,
    override val favoritePlaces: List<SavedPlace> = emptyList(),
    override val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
    override val unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    override val displayUnits: DisplayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
) : ForecastUiState

data class ForecastNoPlaceUiState(
    override val selectedPlace: SavedPlace? = null,
    override val selectedForecastMode: ForecastMode = ForecastMode.THERMIC,
    override val selectedDayIndex: Int = 0,
    override val selectedModel: ForecastModel = ForecastModel.ICON_SEAMLESS,
    override val resolvedModel: ForecastModel? = null,
    override val favoritePlaces: List<SavedPlace> = emptyList(),
    override val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
    override val unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    override val displayUnits: DisplayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
) : ForecastUiState {
    override val selectedDate: String? get() = null
}

data class ForecastErrorUiState(
    val error: ForecastLoadError,
    override val selectedPlace: SavedPlace? = null,
    override val selectedForecastMode: ForecastMode = ForecastMode.THERMIC,
    override val selectedDayIndex: Int = 0,
    override val selectedDate: String? = null,
    override val selectedModel: ForecastModel = ForecastModel.ICON_SEAMLESS,
    override val resolvedModel: ForecastModel? = null,
    override val favoritePlaces: List<SavedPlace> = emptyList(),
    override val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
    override val unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    override val displayUnits: DisplayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
) : ForecastUiState

data class ForecastReadyUiState(
    override val selectedPlace: SavedPlace? = null,
    override val selectedForecastMode: ForecastMode = ForecastMode.THERMIC,
    override val selectedDayIndex: Int = 0,
    /** Visible altitude range controlled by pinch-to-zoom. */
    val chartViewport: ForecastChartViewport = ForecastChartViewport(),
    /** Thermic updraft strength chart data. */
    val thermicChart: ThermicForecastChartUiModel,
    /** Stueve thermodynamic diagram data for the selected hour. */
    val stuveChart: StuveForecastChartUiModel,
    /** Wind speed and direction chart data. */
    val windChart: WindForecastChartUiModel,
    /** Cloud coverage and precipitation chart data. */
    val cloudChart: CloudForecastChartUiModel,
    /** Day chips for the date picker (title and subtitle). */
    val dayChips: List<ForecastDayChipUiModel>,
    /** Summary text shown at the bottom of the chart. */
    val forecastText: String,
    /** True while fresher data is requested without hiding the currently rendered forecast. */
    val isRefreshing: Boolean = false,
    override val selectedModel: ForecastModel = ForecastModel.ICON_SEAMLESS,
    override val resolvedModel: ForecastModel? = null,
    /** Timestamp (UTC millis) when the forecast data was last updated from the server. */
    val forecastUpdatedAtMillis: Long? = null,
    /** The model run of the shown data, or null when it is not known. */
    val modelRun: ModelRun? = null,
    /** Terrain elevation in km ASL for the selected place. */
    val elevationKm: Float = 0f,
    override val favoritePlaces: List<SavedPlace> = emptyList(),
    override val mapLayer: MapLayerPreference = MapLayerPreference.OPENFREEMAP,
    override val unitPreset: UnitPreset = UnitPreset.METRIC_KMH,
    override val displayUnits: DisplayUnits = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
    /** Requested model of the snapshot supplying the chart data. */
    val chartRequestedModel: ForecastModel? = null,
    /** True when a newer forecast is due; the shown one is the last that could be downloaded. */
    val isStale: Boolean = false,
    /** Why the last refresh of the shown forecast failed, or null when it did not. */
    val refreshError: ForecastLoadError? = null,
    /** Age of the forecast now, or null while the shell does not show one. */
    val age: ForecastAge? = null,
    /** Foehn at the place, or null where and while none is shown. */
    val foehn: ForecastFoehnUiModel? = null,
    /** True while the terrain heights around the place are missing after a failed download. */
    val isTerrainMissing: Boolean = false,
) : ForecastUiState {
    override val selectedDate: String? get() = dayChips.getOrNull(selectedDayIndex)?.date

    /** True when the user must not take the forecast for the latest one. */
    val isOutdated: Boolean get() = isStale || refreshError != null

    /** True when the thermic chart shows thermals calculated without the surrounding terrain. */
    val lacksTerrainInThermals: Boolean get() = isTerrainMissing && !thermicChart.isDataMissing
}
