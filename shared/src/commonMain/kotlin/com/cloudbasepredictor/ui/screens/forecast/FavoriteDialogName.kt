package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.model.SavedPlace

/** Name prefilled in the favorite dialog: blank for a new point known only by its coordinates. */
fun favoriteDialogInitialName(place: SavedPlace?): String {
    val hasOwnName = place != null &&
        (place.isFavorite || place.name != SavedPlace.fromCoordinates(place.latitude, place.longitude).name)
    return if (hasOwnName) place.name else ""
}
