package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.resolveForecastPlace

/**
 * The favorite a web forecast belongs to, or the location itself. A launch site or a shared link
 * brings its own name: it stays a place of its own beside a favorite with another name, so saving it
 * never renames that favorite. A location without a name, as after a small move of the map, belongs
 * to the nearest favorite within reach.
 */
internal fun PlaceLocation.resolveWebForecastPlace(favoritePlaces: List<SavedPlace>): SavedPlace {
    val ownName = name?.trim()?.takeIf { it.isNotEmpty() } ?: return resolveForecastPlace(favoritePlaces)
    val placeId = toSavedPlace().id
    return resolveForecastPlace(favoritePlaces.filter { it.id == placeId || it.name == ownName })
}
