@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.ui.places.PlacesOverviewStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastChartStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastHelpStrings
import com.cloudbasepredictor.ui.screens.forecast.englishForecastFoehnStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenActions
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenPlatform
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreenStrings
import com.cloudbasepredictor.ui.screens.forecast.views.ForecastOverlayBackHandler
import com.cloudbasepredictor.ui.screens.forecast.views.ignoreForecastOverlayBack
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

@Suppress("TooManyFunctions")
internal object PreviewForecastScreenStrings : ForecastScreenStrings {
    override val title = "Forecast"
    override val refresh = "Refresh"
    override val openMap = "Open map"
    override val retry = "Retry"
    override val save = "Save"
    override val cancel = "Cancel"
    override val delete = "Delete"
    override val close = "Close"
    override val closeForecast = "Close forecast"
    override val chooseDay = "Choose day"
    override val placeNameLabel = "Name"
    override val shareLink = "Share link"
    override val weatherModel = "Weather Model"
    override val selected = "Selected"
    override val dataAttribution = "by open-meteo.com"
    override val noThermals = ForecastPreviewData.noThermalsMessage
    override val openHelp = "Open forecast help"
    override val help: ForecastHelpStrings = ForecastPreviewData.helpStrings
    override val chart: ForecastChartStrings = ForecastPreviewData.chartStrings
    override val foehn: ForecastFoehnStrings = englishForecastFoehnStrings
    override val places: PlacesOverviewStrings = PlacesOverviewPreviewData.strings

    override fun placeDialogTitle(isFavorite: Boolean) = if (isFavorite) "Edit Favorite" else "Save Favorite"
    override fun deleteFavoriteQuestion(placeName: String) = "Delete $placeName from favorites?"
    override fun loading(placeName: String?) = "Loading forecast for $placeName…"
    override fun loadError(error: ForecastLoadError) = "The forecast service did not answer in time. Try again."
    override fun fellBackTo(modelName: String) = "Fell back to $modelName"
    override fun age(age: ForecastAge) = "${age.value} h old"
    override fun modeLabel(mode: ForecastMode) = ForecastPreviewData.modeLabels.getValue(mode)
    override fun favoriteButtonName(isFavorite: Boolean) = "Favorites"
    override fun modeName(mode: ForecastMode, selected: Boolean) = mode.name
    override fun placeName(name: String): String? = null
    override fun modelButtonName(label: String): String? = null
    override fun modelOptionName(modelName: String, selected: Boolean): String? = null
    override fun chartDescription(summary: String): String? = null
    override fun captionName(caption: String, isOutdated: Boolean): String? = null
}

internal val previewForecastScreenActions = ForecastScreenActions(
    onDateSelected = {},
    onModeSelected = {},
    onVisibleTopAltitudeChanged = {},
    onStuveHourChanged = {},
    onSaveFavorite = {},
    onDeleteFavorite = {},
    onFavoriteSelected = {},
    onShareLink = {},
    onRefresh = {},
    onModelSelected = {},
    onOpenMap = {},
)

/** Draws only the contents of the dialogs, which the platforms put into their own containers. */
internal object PreviewForecastScreenPlatform : ForecastScreenPlatform {
    override val overlayBackHandler: ForecastOverlayBackHandler = ignoreForecastOverlayBack

    @Composable
    override fun rememberDateTimeFormat(): (Long) -> String = { "11.07.2026 10:00" }

    @Composable
    override fun Dialog(
        title: String?,
        onDismiss: () -> Unit,
        confirmActions: @Composable () -> Unit,
        dismissAction: (@Composable () -> Unit)?,
        content: @Composable () -> Unit,
    ) = content()

    @Composable
    override fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) = content()

    @Composable
    override fun NameField(
        value: String,
        onValueChange: (String) -> Unit,
        label: String,
        onSubmit: () -> Unit,
        onCancel: () -> Unit,
    ) = Text(value)
}

@Preview
@Composable
private fun PreviewForecastScreenPlatformPreview() {
    CloudbasePredictorTheme {
        PreviewForecastScreenPlatform.Sheet(onDismiss = {}) { Text(PreviewForecastScreenStrings.weatherModel) }
    }
}
