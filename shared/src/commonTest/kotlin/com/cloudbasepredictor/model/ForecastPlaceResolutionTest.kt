package com.cloudbasepredictor.model

import kotlin.test.Test
import kotlin.test.assertEquals

class ForecastPlaceResolutionTest {
    @Test
    fun resolveForecastPlace_namedLaunchLocationWithoutFavoriteKeepsLaunchName() {
        val place = PlaceLocation(
            latitude = 45.3069,
            longitude = 5.88806,
            name = "Saint Hilaire du Touvet",
        ).resolveForecastPlace(favoritePlaces = emptyList())

        assertEquals(
            SavedPlace(
                id = "place:45.3069:5.8881",
                name = "Saint Hilaire du Touvet",
                latitude = 45.3069,
                longitude = 5.88806,
                isFavorite = false,
            ),
            place,
        )
    }

    @Test
    fun resolveForecastPlace_namedLaunchLocationWithSavedFavoriteUsesFavorite() {
        val favorite = SavedPlace(
            id = "place:45.3069:5.8881",
            name = "Favorite Saint Hilaire",
            latitude = 45.3069,
            longitude = 5.88806,
            isFavorite = true,
        )

        val place = PlaceLocation(
            latitude = 45.3069,
            longitude = 5.88806,
            name = "Saint Hilaire du Touvet",
        ).resolveForecastPlace(favoritePlaces = listOf(favorite))

        assertEquals(favorite, place)
    }

    @Test
    fun resolveForecastPlace_namedLaunchLocationWithLegacyFavoriteIdUsesNearbyFavorite() {
        val favorite = SavedPlace(
            id = "favorite-saint-hilaire",
            name = "Favorite Saint Hilaire",
            latitude = 45.3069,
            longitude = 5.88806,
            isFavorite = true,
        )

        val place = PlaceLocation(
            latitude = 45.3069,
            longitude = 5.88806,
            name = "Saint Hilaire du Touvet",
        ).resolveForecastPlace(favoritePlaces = listOf(favorite))

        assertEquals(favorite, place)
    }

    @Test
    fun resolveForecastPlace_smallMoveKeepsTheFavorite() {
        val favorite = favoriteAt(47.6631, 11.5217)

        // About 150 m and 270 m north.
        assertEquals(favorite, PlaceLocation(47.66445, 11.5217).resolveForecastPlace(listOf(favorite)))
        assertEquals(
            "place:47.6655:11.5217",
            PlaceLocation(47.6655, 11.5217).resolveForecastPlace(listOf(favorite)).id,
        )
    }

    @Test
    fun resolveForecastPlace_favoriteAtThePointWinsOverANeighbor() {
        val neighbor = favoriteAt(47.6631, 11.5217)
        val exact = favoriteAt(47.6641, 11.5217)

        assertEquals(exact, PlaceLocation(47.6641, 11.5217).resolveForecastPlace(listOf(neighbor, exact)))
    }

    @Test
    fun resolveForecastPlace_nearestOfTwoFavoritesWinsInAnyOrder() {
        val farther = favoriteAt(47.6631, 11.5217)
        val nearest = favoriteAt(47.6645, 11.5217)
        // 110 m from the first, 45 m from the second.
        val location = PlaceLocation(47.6641, 11.5217)

        assertEquals(nearest, location.resolveForecastPlace(listOf(farther, nearest)))
        assertEquals(nearest, location.resolveForecastPlace(listOf(nearest, farther)))
    }

    private fun favoriteAt(latitude: Double, longitude: Double) =
        SavedPlace.fromCoordinates(latitude, longitude).copy(name = "Favorite", isFavorite = true)
}
