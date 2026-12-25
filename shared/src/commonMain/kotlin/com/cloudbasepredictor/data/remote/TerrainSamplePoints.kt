package com.cloudbasepredictor.data.remote

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The 25 points that describe the terrain around a place: the place itself, then 8 directions clockwise from north
 * at 2 km, at 5 km and at 10 km.
 */
fun terrainSamplePoints(latitude: Double, longitude: Double): List<GeoPoint> = buildList {
    add(GeoPoint(latitude, longitude))
    for (distanceKm in RING_DISTANCES_KM) {
        repeat(DIRECTIONS) { direction ->
            val bearing = 2 * PI * direction / DIRECTIONS
            val pointLatitude = latitude + distanceKm * cos(bearing) / KM_PER_DEGREE
            val pointLongitude = longitude +
                distanceKm * sin(bearing) / (KM_PER_DEGREE * cos(latitude * PI / HALF_TURN))
            add(
                GeoPoint(
                    latitude = pointLatitude.coerceIn(-QUARTER_TURN, QUARTER_TURN),
                    longitude = (pointLongitude + HALF_TURN).mod(2 * HALF_TURN) - HALF_TURN,
                ),
            )
        }
    }
}

private val RING_DISTANCES_KM = listOf(2.0, 5.0, 10.0)
private const val DIRECTIONS = 8
private const val KM_PER_DEGREE = 111.195
private const val QUARTER_TURN = 90.0
private const val HALF_TURN = 180.0
