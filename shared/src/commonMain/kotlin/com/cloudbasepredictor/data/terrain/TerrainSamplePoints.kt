package com.cloudbasepredictor.data.terrain

import com.cloudbasepredictor.data.remote.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The points that describe the terrain around a place: the place itself, then 8 directions clockwise from north at
 * 2 km, at 5 km and at 10 km. Their longitudes are not wrapped at the date line, as the files of the grid count them.
 */
fun terrainSamplePoints(latitude: Double, longitude: Double): List<GeoPoint> = buildList {
    add(GeoPoint(latitude, longitude))
    for (distanceKm in RING_DISTANCES_KM) {
        repeat(DIRECTIONS) { direction ->
            val bearing = 2 * PI * direction / DIRECTIONS
            add(
                GeoPoint(
                    latitude = latitude + distanceKm * cos(bearing) / KM_PER_DEGREE,
                    longitude = longitude +
                        distanceKm * sin(bearing) / (KM_PER_DEGREE * cos(latitude * PI / HALF_TURN)),
                ),
            )
        }
    }
}

private val RING_DISTANCES_KM = listOf(2.0, 5.0, 10.0)
private const val DIRECTIONS = 8
private const val KM_PER_DEGREE = 111.195
private const val HALF_TURN = 180.0
