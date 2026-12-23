package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.data.place.FavoritePlaceStore

/** The favorites of this browser. */
interface WebFavoritePlaceStore : FavoritePlaceStore {
    /** False once a write has failed: the favorites then last only until the page is closed. */
    val isDurable: Boolean
}
