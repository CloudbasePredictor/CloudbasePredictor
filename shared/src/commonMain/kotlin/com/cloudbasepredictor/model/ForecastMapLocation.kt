package com.cloudbasepredictor.model

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The center of a map with a forecast beside it, or the place of that forecast. */
data class ForecastMapLocation(
    val latitude: Double,
    val longitude: Double,
)

/** A map moved less than this from the place of the forecast keeps that forecast. */
const val FORECAST_MAP_LOCATION_UPDATE_MIN_DISTANCE_METERS = 200.0

/** The distance between two points over the globe, the short way round. */
fun forecastMapDistanceMeters(
    first: ForecastMapLocation,
    second: ForecastMapLocation,
): Double = globeDistanceMeters(first.latitude, first.longitude, second.latitude, second.longitude)

/** [forecastMapDistanceMeters] of bare coordinates, by the haversine formula, which is exact for near points too. */
internal fun globeDistanceMeters(
    latitude1: Double,
    longitude1: Double,
    latitude2: Double,
    longitude2: Double,
): Double {
    val sinLatitude = sin((latitude1 - latitude2).toRadians() / 2.0)
    val sinLongitude = sin((longitude1 - longitude2).toRadians() / 2.0)
    val haversine = sinLatitude * sinLatitude +
        cos(latitude1.toRadians()) * cos(latitude2.toRadians()) * sinLongitude * sinLongitude
    return 2.0 * EARTH_RADIUS_METERS * asin(sqrt(haversine).coerceAtMost(1.0))
}

private fun Double.toRadians(): Double = this * PI / HALF_CIRCLE_DEGREES

private const val HALF_CIRCLE_DEGREES = 180.0
private const val EARTH_RADIUS_METERS = 6_371_000.0
