package com.cloudbasepredictor.ui.screens.forecast

/** Stands for the selected unit in [ForecastHelpStrings.thermicSummary] and [ForecastHelpStrings.windSummary]. */
const val HELP_UNIT_PLACEHOLDER = "{unit}"

/** Texts of [ForecastHelpContent], supplied by the platform's own localization. */
@Suppress("LongParameterList")
class ForecastHelpStrings(
    val thermicTitle: String,
    val thermicSummary: String,
    val thermicModelBlocksInfo: String,
    val thermicCursorInfo: String,
    val thermicDashedLinesTitle: String,
    val thermicDryTopLine: String,
    val thermicCloudBaseLine: String,
    val thermicMoistTopLine: String,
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
    val modelGeneratedLabel: String,
    val thermicScaleStart: String,
    val windScaleStart: String,
    val scaleMaximum: String,
)
