package com.cloudbasepredictor.ui.places

import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.model.PlaceLocation
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The box around [reference] in which the Launch sites sheet looks, about 28 km each way. */
fun launchSiteSheetBounds(reference: PlaceLocation): LaunchSiteBounds {
    val longitudeRadius = (LAUNCH_SITE_SHEET_RADIUS_DEGREES / cos(reference.latitude.toRadians()))
        .coerceAtMost(MAX_LONGITUDE_RADIUS_DEGREES)
    return LaunchSiteBounds(
        north = (reference.latitude + LAUNCH_SITE_SHEET_RADIUS_DEGREES).coerceAtMost(MAX_LATITUDE),
        south = (reference.latitude - LAUNCH_SITE_SHEET_RADIUS_DEGREES).coerceAtLeast(-MAX_LATITUDE),
        west = (reference.longitude - longitudeRadius).coerceAtLeast(-MAX_LONGITUDE),
        east = (reference.longitude + longitudeRadius).coerceAtMost(MAX_LONGITUDE),
    )
}

/** Great-circle distance in meters. */
fun distanceMeters(latitude1: Double, longitude1: Double, latitude2: Double, longitude2: Double): Double {
    val dLat = (latitude2 - latitude1).toRadians()
    val dLon = (longitude2 - longitude1).toRadians()
    val a = sin(dLat / 2).let { it * it } +
        cos(latitude1.toRadians()) * cos(latitude2.toRadians()) * sin(dLon / 2).let { it * it }
    return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(a)))
}

private fun Double.toRadians(): Double = this * PI / HALF_TURN_DEGREES

/** Half the side of the box around the reference point in which the sheet looks for launch sites. */
const val LAUNCH_SITE_SHEET_RADIUS_DEGREES = 0.25

private const val MAX_LONGITUDE_RADIUS_DEGREES = 1.0
private const val MAX_LATITUDE = 90.0
private const val MAX_LONGITUDE = 180.0
private const val EARTH_RADIUS_METERS = 6_371_000.0
private const val HALF_TURN_DEGREES = 180.0
