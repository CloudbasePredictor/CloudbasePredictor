package com.cloudbasepredictor.ui.screens.forecast

/** Words drawn in the charts, supplied by the platform's own localization. Settled abbreviations are not among them. */
@Suppress("LongParameterList")
class ForecastChartStrings(
    // Cloud layers and rain: they stand in a narrow column left of the chart.
    val cloudHigh: String,
    val cloudMid: String,
    val cloudLow: String,
    val rain: String,
    val windNoData: String,
    // Over a thermic chart or a Stüve diagram that lacks the values to draw.
    val dataMissing: String,
    // In the 10 m row of the wind chart for calm air: a short word; "0" where it does not fit.
    val windCalm: String,
    // Names the gust strip under the 10 m row (in the narrow axis column) and its value at the tapped hour.
    val windGusts: String,
    // Beside the temperature of the air parcel in the Stüve diagram.
    val parcel: String,
    // Values at the tapped point of the thermic chart.
    val altitude: String,
    val airLift: String,
    val top: String,
    val rawRange: String,
    val rawLevels: String,
    val confidence: String,
    val confidenceHigh: String,
    val confidenceMedium: String,
    val confidenceLow: String,
    val limit: String,
    val limitHeating: String,
    val limitInversion: String,
    val limitCloudBase: String,
    val limitProfileTop: String,
    val limitRain: String,
    val limitWeakSun: String,
    val limitWindShear: String,
    // Also stands in a row of the cloud chart that the model has no values for.
    val limitMissingData: String,
    val heatTrigger: String,
    val heatDry: String,
    val cloudLayer: String,
    val cloudBase: String,
    // Followed by a height: cumulus are possible from there; no cloud base is drawn for the hour.
    val cumulusPossibleFrom: String,
    val diagnostics: String,
    // In the corner under the altitude axis while the terrain heights are missing: two short words, one a line.
    val withoutTerrain: String,
    // The same as a sentence: the message on the screen and the name of the mark for screen readers.
    val calculatedWithoutTerrain: String,
)
