package com.cloudbasepredictor.ui.screens.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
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
    isSharedPlaceOpen: Boolean = false,
) {
    internal var isListOpen by mutableStateOf(isListOpen)
    internal var isManualOpen by mutableStateOf(isManualOpen)
    internal var isShareOpen by mutableStateOf(isShareOpen)

    /** A place of a received link shows its forecast once; its list waits until the map is back. */
    internal var isSharedPlaceOpen by mutableStateOf(isSharedPlaceOpen)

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
        val Saver: Saver<FavoritesDialogsState, Any> = listSaver(
            save = { listOf(it.isListOpen, it.isManualOpen, it.isStartOver, it.isShareOpen, it.isSharedPlaceOpen) },
            restore = { saved ->
                FavoritesDialogsState(
                    isListOpen = saved[0],
                    isManualOpen = saved[1],
                    isStartOver = saved[2],
                    isShareOpen = saved[3],
                    isSharedPlaceOpen = saved[4],
                )
            },
        )
    }
}

@Composable
fun rememberFavoritesDialogsState(): FavoritesDialogsState =
    rememberSaveable(saver = FavoritesDialogsState.Saver) { FavoritesDialogsState() }
