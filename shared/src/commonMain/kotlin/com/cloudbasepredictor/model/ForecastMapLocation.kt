package com.cloudbasepredictor.model

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sqrt

/** The center of a map with a forecast beside it, or the place of that forecast. */
data class ForecastMapLocation(
    val latitude: Double,
    val longitude: Double,
)

/** A map moved less than this from the place of the forecast keeps that forecast. */
const val FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS = 200.0

/** Fast equirectangular approximation of the distance between two points, good enough at map scale. */
fun forecastMapDistanceMeters(
    first: ForecastMapLocation,
    second: ForecastMapLocation,
): Double {
    val deltaLatitude = (first.latitude - second.latitude).toRadians()
    val midpointLatitude = ((first.latitude + second.latitude) / 2.0).toRadians()
    val deltaLongitude = normalizedLongitude(first.longitude - second.longitude).toRadians() * cos(midpointLatitude)
    return sqrt(deltaLatitude * deltaLatitude + deltaLongitude * deltaLongitude) * EARTH_RADIUS_METERS
}

private fun Double.toRadians(): Double = this * PI / HALF_CIRCLE_DEGREES

private const val HALF_CIRCLE_DEGREES = 180.0
private const val EARTH_RADIUS_METERS = 6_371_000.0
