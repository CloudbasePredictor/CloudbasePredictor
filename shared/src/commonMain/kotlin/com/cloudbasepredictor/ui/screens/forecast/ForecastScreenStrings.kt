package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.places.PlacesOverviewStrings

/** Texts of the forecast screen, supplied by the platform's own localization. */
@Suppress("TooManyFunctions")
interface ForecastScreenStrings {
    /** Stands in the header while there is no place. */
    val title: String
    val refresh: String
    val openMap: String
    val retry: String
    val save: String
    val cancel: String
    val delete: String
    val close: String
    /** Of the button that leaves only the map on the screen. */
    val closeForecast: String
    /** What a tap on the shown day does. */
    val chooseDay: String
    val placeNameLabel: String
    val shareLink: String
    val weatherModel: String
    val dataAttribution: String
    val noThermals: String
    val openHelp: String
    val help: ForecastHelpStrings
    val chart: ForecastChartStrings
    val foehn: ForecastFoehnStrings

    /** The list of places, which a tap on the place name opens. */
    val places: PlacesOverviewStrings

    /**
     * The name of the Refresh button while a refresh runs, where the platform does not speak a state
     * description (the browser); null where it does.
     */
    val refreshRunning: String? get() = null

    fun placeDialogTitle(isFavorite: Boolean): String
    fun deleteFavoriteQuestion(placeName: String): String
    fun loading(placeName: String?): String
    fun loadError(error: ForecastLoadError): String
    fun fellBackTo(modelName: String): String
    fun age(age: ForecastAge): String

    /** The short name under or beside the icon of a view. */
    fun modeLabel(mode: ForecastMode): String

    // Names for screen readers. Null leaves the visible text.

    /** Of the check mark beside the selected model. */
    val selected: String?

    fun favoriteButtonName(isFavorite: Boolean): String
    fun modeName(mode: ForecastMode, selected: Boolean): String
    fun placeName(name: String): String?
    fun modelButtonName(label: String): String?
    fun modelOptionName(modelName: String, selected: Boolean): String?
    /** Of the chart; [summary] is the text of the shown day. */
    fun chartDescription(summary: String): String?
    fun captionName(caption: String, isOutdated: Boolean): String?
}
