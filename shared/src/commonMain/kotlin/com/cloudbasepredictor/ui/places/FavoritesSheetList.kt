package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.SavedPlace

/** The content of the Favorites sheet on both platforms: the rows, what they measure from and the order choice. */
data class FavoritesSheetList(
    val rows: List<PlaceSheetRow>,
    val subtitle: String?,
    val choices: List<PlacesSheetChoice>,
)

/**
 * The favorites with their distances from [reference]. Nearest first is an option of the list, offered
 * once the device location is known and there is more than one favorite; it is the owner's choice
 * that saved order stays the default.
 */
fun favoritesSheetList(
    favorites: List<SavedPlace>,
    reference: DistanceReference?,
    altitudeUnit: AltitudeUnit,
    nearestFirst: Boolean,
    onNearestFirstChange: (Boolean) -> Unit,
    strings: PlacesSheetStrings,
): FavoritesSheetList {
    val canSortByDistance = reference?.isDevice == true && favorites.size > 1
    return FavoritesSheetList(
        rows = favoriteSheetRows(
            favorites = favorites,
            reference = reference?.location,
            sortByDistance = canSortByDistance && nearestFirst,
            altitudeUnit = altitudeUnit,
        ),
        subtitle = when {
            favorites.isEmpty() || reference == null -> null
            reference.isDevice -> strings.distancesFromYou
            else -> strings.distancesFromMapCenter
        },
        choices = if (canSortByDistance) {
            listOf(
                PlacesSheetChoice(strings.savedOrder, isSelected = !nearestFirst) { onNearestFirstChange(false) },
                PlacesSheetChoice(strings.nearestFirst, isSelected = nearestFirst) { onNearestFirstChange(true) },
            )
        } else {
            emptyList()
        },
    )
}
