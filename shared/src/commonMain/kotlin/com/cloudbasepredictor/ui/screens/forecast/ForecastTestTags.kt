package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.ui.semantics.SemanticsPropertyKey
import com.cloudbasepredictor.model.ForecastModel

/**
 * Semantics key carrying the active parcel dry-adiabat potential temperature (K) when the chart
 * has an active cursor or heating-handle interaction. Used by instrumented tests to verify that
 * tap X position and bottom-handle drag produce distinct parcel guides.
 */
val StuveActiveThetaKKey = SemanticsPropertyKey<Float>("StuveActiveThetaK")

/** Requested model of the forecast that the thermic chart shows. */
val ChartRequestedModelKey = SemanticsPropertyKey<ForecastModel>("ChartRequestedModel")

object ForecastTestTags {
    const val THERMIC_MODE_TAB = "forecast_mode_tab_thermic"
    const val STUVE_MODE_TAB = "forecast_mode_tab_stuve"
    const val WIND_MODE_TAB = "forecast_mode_tab_wind"
    const val CLOUD_MODE_TAB = "forecast_mode_tab_cloud"

    const val THERMIC_VIEW = "forecast_view_thermic"
    const val THERMIC_RENDERER_DESCRIPTION = "Thermic forecast chart renderer"
    const val THERMIC_CURSOR_PANEL = "forecast_thermic_cursor_panel"
    const val STUVE_VIEW = "forecast_view_stuve"
    const val STUVE_RENDERER_DESCRIPTION = "Stüve forecast chart renderer"
    const val WIND_VIEW = "forecast_view_wind"
    const val WIND_RENDERER_DESCRIPTION = "Wind forecast chart renderer"
    const val CLOUD_VIEW = "forecast_view_cloud"
    const val CLOUD_RENDERER_DESCRIPTION = "Cloud forecast chart renderer"
    const val STUVE_CHART_CANVAS = "forecast_stuve_chart_canvas"
    const val STUVE_TIME_SLIDER = "forecast_stuve_time_slider"
    const val STUVE_SELECTED_HOUR = "forecast_stuve_selected_hour"
    const val WIND_TIME_AXIS = "forecast_wind_time_axis"
    const val WIND_CHART_CANVAS = "forecast_wind_chart_canvas"

    const val HELP_BUTTON = "forecast_help_button"

    /** The help in the model list, where the header has no room for [HELP_BUTTON]. */
    const val MODEL_LIST_HELP = "forecast_model_list_help"

    const val MODEL_SELECTOR_BUTTON = "forecast_model_selector_button"
    /** Both names on the model button when another model answered than the chosen one. */
    const val MODEL_NAMES = "forecast_model_names"
    const val FORECAST_CAPTION = "forecast_caption"
    const val FORECAST_CAPTION_LINK = "forecast_caption_link"
    const val MODEL_OPTION_PREFIX = "forecast_model_option_"

    const val FORECAST_CHART_AREA = "forecast_chart_area"
    const val FORECAST_ERROR_MESSAGE = "forecast_error_message"
    const val MAP_PANEL = "forecast_map_panel"
    const val MAP_PANEL_SURFACE = "forecast_map_panel_surface"
    const val CLOSE_BUTTON = "forecast_close_button"
    const val DAY_BUTTON = "forecast_day_button"
    const val DAY_CHIP_PREFIX = "forecast_day_chip_"
    const val PLACE_NAME_BUTTON = "forecast_place_name_button"
    const val PLACES_LIST = "forecast_places_list"
    const val PLACES_CELL_PREFIX = "forecast_places_cell_"
    const val PLACES_LOAD_PREFIX = "forecast_places_load_"
    const val PLACES_ACTIONS_PREFIX = "forecast_places_actions_"
    const val PLACES_SHARE_ALL = "forecast_places_share_all"
    const val PLACES_SORT_BY_DISTANCE = "forecast_places_sort_by_distance"
    const val PLACE_NAME_LIST_HINT = "forecast_place_name_list_hint"
    const val PLACE_ACTIONS_DIALOG = "forecast_place_actions_dialog"
    const val CLOUD_SCROLL = "forecast_cloud_scroll"
    const val CLOUD_SUNSHINE_ROW = "forecast_cloud_sunshine"
    const val CLOUD_RADIATION_ROW = "forecast_cloud_radiation"
    const val CLOUD_RAIN_ROW = "forecast_cloud_rain"
    const val CLOUD_LAYERS_ROW = "forecast_cloud_layers"
    const val CLOUD_TIME_AXIS_ROW = "forecast_cloud_time_axis"
    const val TERRAIN_MARK = "forecast_terrain_mark"
    const val FOEHN_STRIP = "forecast_foehn_strip"
    const val FOEHN_DAY_MARK_PREFIX = "forecast_foehn_day_mark_"
    const val FOEHN_SHEET = "forecast_foehn_sheet"
    const val FOEHN_PROBABILITY = "forecast_foehn_probability"
}
