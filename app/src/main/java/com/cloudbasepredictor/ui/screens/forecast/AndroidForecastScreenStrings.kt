package com.cloudbasepredictor.ui.screens.forecast

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.places.PlacesOverviewStrings

@Composable
internal fun forecastScreenStrings(): ForecastScreenStrings {
    val resources = LocalResources.current
    return remember(resources, LocalConfiguration.current) { AndroidForecastScreenStrings(resources) }
}

/** The controls keep their visible texts and icon descriptions as names; TalkBack adds the states itself. */
@Suppress("TooManyFunctions")
private class AndroidForecastScreenStrings(private val resources: Resources) : ForecastScreenStrings {
    override val title = resources.getString(R.string.title_forecast)
    override val refresh = resources.getString(R.string.action_refresh)
    override val openMap = resources.getString(R.string.cd_open_map)
    override val retry = resources.getString(R.string.action_retry)
    override val save = resources.getString(R.string.action_save)
    override val cancel = resources.getString(R.string.action_cancel)
    override val delete = resources.getString(R.string.action_delete)
    override val close = resources.getString(R.string.action_close)
    override val closeForecast = resources.getString(R.string.cd_close_forecast)
    override val chooseDay = resources.getString(R.string.cd_choose_day)
    override val placeNameLabel = resources.getString(R.string.label_name)
    override val shareLink = resources.getString(R.string.action_share_link)
    override val weatherModel = resources.getString(R.string.title_weather_model)
    override val selected = resources.getString(R.string.cd_selected)
    override val dataAttribution = resources.getString(R.string.model_selector_attribution)
    override val noThermals = resources.getString(R.string.forecast_no_thermals)
    override val openHelp = resources.getString(R.string.cd_open_forecast_help)
    override val help by lazy { resources.forecastHelpStrings() }
    override val chart = resources.forecastChartStrings()
    override val foehn by lazy { resources.forecastFoehnStrings() }
    override val places = resources.placesOverviewStrings()
    private val openPlaceDialog = resources.getString(R.string.cd_favorites)

    override fun placeDialogTitle(isFavorite: Boolean): String = resources.getString(
        if (isFavorite) R.string.dialog_title_edit_favorite else R.string.dialog_title_save_favorite,
    )

    override fun deleteFavoriteQuestion(placeName: String): String =
        resources.getString(R.string.dialog_delete_favorite_question, placeName)

    override fun loading(placeName: String?): String = if (placeName != null) {
        resources.getString(R.string.loading_forecast_for_place, placeName)
    } else {
        resources.getString(R.string.loading_forecast)
    }

    override fun loadError(error: ForecastLoadError): String = resources.getString(forecastLoadErrorMessage(error))

    override fun fellBackTo(modelName: String): String =
        resources.getString(R.string.model_selector_fell_back, modelName)

    override fun age(age: ForecastAge): String = when (age.unit) {
        ForecastAgeUnit.MINUTES -> resources.getString(R.string.forecast_age_minutes, age.value)
        ForecastAgeUnit.HOURS -> resources.getString(R.string.forecast_age_hours, age.value)
        ForecastAgeUnit.DAYS -> resources.getQuantityString(R.plurals.forecast_age_days, age.value, age.value)
    }

    override fun modeLabel(mode: ForecastMode): String = resources.getString(
        when (mode) {
            ForecastMode.STUVE -> R.string.label_mode_stuve
            ForecastMode.WIND -> R.string.label_mode_wind
            ForecastMode.THERMIC -> R.string.label_mode_thermic
            ForecastMode.CLOUD -> R.string.label_mode_cloud
        },
    )

    override fun favoriteButtonName(isFavorite: Boolean): String = openPlaceDialog

    override fun modeName(mode: ForecastMode, selected: Boolean): String = resources.getString(
        when (mode) {
            ForecastMode.STUVE -> R.string.cd_mode_stuve
            ForecastMode.WIND -> R.string.cd_mode_wind
            ForecastMode.THERMIC -> R.string.cd_mode_thermic
            ForecastMode.CLOUD -> R.string.cd_mode_cloud
        },
    )

    override fun placeName(name: String): String? = null

    override fun modelButtonName(label: String): String? = null

    override fun modelOptionName(modelName: String, selected: Boolean): String? = null


    override fun chartDescription(summary: String): String? = null

    override fun captionName(caption: String, isOutdated: Boolean): String? =
        if (isOutdated) "${resources.getString(R.string.cd_forecast_outdated)}. $caption" else null
}

