package com.cloudbasepredictor.web.favorites

import com.cloudbasepredictor.data.storage.KeyValueStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Decides when to tell, once per browser, where the favorites are stored. */
class FavoritesStorageNotice(
    private val storage: KeyValueStorage,
    /** False where the Android app is of no use, see [isAppleDevice]. */
    val offersAndroidApp: Boolean,
) {
    private val mutableIsOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = mutableIsOpen.asStateFlow()

    /** Call after each save of a favorite; [isDurable] is false when the browser did not store it. */
    fun onFavoriteSaved(isDurable: Boolean) {
        if (!isDurable || storage.getBoolean(SHOWN_KEY) == true) return
        storage.putBoolean(SHOWN_KEY, true)
        mutableIsOpen.value = true
    }

    fun dismiss() {
        mutableIsOpen.value = false
    }

    private companion object {
        const val SHOWN_KEY = "favorites_storage_notice_shown"
    }
}

/** iPhone, iPad and Mac. Safari on an iPad reports a Mac by default. */
internal fun isAppleDevice(userAgent: String): Boolean =
    listOf("iPhone", "iPad", "iPod", "Macintosh").any { it in userAgent }
