package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.model.COLOCATED_MARKER_THRESHOLD_METERS
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.globeDistanceMeters
import com.cloudbasepredictor.model.nearestWithinReach

/** What a tap on a row of a sheet selects on the map. */
sealed interface SheetPlaceSelection {
    /** A favorite, also one that stands on a launch site: it keeps its own name and card. */
    data class Favorite(val place: SavedPlace) : SheetPlaceSelection

    data class LaunchSite(val site: ParaglidingLaunchSite) : SheetPlaceSelection

    /** Any other place, named as in the row. */
    data class Point(val place: SavedPlace) : SheetPlaceSelection
}

/**
 * The place of this row. A recent place has no launch site of its own; it is the launch site of the
 * same name within 30 m among [knownSites], the sites of the sheet and those shown on the map.
 */
fun PlaceSheetRow.selection(knownSites: List<ParaglidingLaunchSite>): SheetPlaceSelection {
    val site = launchSite ?: knownSites.firstOrNull { site ->
        site.name == location.name &&
            globeDistanceMeters(site.latitude, site.longitude, location.latitude, location.longitude) <=
            COLOCATED_MARKER_THRESHOLD_METERS
    }
    val point = SavedPlace.fromCoordinates(location.latitude, location.longitude)
    return when {
        favorite != null -> SheetPlaceSelection.Favorite(favorite)
        site != null -> SheetPlaceSelection.LaunchSite(site)
        else -> SheetPlaceSelection.Point(location.name?.let { point.copy(name = it) } ?: point)
    }
}

/** The favorite that the star of a row saves: the place under its name. */
fun PlaceLocation.toNewFavorite(): SavedPlace {
    val point = SavedPlace.fromCoordinates(latitude, longitude)
    return point.copy(name = name ?: point.name, isFavorite = true)
}

/**
 * Records a place whose forecast opens without the map, from the list of places or by a link. Nothing there tells a
 * launch site from a point, so a place that is known as a launch site stays one.
 */
fun RecentPlacesStore.recordOpened(location: PlaceLocation, favorites: List<SavedPlace>) {
    val id = SavedPlace.fromCoordinates(location.latitude, location.longitude).id
    val isLaunchSite = places.value.any { it.id == id && it.kind == RecentPlaceKind.LAUNCH_SITE }
    record(location, recentPlaceKind(location, isLaunchSite, favorites))
}

/**
 * How a place whose forecast opens is remembered as recent: as a launch site, which it stays when its favorite is
 * deleted, else as a favorite where one is within reach (about 200 m, as a tap on the map selects it), else as a point.
 */
fun recentPlaceKind(
    location: PlaceLocation,
    isLaunchSite: Boolean,
    favorites: List<SavedPlace>,
): RecentPlaceKind = when {
    isLaunchSite -> RecentPlaceKind.LAUNCH_SITE
    favorites.nearestWithinReach(location.latitude, location.longitude) != null -> RecentPlaceKind.FAVORITE
    else -> RecentPlaceKind.POINT
}
