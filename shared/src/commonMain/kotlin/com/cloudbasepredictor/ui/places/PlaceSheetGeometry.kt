package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.model.PlaceLocation
import kotlin.math.PI
import kotlin.math.cos

/** The box around [reference] in which the Launch sites sheet looks, about 28 km each way. */
fun launchSiteSheetBounds(reference: PlaceLocation): LaunchSiteBounds {
    val longitudeRadius = (LAUNCH_SITE_SHEET_RADIUS_DEGREES / cos(reference.latitude.toRadians()))
        .coerceAtMost(MAX_LONGITUDE_RADIUS_DEGREES)
    return LaunchSiteBounds.around(
        north = reference.latitude + LAUNCH_SITE_SHEET_RADIUS_DEGREES,
        south = reference.latitude - LAUNCH_SITE_SHEET_RADIUS_DEGREES,
        west = reference.longitude - longitudeRadius,
        east = reference.longitude + longitudeRadius,
    )
}

private fun Double.toRadians(): Double = this * PI / HALF_TURN_DEGREES

/** Half the side of the box around the reference point in which the sheet looks for launch sites. */
const val LAUNCH_SITE_SHEET_RADIUS_DEGREES = 0.25

private const val MAX_LONGITUDE_RADIUS_DEGREES = 1.0
private const val HALF_TURN_DEGREES = 180.0
