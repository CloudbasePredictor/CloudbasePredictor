package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastHelpStrings
import com.cloudbasepredictor.ui.places.PlacesOverviewStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenStrings
import com.cloudbasepredictor.web.i18n.WebStrings

/**
 * The names say whether a control is selected: Compose does not pass that state to the browser. They
 * are never null, because the browser keeps the last name when a later one is left out.
 */
@Suppress("TooManyFunctions")
internal class WebForecastScreenStrings(private val strings: WebStrings) : ForecastScreenStrings {
    override val title: String get() = strings.navForecast
    override val refresh: String get() = strings.actionRefresh
    override val openMap: String get() = strings.openMap
    override val retry: String get() = strings.actionRetry
    override val save: String get() = strings.actionSave
    override val cancel: String get() = strings.actionCancel
    override val delete: String get() = strings.actionDelete
    override val close: String get() = strings.actionClose
    override val closeForecast: String get() = strings.closeForecast
    override val chooseDay: String get() = strings.chooseDay
    override val placeNameLabel: String get() = strings.manualNameLabel
    override val shareLink: String get() = strings.copyLink
    override val weatherModel: String get() = strings.forecastModelTitle
    override val selected: String? get() = null
    override val dataAttribution: String get() = strings.forecastDataAttribution
    override val noThermals: String get() = strings.noThermalsMessage
    override val refreshRunning: String get() = strings.refreshRunning
    override val openHelp: String get() = strings.openForecastHelp
    override val help: ForecastHelpStrings get() = strings.forecastHelp
    override val chart: ForecastChartStrings get() = strings.forecastChart
    override val foehn: ForecastFoehnStrings get() = strings.forecastFoehn
    override val places: PlacesOverviewStrings get() = strings.places

    override fun placeDialogTitle(isFavorite: Boolean): String = favoriteButtonName(isFavorite)

    override fun deleteFavoriteQuestion(placeName: String): String =
        strings.deleteFavoriteQuestion.replace("%s", placeName)

    override fun loading(placeName: String?): String =
        strings.loadingForecastFor.replace("%s", placeName ?: strings.selectedLocationFallback)

    override fun loadError(error: ForecastLoadError): String = with(strings.forecastErrors) {
        when (error) {
            ForecastLoadError.Offline -> offline
            ForecastLoadError.Timeout -> timeout
            is ForecastLoadError.RateLimited -> rateLimited
            is ForecastLoadError.ServerError -> server
            ForecastLoadError.ModelUnavailable -> modelUnavailable
            ForecastLoadError.InvalidData -> invalidData
        }
    }

    override fun fellBackTo(modelName: String): String = strings.forecastModelFellBack.replace("%s", modelName)

    // The age stays on one line.
    override fun age(age: ForecastAge): String = strings.forecastAge.text(age).replace(' ', '\u00A0')

    override fun modeLabel(mode: ForecastMode): String =
        strings.forecastViewLabels[VIEW_LABEL_ORDER.indexOf(mode)]

    override fun favoriteButtonName(isFavorite: Boolean): String =
        if (isFavorite) strings.editFavorite else strings.saveFavorite

    override fun modeName(mode: ForecastMode, selected: Boolean): String {
        val name = when (mode) {
            ForecastMode.THERMIC -> "Thermic"
            ForecastMode.STUVE -> "Stüve"
            ForecastMode.WIND -> "Wind"
            ForecastMode.CLOUD -> "Cloud"
        }
        return "$name ${selectionState(selected)}"
    }

    /** The name opens the list of places; the browser reads no click label, so the name says it. */
    override fun placeName(name: String): String = "${strings.places.title}: $name"

    override fun modelButtonName(label: String): String = "${strings.forecastModelTitle}: $label"

    override fun modelOptionName(modelName: String, selected: Boolean): String =
        "Forecast model option: $modelName ${selectionState(selected)}"

    override fun chartDescription(summary: String): String = summary

    override fun captionName(caption: String, isOutdated: Boolean): String =
        if (isOutdated) "${strings.forecastAge.outdated}. $caption" else caption

    private fun selectionState(selected: Boolean) = if (selected) strings.stateSelected else strings.stateNotSelected
}

/** The order of [WebStrings.forecastViewLabels]. */
private val VIEW_LABEL_ORDER = listOf(ForecastMode.STUVE, ForecastMode.WIND, ForecastMode.THERMIC, ForecastMode.CLOUD)
