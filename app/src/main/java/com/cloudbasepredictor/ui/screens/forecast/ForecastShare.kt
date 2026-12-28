package com.cloudbasepredictor.ui.screens.forecast

import android.content.Intent
import com.cloudbasepredictor.model.ForecastLink
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace

/** The shown forecast in the web app, or null without a place. */
internal fun ForecastUiState.toForecastLink(): ForecastLink? {
    val place = selectedPlace ?: return null
    return ForecastLink(
        location = PlaceLocation(
            latitude = place.latitude,
            longitude = place.longitude,
            name = favoriteDialogInitialName(place).ifEmpty { null },
        ),
        model = selectedModel,
        mode = selectedForecastMode,
        dayIndex = selectedDayIndex,
        hour = (this as? ForecastReadyUiState)?.stuveChart?.selectedHour,
        date = selectedDate,
    )
}

/** Another place of the list of places, in the model and view on screen, from its first day. */
internal fun ForecastUiState.toForecastLink(place: SavedPlace): ForecastLink =
    place.toForecastLink(selectedModel, selectedForecastMode)

/** A favorite of a list, in the chosen [model] and view, from its first day. */
internal fun SavedPlace.toForecastLink(model: ForecastModel, mode: ForecastMode): ForecastLink = ForecastLink(
    location = PlaceLocation(latitude = latitude, longitude = longitude, name = name),
    model = model,
    mode = mode,
)

/** Opens the system share sheet with the link as text. */
internal fun ForecastLink.toShareIntent(): Intent {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, toUrl())
    return Intent.createChooser(send, location.name)
}
