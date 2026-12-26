@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.map

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.R
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.ui.favorites.AddSharedFavoritesDialog
import com.cloudbasepredictor.ui.favorites.FavoritesShareStrings
import com.cloudbasepredictor.ui.favorites.ShareFavoritesDialog
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.forecast.AndroidForecastScreenPlatform
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import timber.log.Timber

/** The link of [favorites] for the system share sheet, with the QR code of it on request. */
@Composable
internal fun AndroidShareFavoritesDialog(
    favorites: List<SavedPlace>,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val strings = favoritesShareStrings()
    val link = FavoritesShareLink.toUrl(favorites)
    ShareFavoritesDialog(
        strings = strings,
        platform = AndroidForecastScreenPlatform,
        link = link,
        onShareLink = { context.shareFavoritesLink(link, strings.shareFavorites) },
        copyAction = null,
        onDismiss = onDismiss,
    )
}

/** Asks before the ticked places of a received link become favorites; a place's name opens its forecast once. */
@Composable
internal fun AndroidAddSharedFavoritesDialog(
    plan: FavoritesImportPlan,
    selection: SharedFavoritesSelection,
    onSelectionChange: (SharedFavoritesSelection) -> Unit,
    onAdd: (List<SharedFavorite>) -> Unit,
    onOpenPlace: (PlaceLocation) -> Unit,
    onDismiss: () -> Unit,
) {
    AddSharedFavoritesDialog(
        strings = favoritesShareStrings(),
        platform = AndroidForecastScreenPlatform,
        plan = plan,
        selection = selection,
        onSelectionChange = onSelectionChange,
        onAdd = onAdd,
        onOpenPlace = onOpenPlace,
        onDismiss = onDismiss,
    )
}

@Composable
private fun favoritesShareStrings() = FavoritesShareStrings(
    shareFavorites = stringResource(R.string.favorites_share_title),
    shareNote = stringResource(R.string.favorites_share_note),
    shareLink = stringResource(R.string.action_share_link),
    showQrCode = stringResource(R.string.favorites_show_qr_code),
    hideQrCode = stringResource(R.string.favorites_hide_qr_code),
    qrCodeNote = stringResource(R.string.favorites_qr_code_note),
    qrCodeTooLarge = stringResource(R.string.favorites_qr_code_too_large),
    qrCodeContentDescription = stringResource(R.string.cd_favorites_qr_code),
    addFavorites = stringResource(R.string.dialog_title_add_shared_favorites),
    fromLink = stringResource(R.string.favorites_from_link),
    addSelected = stringResource(R.string.action_add_shared_favorites),
    addPlace = stringResource(R.string.cd_add_shared_favorite),
    showForecast = stringResource(R.string.action_show_forecast),
    alreadySaved = stringResource(R.string.favorites_already_saved),
    allAlreadySaved = stringResource(R.string.favorites_all_already_saved),
    incompleteLink = stringResource(R.string.favorites_link_incomplete),
    close = stringResource(R.string.action_close),
    cancel = stringResource(R.string.action_cancel),
)

private fun Context.shareFavoritesLink(link: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, link)
    try {
        startActivity(Intent.createChooser(send, title))
    } catch (error: ActivityNotFoundException) {
        Timber.w(error, "No app can share the favorites link")
    }
}

@Preview(showBackground = true)
@Composable
private fun AndroidShareFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        AndroidShareFavoritesDialog(favorites = PreviewData.favoritePlaces, onDismiss = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun AndroidAddSharedFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        AndroidAddSharedFavoritesDialog(
            plan = PreviewData.sharedFavoritesImport,
            selection = PreviewData.sharedFavoritesSelection,
            onSelectionChange = {},
            onAdd = {},
            onOpenPlace = {},
            onDismiss = {},
        )
    }
}
