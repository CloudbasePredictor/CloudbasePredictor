package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.place.RecentPlaceKind
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.nearestWithinReach
import kotlinx.browser.document
import org.w3c.dom.HTMLElement

/** A launch site counts as one unless a favorite stands on it; a point within reach of a favorite is that one. */
internal fun recentKindOf(
    location: PlaceLocation,
    isLaunchSite: Boolean,
    favoritePlaces: List<SavedPlace>,
): RecentPlaceKind = when {
    favoritePlaces.nearestWithinReach(location.latitude, location.longitude) != null -> RecentPlaceKind.FAVORITE
    isLaunchSite -> RecentPlaceKind.LAUNCH_SITE
    else -> RecentPlaceKind.POINT
}

internal fun MapCameraPosition.center() = PlaceLocation(latitude = latitude, longitude = longitude)

/** The number of the row of the Launch sites sheet, at the top right of the flag. */
internal fun flagNumberBadge(number: Int): HTMLElement = (document.createElement("span") as HTMLElement).apply {
    className = "cloudbase-map-flag-number"
    textContent = number.toString()
    setAttribute("aria-hidden", "true")
}
