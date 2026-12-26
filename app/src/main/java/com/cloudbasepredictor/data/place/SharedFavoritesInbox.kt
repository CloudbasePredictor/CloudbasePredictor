package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The places of the last link of favorites that opened the app, until the user adds them or not, and
 * which of them are ticked. Both outlast a forecast that the user opens from the list.
 */
@SingleIn(AppScope::class)
class SharedFavoritesInbox @Inject constructor() {
    private val mutablePending = MutableStateFlow<List<SharedFavorite>?>(null)
    private val mutableSelection = MutableStateFlow(SharedFavoritesSelection())

    val pending: StateFlow<List<SharedFavorite>?> = mutablePending.asStateFlow()

    val selection: StateFlow<SharedFavoritesSelection> = mutableSelection.asStateFlow()

    /** Keeps the places of [link], all ticked; a link without places is left alone. Returns whether it had any. */
    fun receive(link: String?): Boolean {
        val places = link?.let(FavoritesShareLink::decode) ?: return false
        mutableSelection.value = SharedFavoritesSelection()
        mutablePending.value = places
        return true
    }

    fun select(selection: SharedFavoritesSelection) {
        mutableSelection.value = selection
    }

    fun clear() {
        mutablePending.value = null
        mutableSelection.value = SharedFavoritesSelection()
    }
}
