package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.normalizedLongitude
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Geographic bounding box used to query paragliding launch sites, normalized to a stable grid so
 * repeated map interactions reuse the same tile selection. Used by the Android and web maps.
 *
 * A box over the 180th meridian goes on beyond it: [west] is within -180 to 180, [east] can be above 180.
 */
data class LaunchSiteBounds(
    val north: Double,
    val south: Double,
    val west: Double,
    val east: Double,
) {
    /**
     * Stable, platform-independent key built from integer grid indices. Avoids locale-sensitive
     * string formatting so the same normalized box maps to the same key on every platform.
     */
    val key: String
        get() = "${gridIndex(south)}:${gridIndex(west)}:${gridIndex(north)}:${gridIndex(east)}"

    val latitudeSpan: Double
        get() = north - south

    val longitudeSpan: Double
        get() = east - west

    fun isValid(): Boolean {
        return north.isFinite() &&
            south.isFinite() &&
            west.isFinite() &&
            east.isFinite() &&
            north in MIN_LATITUDE..MAX_LATITUDE &&
            south in MIN_LATITUDE..MAX_LATITUDE &&
            west in MIN_LONGITUDE..MAX_LONGITUDE &&
            north > south &&
            east > west &&
            longitudeSpan <= FULL_TURN_DEGREES
    }

    /** True when the point lies inside this box (inclusive). Used for exact viewport filtering. */
    fun contains(latitude: Double, longitude: Double): Boolean {
        return latitude in south..north && (longitude in west..east || longitude + FULL_TURN_DEGREES in west..east)
    }

    /** True when this box overlaps [other]. Used to pick snapshot tiles that touch the viewport. */
    fun intersects(other: LaunchSiteBounds): Boolean {
        val longitudesOverlap = listOf(-FULL_TURN_DEGREES, 0.0, FULL_TURN_DEGREES)
            .any { turn -> west <= other.east + turn && east >= other.west + turn }
        val latitudesOverlap = south <= other.north && north >= other.south
        return longitudesOverlap && latitudesOverlap
    }

    companion object {
        private const val GRID_SIZE_DEGREES = 0.25
        private const val MAX_QUERY_SPAN_DEGREES = 4.0
        private const val MIN_LATITUDE = -90.0
        private const val MAX_LATITUDE = 90.0
        private const val MIN_LONGITUDE = -180.0
        private const val MAX_LONGITUDE = 180.0
        private const val FULL_TURN_DEGREES = 360.0
        const val MIN_MAP_ZOOM = 7.5

        private fun gridIndex(value: Double): Int = (value / GRID_SIZE_DEGREES).roundToInt()

        /** The box between these edges, whose longitudes may count on over the 180th meridian. */
        fun around(north: Double, south: Double, west: Double, east: Double): LaunchSiteBounds {
            val normalizedWest = normalizedLongitude(west)
            return LaunchSiteBounds(
                north = north.coerceIn(MIN_LATITUDE, MAX_LATITUDE),
                south = south.coerceIn(MIN_LATITUDE, MAX_LATITUDE),
                west = normalizedWest,
                east = east + (normalizedWest - west),
            )
        }

        fun normalizedForMap(
            north: Double,
            south: Double,
            west: Double,
            east: Double,
            zoom: Double,
        ): LaunchSiteBounds? {
            val raw = around(north = north, south = south, west = west, east = east)
            val withinBudget = raw.isValid() &&
                raw.latitudeSpan <= MAX_QUERY_SPAN_DEGREES &&
                raw.longitudeSpan <= MAX_QUERY_SPAN_DEGREES
            if (zoom < MIN_MAP_ZOOM || !withinBudget) return null

            val normalized = LaunchSiteBounds(
                south = floor(raw.south / GRID_SIZE_DEGREES) * GRID_SIZE_DEGREES,
                north = ceil(raw.north / GRID_SIZE_DEGREES) * GRID_SIZE_DEGREES,
                west = floor(raw.west / GRID_SIZE_DEGREES) * GRID_SIZE_DEGREES,
                east = ceil(raw.east / GRID_SIZE_DEGREES) * GRID_SIZE_DEGREES,
            )
            return normalized.takeIf { it.isValid() }
        }
    }
}