@Suppress("LongMethod")
private fun Resources.forecastHelpStrings(): ForecastHelpStrings = ForecastHelpStrings(
    thermicTitle = getString(R.string.help_thermic_title),
    thermicSummary = getString(R.string.help_thermic_summary),
    thermicModelBlocksInfo = getString(R.string.help_thermic_model_blocks_info),
    thermicCursorInfo = getString(R.string.help_thermic_cursor_info),
    thermicTypicalDeviation = getString(R.string.help_thermic_typical_deviation),
    thermicDashedLinesTitle = getString(R.string.help_thermic_dashed_lines_title),
    thermicDryTopLine = getString(R.string.help_thermic_dry_top_line),
    thermicTopUncertainty = getString(R.string.help_thermic_top_uncertainty),
    thermicCumulusLegend = getString(R.string.help_thermic_cumulus),
    thermicCumulusPossibleLegend = getString(R.string.help_thermic_cumulus_possible),
    thermicPressureLevelsLine = getString(R.string.help_thermic_pressure_levels_line),
    stuveTitle = getString(R.string.help_stuve_title),
    stuveSummary = getString(R.string.help_stuve_summary),
    stuveLinesTitle = getString(R.string.help_stuve_lines_title),
    stuveTemperatureLine = getString(R.string.help_stuve_temperature_line),
    stuveDewpointLine = getString(R.string.help_stuve_dewpoint_line),
    stuveParcelLine = getString(R.string.help_stuve_parcel_line),
    stuveActiveParcelLine = getString(R.string.help_stuve_active_parcel_line),
    stuveCclLine = getString(R.string.help_stuve_ccl_line),
    stuveReferenceGrid = getString(R.string.help_stuve_reference_grid),
    stuveControlsTitle = getString(R.string.help_stuve_controls_title),
    stuveControlHour = getString(R.string.help_stuve_control_hour),
    stuveControlCursor = getString(R.string.help_stuve_control_cursor),
    stuveControlHeatingZoom = getString(R.string.help_stuve_control_heating_zoom),
    windTitle = getString(R.string.help_wind_title),
    windSummary = getString(R.string.help_wind_summary),
    windModelLevelsInfo = getString(R.string.help_wind_model_levels_info),
    windSurfaceRowInfo = getString(R.string.help_wind_surface_row),
    windGustsInfo = getString(R.string.help_wind_gusts),
    windMoistureTitle = getString(R.string.help_wind_moisture_title),
    windCclLine = getString(R.string.help_wind_ccl_line),
    cloudTitle = getString(R.string.help_cloud_title),
    cloudSummary = getString(R.string.help_cloud_summary),
    cloudLegendSun = getString(R.string.help_cloud_legend_sun),
    cloudLegendRadiation = getString(R.string.help_cloud_legend_radiation),
    cloudLegendLayers = getString(R.string.help_cloud_legend_layers),
    cloudLegendRain = getString(R.string.help_cloud_legend_rain),
    statusNoPlace = getString(R.string.help_status_no_place),
    modelLabel = getString(R.string.help_model_label),
    dataDownloadedLabel = getString(R.string.help_data_downloaded_label),
    modelRunLabel = getString(R.string.help_model_run_label),
    terrainLabel = getString(R.string.help_terrain_label),
    terrainNotLoaded = getString(R.string.help_terrain_not_loaded),
    thermicScaleStart = getString(R.string.help_thermic_scale_start),
    windScaleStart = getString(R.string.help_wind_scale_start),
    scaleMaximum = getString(R.string.help_scale_maximum),
)

private fun Resources.forecastChartStrings(): ForecastChartStrings = ForecastChartStrings(
    cloudHigh = getString(R.string.chart_cloud_high),
    cloudMid = getString(R.string.chart_cloud_mid),
    cloudLow = getString(R.string.chart_cloud_low),
    rain = getString(R.string.chart_rain),
    windNoData = getString(R.string.chart_wind_no_data),
    dataMissing = getString(R.string.chart_data_missing),
    windCalm = getString(R.string.chart_wind_calm),
    windGusts = getString(R.string.chart_wind_gusts),
    parcel = getString(R.string.chart_parcel),
    altitude = getString(R.string.chart_altitude),
    airLift = getString(R.string.chart_air_lift),
    top = getString(R.string.chart_top),
    rawRange = getString(R.string.chart_raw_range),
    rawLevels = getString(R.string.chart_raw_levels),
    confidence = getString(R.string.chart_confidence),
    confidenceHigh = getString(R.string.chart_confidence_high),
    confidenceMedium = getString(R.string.chart_confidence_medium),
    confidenceLow = getString(R.string.chart_confidence_low),
    limit = getString(R.string.chart_limit),
    limitHeating = getString(R.string.chart_limit_heating),
    limitInversion = getString(R.string.chart_limit_inversion),
    limitCloudBase = getString(R.string.chart_limit_cloud_base),
    limitProfileTop = getString(R.string.chart_limit_profile_top),
    limitRain = getString(R.string.chart_limit_rain),
    limitWeakSun = getString(R.string.chart_limit_weak_sun),
    limitWindShear = getString(R.string.chart_limit_wind_shear),
    limitMissingData = getString(R.string.chart_limit_missing_data),
    heatTrigger = getString(R.string.chart_heat_trigger),
    heatDry = getString(R.string.chart_heat_dry),
    cloudLayer = getString(R.string.chart_cloud_layer),
    cloudBase = getString(R.string.chart_cloud_base),
    cumulusPossibleFrom = getString(R.string.chart_cumulus_possible_from),
    diagnostics = getString(R.string.chart_diagnostics),
    withoutTerrain = getString(R.string.chart_without_terrain),
    calculatedWithoutTerrain = getString(R.string.chart_calculated_without_terrain),
)

