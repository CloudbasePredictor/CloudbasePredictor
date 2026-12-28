package com.cloudbasepredictor.ui.screens.forecast

/** Stands for the selected unit in [ForecastHelpStrings.thermicSummary] and [ForecastHelpStrings.windSummary]. */
const val HELP_UNIT_PLACEHOLDER = "{unit}"

/** Stand for height ranges in the selected unit in [ForecastHelpStrings.thermicTypicalDeviation]. */
const val HELP_TYPICAL_ERROR_PLACEHOLDER = "{typical}"
const val HELP_SUMMIT_ERROR_PLACEHOLDER = "{summit}"
const val HELP_WINTER_ERROR_PLACEHOLDER = "{winter}"

/** Texts of [ForecastHelpContent], supplied by the platform's own localization. */
@Suppress("LongParameterList")
class ForecastHelpStrings(
    val thermicTitle: String,
    val thermicSummary: String,
    val thermicModelBlocksInfo: String,
    val thermicCursorInfo: String,
    val thermicTypicalDeviation: String,
    val thermicDashedLinesTitle: String,
    val thermicDryTopLine: String,
    val thermicTopUncertainty: String,
    val thermicCumulusLegend: String,
    val thermicCumulusPossibleLegend: String,
    val thermicPressureLevelsLine: String,
    val stuveTitle: String,
    val stuveSummary: String,
    val stuveLinesTitle: String,
    val stuveTemperatureLine: String,
    val stuveDewpointLine: String,
    val stuveParcelLine: String,
    val stuveActiveParcelLine: String,
    val stuveCclLine: String,
    val stuveReferenceGrid: String,
    val stuveControlsTitle: String,
    val stuveControlHour: String,
    val stuveControlCursor: String,
    val stuveControlHeatingZoom: String,
    val windTitle: String,
    val windSummary: String,
    val windModelLevelsInfo: String,
    val windSurfaceRowInfo: String,
    val windGustsInfo: String,
    val windMoistureTitle: String,
    val windCclLine: String,
    val cloudTitle: String,
    val cloudSummary: String,
    val cloudLegendSun: String,
    val cloudLegendRadiation: String,
    val cloudLegendLayers: String,
    val cloudLegendRain: String,
    val statusNoPlace: String,
    val modelLabel: String,
    val dataDownloadedLabel: String,
    val modelRunLabel: String,
    val terrainLabel: String,
    val terrainNotLoaded: String,
    val thermicScaleStart: String,
    val windScaleStart: String,
    val scaleMaximum: String,
)
