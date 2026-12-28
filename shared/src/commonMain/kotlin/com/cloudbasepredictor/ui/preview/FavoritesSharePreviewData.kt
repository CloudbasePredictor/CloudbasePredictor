@file:Suppress("FunctionNaming", "MagicNumber")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.model.planFavoritesImport
import com.cloudbasepredictor.ui.favorites.FavoritesShareStrings
import com.cloudbasepredictor.ui.favorites.LinkCopyAction
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** The favorites of one pilot as they travel by link to another device, for the previews. */
object FavoritesSharePreviewData {
    val strings = FavoritesShareStrings(
        shareFavorites = "Share favorites",
        shareNote = "Send the link to your other device or to another pilot. " +
            "It holds the names and coordinates of your favorites.",
        shareLink = "Share link",
        showQrCode = "Show QR code",
        hideQrCode = "Hide QR code",
        qrCodeNote = "Scan it with the camera of another phone.",
        qrCodeTooLarge = "Too many places for a QR code. Share the link instead.",
        qrCodeContentDescription = "QR code of the link",
        addFavorites = "Add favorites",
        fromLink = "Places from a link",
        addSelected = "Add selected (%s)",
        addPlace = "Add %s",
        showForecast = "Show forecast",
        alreadySaved = "Already saved",
        allAlreadySaved = "All places of this link are saved already.",
        incompleteLink = "This link is incomplete, so nothing was added. Ask for the link again.",
        close = "Close",
        cancel = "Cancel",
    )

    val copyAction = LinkCopyAction(
        label = "Copy link",
        copiedMessage = "Link copied",
        failedMessage = "Could not copy the link.",
        onCopy = { onResult -> onResult(true) },
    )

    val link: String = FavoritesShareLink.toUrl(ForecastPreviewData.favoritePlaces)

    private val linkedPlaces = listOf(
        SharedFavorite("Interlaken", 46.5582, 7.8354),
        SharedFavorite("Pilatus Kulm", 46.9792, 8.2555),
        SharedFavorite("Rigi Kulm", 47.0549, 8.4862),
        SharedFavorite("Stanserhorn", 46.9313, 8.3473),
    )

    val importPlan = planFavoritesImport(saved = ForecastPreviewData.favoritePlaces, incoming = linkedPlaces)

    /** The same link on a device without favorites. */
    val importPlanWithoutFavorites = planFavoritesImport(saved = emptyList(), incoming = linkedPlaces)

    /** Every new place ticked, as the dialog opens. */
    val allTicked = SharedFavoritesSelection()

    /** Rigi Kulm taken off, the other new places still ticked. */
    val selection = SharedFavoritesSelection().toggled(linkedPlaces[2])

    /** What a link that a messenger cut short gives. */
    val incompleteImportPlan = planFavoritesImport(saved = ForecastPreviewData.favoritePlaces, incoming = emptyList())
}

@Preview
@Composable
private fun FavoritesSharePreviewDataPreview() {
    CloudbasePredictorTheme { Text(FavoritesSharePreviewData.link) }
}
