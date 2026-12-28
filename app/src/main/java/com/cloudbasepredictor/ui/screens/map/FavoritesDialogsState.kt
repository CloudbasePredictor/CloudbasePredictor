package com.cloudbasepredictor.ui.screens.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** Which of the [FavoritesDialogs] is open. */
@Stable
class FavoritesDialogsState internal constructor(
    isListOpen: Boolean = false,
    isManualOpen: Boolean = false,
    isStartOver: Boolean = false,
    isShareOpen: Boolean = false,
    sharedPlaceOpenedFrom: String? = null,
    seenSharedLink: Int = 0,
) {
    internal var isListOpen by mutableStateOf(isListOpen)
    internal var isManualOpen by mutableStateOf(isManualOpen)
    internal var isShareOpen by mutableStateOf(isShareOpen)

    /**
     * The back stack entry under the forecast of a place of a received link, which shows once: its list
     * waits until that entry, or the map, is on top again. Null while the list is shown.
     */
    internal var sharedPlaceOpenedFrom by mutableStateOf(sharedPlaceOpenedFrom)

    /** The number of the last received link that the list has seen; a newer one is asked at once. */
    internal var seenSharedLink by mutableIntStateOf(seenSharedLink)

    /** The list opens by itself only at the start of the app, never in the middle of the user's work. */
    internal var isStartOver by mutableStateOf(isStartOver)
        private set

    fun open() {
        isListOpen = true
        endStart()
    }

    /** The user went on: from now on only [open] shows the list. */
    fun endStart() {
        isStartOver = true
    }

    internal companion object {
        // In this order; the UI sources keep no texts of their own, so no keys either.
        val Saver: Saver<FavoritesDialogsState, Any> = listSaver(
            save = {
                listOf(
                    it.isListOpen,
                    it.isManualOpen,
                    it.isStartOver,
                    it.isShareOpen,
                    it.sharedPlaceOpenedFrom,
                    it.seenSharedLink,
                )
            },
            restore = { saved ->
                FavoritesDialogsState(
                    isListOpen = saved[0] == true,
                    isManualOpen = saved[1] == true,
                    isStartOver = saved[2] == true,
                    isShareOpen = saved[3] == true,
                    sharedPlaceOpenedFrom = saved[4] as String?,
                    seenSharedLink = saved[5] as? Int ?: 0,
                )
            },
        )
    }
}

@Composable
fun rememberFavoritesDialogsState(): FavoritesDialogsState =
    rememberSaveable(saver = FavoritesDialogsState.Saver) { FavoritesDialogsState() }
