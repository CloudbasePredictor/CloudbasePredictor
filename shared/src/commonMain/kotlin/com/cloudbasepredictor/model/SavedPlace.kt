package com.cloudbasepredictor.model

import com.cloudbasepredictor.util.toFixedDecimalString

data class SavedPlace(
    val id: String,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val isFavorite: Boolean = false,
) {
    /**
     * Returns true if the given coordinates are within ~200 m of this place.
     * Uses a fast equi-rectangular approximation suitable for short distances.
     */
    fun isNearby(lat: Double, lon: Double, thresholdMeters: Double = 200.0): Boolean =
        distanceMetersTo(lat, lon) <= thresholdMeters

    internal fun distanceMetersTo(lat: Double, lon: Double): Double =
        globeDistanceMeters(latitude, longitude, lat, lon)

    companion object {
        fun fromCoordinates(
            latitude: Double,
            longitude: Double,
        ): SavedPlace {
            val normalizedLatitude = latitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)
            val normalizedLongitude = longitude.toFixedDecimalString(COORDINATE_DECIMAL_PLACES)
            val displayName = "$normalizedLatitude, $normalizedLongitude"

            return SavedPlace(
                id = "place:$normalizedLatitude:$normalizedLongitude",
                name = displayName,
                latitude = latitude,
                longitude = longitude,
            )
        }

        private const val COORDINATE_DECIMAL_PLACES = 4
    }
}

/**
 * This place as [favorites] know it now: the favorite under its current name, and a favorite that was deleted
 * meanwhile as the plain point.
 */
fun SavedPlace.asSavedIn(favorites: List<SavedPlace>): SavedPlace =
    favorites.firstOrNull { it.id == id }
        ?: if (isFavorite) SavedPlace.fromCoordinates(latitude, longitude) else this

/** The place closest to the given coordinates among those within ~200 m of them. */
fun List<SavedPlace>.nearestWithinReach(latitude: Double, longitude: Double): SavedPlace? =
    filter { it.isNearby(latitude, longitude) }.minByOrNull { it.distanceMetersTo(latitude, longitude) }
