package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.data.place.FavoritePlaceStore
import com.cloudbasepredictor.model.SavedPlace

/** The favorites of this browser. */
interface WebFavoritePlaceStore : FavoritePlaceStore {
    /** False once a write has failed: the favorites then last only until the page is closed. */
    val isDurable: Boolean

    /**
     * Puts the ones of [places] that are not saved yet first, in this order, in one write; the saved ones
     * stay as they are.
     */
    suspend fun addAll(places: List<SavedPlace>)
}