private fun Resources.forecastFoehnStrings(): ForecastFoehnStrings = ForecastFoehnStrings(
    title = getString(R.string.forecast_foehn_title),
    possible = getString(R.string.forecast_foehn_possible),
    likely = getString(R.string.forecast_foehn_likely),
    strong = getString(R.string.forecast_foehn_strong),
    noData = getString(R.string.forecast_foehn_no_data),
    openDetails = getString(R.string.forecast_foehn_open_details),
    dayMarkPossible = getString(R.string.forecast_foehn_day_mark_possible),
    dayMarkLikely = getString(R.string.forecast_foehn_day_mark_likely),
    dayMarkStrong = getString(R.string.forecast_foehn_day_mark_strong),
    dayMarkNoData = getString(R.string.forecast_foehn_day_mark_no_data),
    southFoehn = getString(R.string.forecast_foehn_south_foehn),
    northFoehn = getString(R.string.forecast_foehn_north_foehn),
    possibleSouthFoehn = getString(R.string.forecast_foehn_possible_south_foehn),
    likelySouthFoehn = getString(R.string.forecast_foehn_likely_south_foehn),
    strongSouthFoehn = getString(R.string.forecast_foehn_strong_south_foehn),
    possibleNorthFoehn = getString(R.string.forecast_foehn_possible_north_foehn),
    likelyNorthFoehn = getString(R.string.forecast_foehn_likely_north_foehn),
    strongNorthFoehn = getString(R.string.forecast_foehn_strong_north_foehn),
    noFoehnData = getString(R.string.forecast_foehn_no_foehn_data),
    downloadFailed = getString(R.string.forecast_foehn_download_failed),
    pressureDifference = getString(R.string.forecast_foehn_pressure_difference),
    sideLabel = getString(R.string.forecast_foehn_side_label),
    sideNorth = getString(R.string.forecast_foehn_side_north),
    sideSouth = getString(R.string.forecast_foehn_side_south),
    distanceLabel = getString(R.string.forecast_foehn_distance_label),
    sourceLabel = getString(R.string.forecast_foehn_source_label),
    valleyNote = getString(R.string.forecast_foehn_valley_note),
    notSafeNote = getString(R.string.forecast_foehn_not_safe_note),
    staleNote = getString(R.string.forecast_foehn_stale_note),
    helpStrip = getString(R.string.forecast_foehn_help_strip),
    helpThermals = getString(R.string.forecast_foehn_help_thermals),
    helpDays = getString(R.string.forecast_foehn_help_days),
    helpRule = getString(R.string.forecast_foehn_help_rule),
    tenths = getString(R.string.forecast_foehn_tenths),
    valleyLine = getString(R.string.forecast_foehn_valley_line),
    dangerLine = getString(R.string.forecast_foehn_danger_line),
    dangerHalfLine = getString(R.string.forecast_foehn_danger_half_line),
    smallPrint = getString(R.string.forecast_foehn_small_print),
    helpAloft = getString(R.string.forecast_foehn_help_aloft),
)

/** The list of places. A `%s` stays for the value the shared list puts in. */
internal fun Resources.placesOverviewStrings() = PlacesOverviewStrings(
    title = getString(R.string.places_title),
    openList = getString(R.string.cd_open_places),
    nearSection = getString(R.string.places_near, "%s"),
    fartherSection = getString(R.string.places_farther),
    shownNow = getString(R.string.places_shown_now),
    distanceKm = getString(R.string.places_distance_km, "%s"),
    distanceMiles = getString(R.string.places_distance_miles, "%s"),
    loadForecast = getString(R.string.places_load_forecast),
    reasonRain = getString(R.string.places_reason_rain),
    reasonWind = getString(R.string.places_reason_wind, "%s"),
    reasonLow = getString(R.string.places_reason_low),
    reasonWeak = getString(R.string.places_reason_weak),
    legendThermals = getString(R.string.places_legend_thermals),
    legendHeight = getString(R.string.places_legend_height, "%s"),
    legendSavedEarlier = getString(R.string.places_legend_saved_earlier),
    fullDay = getString(R.string.cd_places_full_day),
    shortDay = getString(R.string.cd_places_short_day),
    noForecast = getString(R.string.cd_places_no_forecast),
    noFavorites = getString(R.string.places_no_favorites),
    errorOffline = getString(R.string.places_error_offline),
    errorRateLimited = getString(R.string.places_error_rate_limited),
    errorFailed = getString(R.string.places_error_failed),
    rowActions = getString(R.string.cd_places_row_actions, "%s"),
    open = getString(R.string.places_action_open),
    rename = getString(R.string.places_action_rename),
    renameTitle = getString(R.string.places_rename_title),
    shareAll = getString(R.string.places_share_all),
    distanceFromYou = getString(R.string.places_distance_from_you, "%s"),
    sortByDistanceFromYou = getString(R.string.places_sort_by_distance_from_you),
    byDistanceFromYouSection = getString(R.string.places_by_distance_from_you_section),
)
