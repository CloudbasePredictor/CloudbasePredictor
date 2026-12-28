package com.cloudbasepredictor.web.forecast

import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import kotlin.test.Test
import kotlin.test.assertEquals

class WebForecastPlaceTest {
    private val brauneck = PlaceLocation(47.66, 11.52, "Brauneck")
    private val renamed = brauneck.toSavedPlace().copy(name = "Brauneck Nord", isFavorite = true)

    @Test
    fun selectedFavorite_takesTheNameItWasRenamedTo() {
        assertEquals(brauneck.copy(name = "Brauneck Nord"), brauneck.withFavoriteName(listOf(renamed)))
    }

    @Test
    fun placeWithoutAFavoriteOfItsOwn_keepsItsName() {
        val neighbour = brauneck.copy(latitude = 47.661)

        assertEquals(brauneck, brauneck.withFavoriteName(emptyList()))
        assertEquals(neighbour, neighbour.withFavoriteName(listOf(renamed)))
    }
}
