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
) {
    internal var isListOpen by mutableStateOf(isListOpen)
    internal var isManualOpen by mutableStateOf(isManualOpen)
    internal var isShareOpen by mutableStateOf(isShareOpen)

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
            save = { listOf(it.isListOpen, it.isManualOpen, it.isStartOver, it.isShareOpen) },
            restore = { saved ->
                val (isListOpen, isManualOpen, isStartOver) = saved
                FavoritesDialogsState(isListOpen, isManualOpen, isStartOver, isShareOpen = saved.last())
            },
        )
    }
}

@Composable
fun rememberFavoritesDialogsState(): FavoritesDialogsState =
    rememberSaveable(saver = FavoritesDialogsState.Saver) { FavoritesDialogsState() }
