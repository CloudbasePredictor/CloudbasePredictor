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
): Double = flatDistanceMeters(first.latitude, first.longitude, second.latitude, second.longitude)

/** [forecastMapDistanceMeters] of bare coordinates; the short way round over the 180th meridian. */
internal fun flatDistanceMeters(
    latitude1: Double,
    longitude1: Double,
    latitude2: Double,
    longitude2: Double,
): Double {
    val deltaLatitude = (latitude1 - latitude2).toRadians()
    val midpointLatitude = ((latitude1 + latitude2) / 2.0).toRadians()
    val deltaLongitude = normalizedLongitude(longitude1 - longitude2).toRadians() * cos(midpointLatitude)
    return sqrt(deltaLatitude * deltaLatitude + deltaLongitude * deltaLongitude) * EARTH_RADIUS_METERS
}

private fun Double.toRadians(): Double = this * PI / HALF_CIRCLE_DEGREES

private const val HALF_CIRCLE_DEGREES = 180.0
private const val EARTH_RADIUS_METERS = 6_371_000.0
