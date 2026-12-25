package com.cloudbasepredictor.domain.foehn

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot

/** A point given in degrees of latitude and longitude. */
data class GeoCoordinate(val latitude: Double, val longitude: Double)

/** Which side of the main ridge of the Alps a place lies on. */
enum class RidgeSide { NORTH, SOUTH }

/** Where a place lies from the main ridge: its side and the distance to the nearest segment, km. */
data class RidgePosition(val side: RidgeSide, val distanceKm: Double)

/**
 * The main ridge of the Alps as a line from west to east, an own proposal from Mont Blanc to the Lower Austrian
 * Alps. The foehn limits were scored with exactly this line, so a change of a point needs a new calibration.
 */
object AlpineMainRidge {
    val points: List<GeoCoordinate> = listOf(
        GeoCoordinate(latitude = 45.83, longitude = 6.86),
        GeoCoordinate(latitude = 45.87, longitude = 7.17),
        GeoCoordinate(latitude = 45.98, longitude = 7.66),
        GeoCoordinate(latitude = 45.94, longitude = 7.87),
        GeoCoordinate(latitude = 46.25, longitude = 8.03),
        GeoCoordinate(latitude = 46.48, longitude = 8.39),
        GeoCoordinate(latitude = 46.56, longitude = 8.56),
        GeoCoordinate(latitude = 46.56, longitude = 8.80),
        GeoCoordinate(latitude = 46.50, longitude = 9.17),
        GeoCoordinate(latitude = 46.51, longitude = 9.33),
        GeoCoordinate(latitude = 46.40, longitude = 9.70),
        GeoCoordinate(latitude = 46.41, longitude = 10.02),
        GeoCoordinate(latitude = 46.83, longitude = 10.51),
        GeoCoordinate(latitude = 46.90, longitude = 11.10),
        GeoCoordinate(latitude = 47.00, longitude = 11.51),
        GeoCoordinate(latitude = 47.08, longitude = 12.19),
        GeoCoordinate(latitude = 47.07, longitude = 12.69),
        GeoCoordinate(latitude = 47.12, longitude = 13.10),
        GeoCoordinate(latitude = 47.25, longitude = 13.56),
        GeoCoordinate(latitude = 47.27, longitude = 14.07),
        GeoCoordinate(latitude = 47.45, longitude = 14.67),
        GeoCoordinate(latitude = 47.60, longitude = 15.50),
    )

    /**
     * The side and the distance to the nearest segment of the line. Distances are measured on a plane through the
     * place, with a degree of latitude as [KM_PER_DEGREE] and a degree of longitude shorter by the cosine of the
     * latitude of the place; within 100 km of the line this differs from the great circle by well under 1 km.
     * The side is the side of that nearest segment: north is to the left of a segment that runs to the east.
     */
    fun position(latitude: Double, longitude: Double): RidgePosition {
        val kmPerDegreeLongitude = KM_PER_DEGREE * cos(latitude * PI / DEGREES_PER_HALF_TURN)
        val x = longitude * kmPerDegreeLongitude
        val y = latitude * KM_PER_DEGREE
        var nearest: RidgePosition? = null
        points.zipWithNext { start, end ->
            val startX = start.longitude * kmPerDegreeLongitude
            val startY = start.latitude * KM_PER_DEGREE
            val dx = end.longitude * kmPerDegreeLongitude - startX
            val dy = end.latitude * KM_PER_DEGREE - startY
            val along = (((x - startX) * dx + (y - startY) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
            val distance = hypot(x - (startX + along * dx), y - (startY + along * dy))
            if (nearest == null || distance < requireNotNull(nearest).distanceKm) {
                val cross = dx * (y - startY) - dy * (x - startX)
                nearest = RidgePosition(if (cross >= 0.0) RidgeSide.NORTH else RidgeSide.SOUTH, distance)
            }
        }
        return requireNotNull(nearest)
    }

    /** Kilometres per degree of latitude on a sphere of 6371 km. */
    const val KM_PER_DEGREE = 111.195

    private const val DEGREES_PER_HALF_TURN = 180.0
}
