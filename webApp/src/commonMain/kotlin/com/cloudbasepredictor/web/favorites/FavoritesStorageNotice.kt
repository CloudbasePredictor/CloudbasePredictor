package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.data.storage.KeyValueStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What there is to tell about where the favorites are stored. */
enum class StorageNotice { SAVED_IN_BROWSER, NOT_SAVED, UNREADABLE }

/**
 * Decides when to tell where the favorites are stored: once per browser, and once per page when the
 * browser does not store them. Favorites that cannot be read are told when the store finds them.
 */
class FavoritesStorageNotice(
    private val storage: KeyValueStorage,
    /** False where the Android app is of no use, see [isAppleDevice]. */
    val offersAndroidApp: Boolean,
) {
    private val mutableOpenNotice = MutableStateFlow<StorageNotice?>(null)
    val openNotice: StateFlow<StorageNotice?> = mutableOpenNotice.asStateFlow()
    private var hasToldNotSaved = false

    /** Call after each save of a favorite; [isDurable] is false when the browser did not store it. */
    fun onFavoriteSaved(isDurable: Boolean) {
        if (!isDurable) {
            onFavoriteNotStored()
        } else if (storage.getBoolean(SHOWN_KEY) != true) {
            storage.putBoolean(SHOWN_KEY, true)
            mutableOpenNotice.value = StorageNotice.SAVED_IN_BROWSER
        }
    }

    /** Call after each removal of a favorite. */
    fun onFavoriteDeleted(isDurable: Boolean) {
        if (!isDurable) onFavoriteNotStored()
    }

    /** Call when stored favorites are missing from the list because they cannot be read. */
    fun onFavoritesUnreadable() {
        mutableOpenNotice.value = StorageNotice.UNREADABLE
    }

    private fun onFavoriteNotStored() {
        if (hasToldNotSaved) return
        hasToldNotSaved = true
        mutableOpenNotice.value = StorageNotice.NOT_SAVED
    }

    fun dismiss() {
        mutableOpenNotice.value = null
    }

    private companion object {
        const val SHOWN_KEY = "favorites_storage_notice_shown"
    }
}

/** iPhone, iPad and Mac. Safari on an iPad reports a Mac by default. */
internal fun isAppleDevice(userAgent: String): Boolean =
    listOf("iPhone", "iPad", "iPod", "Macintosh").any { it in userAgent }
