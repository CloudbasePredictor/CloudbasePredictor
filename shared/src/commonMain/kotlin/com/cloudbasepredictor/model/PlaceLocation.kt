package com.cloudbasepredictor.model

import com.cloudbasepredictor.util.toFixedDecimalString

data class PlaceLocation(
    val latitude: Double,
    val longitude: Double,
    val name: String? = null,
) {
    fun toRouteValue(): String {
        return "${latitude.toFixedDecimalString(ROUTE_DECIMAL_PLACES)}," +
            longitude.toFixedDecimalString(ROUTE_DECIMAL_PLACES)
    }

    fun toSavedPlace(): SavedPlace {
        val coordinatePlace = SavedPlace.fromCoordinates(
            latitude = latitude,
            longitude = longitude,
        )
        val routeName = name?.trim()?.takeIf { it.isNotEmpty() }
        return if (routeName != null) {
            coordinatePlace.copy(name = routeName)
        } else {
            coordinatePlace
        }
    }

    companion object {
        private const val ROUTE_DECIMAL_PLACES = 6

        fun fromSavedPlace(place: SavedPlace): PlaceLocation {
            return PlaceLocation(
                latitude = place.latitude,
                longitude = place.longitude,
            )
        }

        fun fromRouteValue(value: String): PlaceLocation? {
            val parts = value.split(',')
            if (parts.size != 2) return null

            val latitude = parts[0].toDoubleOrNull() ?: return null
            val longitude = parts[1].toDoubleOrNull() ?: return null
            if (!latitude.isFinite() || latitude !in -90.0..90.0) return null
            if (!longitude.isFinite() || longitude !in -180.0..180.0) return null

            return PlaceLocation(latitude = latitude, longitude = longitude)
        }
    }
}

/**
 * The place a forecast at this location belongs to: the favorite saved there, else the nearest
 * favorite within ~200 m, so a small move of the map keeps its name and star, else the location itself.
 */
fun PlaceLocation.resolveForecastPlace(favoritePlaces: List<SavedPlace>): SavedPlace {
    val routePlace = toSavedPlace()
    return favoritePlaces.firstOrNull { it.id == routePlace.id }
        ?: favoritePlaces.nearestWithinReach(latitude, longitude)
        ?: routePlace
}
