@file:Suppress("FunctionNaming", "LongParameterList")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenPlatform
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** What the dialogs of a list of places do with one of its places. */
class PlaceListCallbacks(
    val onOpen: (SavedPlace) -> Unit,
    val onRename: (SavedPlace, String) -> Unit,
    val onShareLink: (SavedPlace) -> Unit,
    val onDelete: (SavedPlace) -> Unit,
)

/**
 * The dialog open above a list of places, and the place it is for: the actions of a place, renaming it,
 * the question before deleting it, or sharing all favorites. It lasts as long as the screen, also when the
 * device turns.
 */
@Stable
class PlaceListDialogs internal constructor(
    private val kind: MutableState<PlaceListDialogKind?>,
    private val placeId: MutableState<String?>,
) {
    fun showActions(place: SavedPlace) = show(PlaceListDialogKind.ACTIONS, place)

    fun showShareAll() = show(PlaceListDialogKind.SHARE_ALL, null)

    internal fun show(next: PlaceListDialogKind, place: SavedPlace?) {
        kind.value = next
        placeId.value = place?.id
    }

    internal fun close() {
        kind.value = null
    }

    internal val openKind: PlaceListDialogKind? get() = kind.value

    internal val openPlaceId: String? get() = placeId.value
}

@Composable
fun rememberPlaceListDialogs(): PlaceListDialogs {
    val kind = rememberSaveable { mutableStateOf<PlaceListDialogKind?>(null) }
    val placeId = rememberSaveable { mutableStateOf<String?>(null) }
    return remember(kind, placeId) { PlaceListDialogs(kind, placeId) }
}

/**
 * The dialog of [dialogs], for one of [places]. Renaming, deleting and sharing keep the list open; Open is
 * left to [PlaceListCallbacks.onOpen].
 */
@Composable
fun PlaceListDialogsHost(
    dialogs: PlaceListDialogs,
    places: List<SavedPlace>,
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    callbacks: PlaceListCallbacks,
    shareFavoritesDialog: (@Composable (onDismiss: () -> Unit) -> Unit)?,
) {
    val kind = dialogs.openKind
    val close = dialogs::close
    val place = places.firstOrNull { it.id == dialogs.openPlaceId }
    when {
        kind == PlaceListDialogKind.SHARE_ALL -> shareFavoritesDialog?.invoke(close)
        kind != null && place != null -> PlaceDialog(kind, place, dialogs, strings, platform, callbacks)
    }
}

@Composable
private fun PlaceDialog(
    kind: PlaceListDialogKind,
    place: SavedPlace,
    dialogs: PlaceListDialogs,
    strings: ForecastScreenStrings,
    platform: ForecastScreenPlatform,
    callbacks: PlaceListCallbacks,
) {
    val close = dialogs::close
    when (kind) {
        PlaceListDialogKind.ACTIONS -> PlaceActionsDialog(
            strings = strings,
            platform = platform,
            place = place,
            onOpen = { callbacks.onOpen(place) },
            onRename = { dialogs.show(PlaceListDialogKind.RENAME, place) },
            onShareLink = { callbacks.onShareLink(place) },
            onDelete = { dialogs.show(PlaceListDialogKind.DELETE, place) },
            onDismiss = close,
        )
        PlaceListDialogKind.RENAME -> RenamePlaceDialog(
            strings = strings,
            platform = platform,
            place = place,
            onRename = { name -> callbacks.onRename(place, name) },
            onDismiss = close,
        )
        PlaceListDialogKind.DELETE -> DeleteFavoriteDialog(
            strings = strings,
            platform = platform,
            placeName = place.name,
            onDelete = {
                callbacks.onDelete(place)
                close()
            },
            onDismiss = close,
        )
        PlaceListDialogKind.SHARE_ALL -> Unit
    }
}

enum class PlaceListDialogKind { ACTIONS, RENAME, DELETE, SHARE_ALL }

@Preview(name = "Actions of a place", showBackground = true, widthDp = 400, heightDp = 600)
@Composable
private fun PlaceListDialogsHostPreview() {
    CloudbasePredictorTheme {
        val dialogs = rememberPlaceListDialogs()
        dialogs.showActions(ForecastPreviewData.savedPlace)
        PlaceListDialogsHost(
            dialogs = dialogs,
            places = listOf(ForecastPreviewData.savedPlace),
            strings = PreviewForecastScreenStrings,
            platform = PreviewForecastScreenPlatform,
            callbacks = PlaceListCallbacks(onOpen = {}, onRename = { _, _ -> }, onShareLink = {}, onDelete = {}),
            shareFavoritesDialog = { Text("Share all") },
        )
    }
}
