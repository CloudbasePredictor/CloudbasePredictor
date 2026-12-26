package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.model.PlaceLocation
import kotlinx.browser.document
import org.w3c.dom.HTMLElement

internal fun MapCameraPosition.center() = PlaceLocation(latitude = latitude, longitude = longitude)

/** The number of the row of the Launch sites sheet, at the top right of the flag. */
internal fun flagNumberBadge(number: Int): HTMLElement = (document.createElement("span") as HTMLElement).apply {
    className = "cloudbase-map-flag-number"
    textContent = number.toString()
    setAttribute("aria-hidden", "true")
}
