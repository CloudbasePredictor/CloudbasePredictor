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
    internal var hasOpenedAtStart: Boolean = false,
) {
    internal var isListOpen by mutableStateOf(isListOpen)
    internal var isManualOpen by mutableStateOf(isManualOpen)

    fun open() {
        isListOpen = true
    }

    internal companion object {
        val Saver: Saver<FavoritesDialogsState, Any> = listSaver(
            save = { listOf(it.isListOpen, it.isManualOpen, it.hasOpenedAtStart) },
            restore = { (isListOpen, isManualOpen, hasOpened) ->
                FavoritesDialogsState(isListOpen, isManualOpen, hasOpened)
            },
        )
    }
}

@Composable
fun rememberFavoritesDialogsState(): FavoritesDialogsState =
    rememberSaveable(saver = FavoritesDialogsState.Saver) { FavoritesDialogsState() }
