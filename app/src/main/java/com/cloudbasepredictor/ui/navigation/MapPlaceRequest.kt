package com.cloudbasepredictor.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.navigation.NavBackStackEntry
import com.cloudbasepredictor.model.PlaceLocation

/** Asks the map, whose entry this is, to go to [place] with its pin and card. */
internal fun NavBackStackEntry.showPlaceOnMap(place: PlaceLocation) {
    savedStateHandle[PLACE_TO_SHOW_KEY] = place.toSavedState()
}

/** The place of [showPlaceOnMap], until [placeOnMapShown]. */
@Composable
internal fun NavBackStackEntry.placeToShowOnMap(): PlaceLocation? {
    val place by remember(this) { savedStateHandle.getStateFlow<ArrayList<String?>?>(PLACE_TO_SHOW_KEY, null) }
        .collectAsState()
    return remember(place) { place?.toPlaceLocation() }
}

internal fun NavBackStackEntry.placeOnMapShown() {
    savedStateHandle[PLACE_TO_SHOW_KEY] = null
}

/** The form in which a back stack entry keeps a place over a restart of the app. */
internal fun PlaceLocation.toSavedState(): ArrayList<String?> = arrayListOf(toRouteValue(), name)

internal fun ArrayList<String?>.toPlaceLocation(): PlaceLocation? {
    val (value, name) = this
    return value?.let(PlaceLocation::fromRouteValue)?.copy(name = name)
}

private const val PLACE_TO_SHOW_KEY = "place_to_show"
