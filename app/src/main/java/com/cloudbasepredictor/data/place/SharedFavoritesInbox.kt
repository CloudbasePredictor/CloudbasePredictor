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
    private val mutableReceived = MutableStateFlow(0)

    val pending: StateFlow<List<SharedFavorite>?> = mutablePending.asStateFlow()

    val selection: StateFlow<SharedFavoritesSelection> = mutableSelection.asStateFlow()

    /** How many links have come in: a new one replaces the pending one and is asked at once. */
    val received: StateFlow<Int> = mutableReceived.asStateFlow()

    /** Keeps the places of [link], all ticked; a link without places is left alone. Returns whether it had any. */
    fun receive(link: String?): Boolean {
        val places = link?.let(FavoritesShareLink::decode) ?: return false
        mutableSelection.value = SharedFavoritesSelection()
        mutablePending.value = places
        mutableReceived.value += 1
        return true
    }

    /**
     * The pending places and the ones taken off, for the saved state of the activity, so that they outlast
     * the process; null without places, or for a link too long to keep there.
     */
    fun toSaved(): SavedSharedLink? {
        val places = mutablePending.value?.takeIf { it.isNotEmpty() } ?: return null
        val payload = FavoritesShareLink.encodePayload(places.map(SharedFavorite::toSavedPlace))
        val selection = mutableSelection.value
        return SavedSharedLink(payload, places.indices.filterNot { selection.isTicked(places[it]) }.toIntArray())
            .takeIf { payload.length <= MAX_SAVED_PAYLOAD_LENGTH }
    }

    /**
     * Counts on from [count] links of the process before, kept in the saved state with [received], so that
     * a link that comes in now counts as newer than any that the pages have seen.
     */
    fun restoreReceived(count: Int) {
        mutableReceived.value += count
    }

    /** Brings back what [toSaved] kept, after the process was ended; places that came in since stay. */
    fun restore(saved: SavedSharedLink) {
        if (mutablePending.value != null) return
        val places = FavoritesShareLink.decodePayload(saved.payload)?.takeIf { it.isNotEmpty() } ?: return
        mutableSelection.value = saved.unticked.toList().mapNotNull(places::getOrNull)
            .fold(SharedFavoritesSelection()) { selection, place -> selection.toggled(place) }
        mutablePending.value = places
    }

    fun select(selection: SharedFavoritesSelection) {
        mutableSelection.value = selection
    }

    fun clear() {
        mutablePending.value = null
        mutableSelection.value = SharedFavoritesSelection()
    }
}

/** What [SharedFavoritesInbox.toSaved] keeps: the places as after `#` of a link, and the indices of those taken off. */
class SavedSharedLink(val payload: String, val unticked: IntArray)

/** Far below the size that the saved state of an activity can carry: some 100 places with long names. */
private const val MAX_SAVED_PAYLOAD_LENGTH = 20_000
