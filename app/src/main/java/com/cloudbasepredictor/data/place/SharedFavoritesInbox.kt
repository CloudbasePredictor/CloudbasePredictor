package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.SharedFavorite
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The places of the last link of favorites that opened the app, until the user adds them or not. */
@SingleIn(AppScope::class)
class SharedFavoritesInbox @Inject constructor() {
    private val mutablePending = MutableStateFlow<List<SharedFavorite>?>(null)

    val pending: StateFlow<List<SharedFavorite>?> = mutablePending.asStateFlow()

    /** Keeps the places of [link]; a link without places is left alone. Returns whether it had any. */
    fun receive(link: String?): Boolean {
        val places = link?.let(FavoritesShareLink::decode) ?: return false
        mutablePending.value = places
        return true
    }

    fun clear() {
        mutablePending.value = null
    }
}
