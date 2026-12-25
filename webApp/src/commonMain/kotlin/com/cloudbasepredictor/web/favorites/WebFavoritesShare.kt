@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.favorites

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.place.FavoritePlaceStore
import com.cloudbasepredictor.model.FavoritesImportPlan
import com.cloudbasepredictor.model.FavoritesShareLink
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.planFavoritesImport
import com.cloudbasepredictor.ui.favorites.AddSharedFavoritesDialog
import com.cloudbasepredictor.ui.favorites.LinkCopyAction
import com.cloudbasepredictor.ui.favorites.ShareFavoritesDialog
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.canShareWebLink
import com.cloudbasepredictor.web.copyWebText
import com.cloudbasepredictor.web.forecast.WebForecastScreenPlatform
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.openInThisTab
import com.cloudbasepredictor.web.preview.WebDestinationPreviewData
import com.cloudbasepredictor.web.shareWebLink

/** The link of [favorites]: copied, or given to the share menu of a phone's browser, and as a QR code. */
@Composable
internal fun WebShareFavoritesDialog(
    favorites: List<SavedPlace>,
    onDismiss: () -> Unit,
    canShare: Boolean = canShareWebLink(),
) {
    val strings = LocalWebStrings.current.favoritesShare
    val link = FavoritesShareLink.toUrl(favorites)
    ShareFavoritesDialog(
        strings = strings.share,
        platform = WebForecastScreenPlatform,
        link = link,
        onShareLink = { shareWebLink(strings.share.shareFavorites, link) }.takeIf { canShare },
        copyAction = LinkCopyAction(strings.copyLink, strings.linkCopied) { copyWebText(link) },
        onDismiss = onDismiss,
    )
}

/** The places of the link of favorites that opened the page, until the user adds them or not. */
@Stable
internal class IncomingFavoritesState(places: List<SharedFavorite>?) {
    var places by mutableStateOf(places)
        private set

    fun close() {
        places = null
    }
}

/** Asks about the places of [state] once [store] is read, which the shown [favoritePlaces] follow. */
@Composable
internal fun IncomingFavoritesDialog(
    state: IncomingFavoritesState,
    store: FavoritePlaceStore,
    favoritePlaces: List<SavedPlace>,
    offersAndroidApp: Boolean,
    onAdd: (List<SharedFavorite>) -> Unit,
) {
    val incoming = state.places ?: return
    val plan by produceState<FavoritesImportPlan?>(null, incoming, favoritePlaces) {
        value = planFavoritesImport(saved = store.readAll(), incoming = incoming)
    }
    plan?.let { WebAddSharedFavoritesDialog(it, incoming, offersAndroidApp, onAdd, onDismiss = state::close) }
}

/** Adds [places] of a link; the favorites already saved stay as they are. */
internal suspend fun FavoritePlaceStore.addShared(places: List<SharedFavorite>) {
    places.forEach { upsert(it.toSavedPlace()) }
}

/**
 * Asks before the places of a received link become favorites in this browser. On an Android phone
 * it offers to hand the link to the app instead, which keeps them better.
 */
@Composable
internal fun WebAddSharedFavoritesDialog(
    plan: FavoritesImportPlan,
    incoming: List<SharedFavorite>,
    offersAndroidApp: Boolean,
    onAdd: (List<SharedFavorite>) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalWebStrings.current.favoritesShare
    val openInApp: @Composable () -> Unit = {
        TextButton(
            onClick = {
                openInThisTab(androidAppIntentUrl(incoming))
                onDismiss()
            },
        ) {
            Text(strings.openInAndroidApp)
        }
    }
    AddSharedFavoritesDialog(
        strings = strings.share,
        platform = WebForecastScreenPlatform,
        plan = plan,
        onAdd = onAdd,
        onDismiss = onDismiss,
        extraAction = openInApp.takeIf { offersAndroidApp },
    )
}

/**
 * Opens the app with the places, or the page of the app where it is missing. Chrome reads `intent:`
 * links; the places go into the query, as `#` starts the intent's own part.
 */
internal fun androidAppIntentUrl(places: List<SharedFavorite>): String {
    val payload = FavoritesShareLink.encodePayload(places.map(SharedFavorite::toSavedPlace))
    val path = FavoritesShareLink.URL_PREFIX.removePrefix("https://")
    return "intent://$path?${FavoritesShareLink.QUERY_PARAMETER}=$payload" +
        "#Intent;scheme=https;package=$ANDROID_PACKAGE;" +
        "S.browser_fallback_url=${ANDROID_APP_PAGE_URL.encodeForIntentExtra()};end"
}

/** Phones and tablets with Android, where the app can be installed. */
internal fun isAndroidDevice(userAgent: String): Boolean = "Android" in userAgent

private fun String.encodeForIntentExtra(): String = buildString {
    this@encodeForIntentExtra.encodeToByteArray().forEach { byte ->
        val code = byte.toInt() and BYTE_MASK
        val char = code.toChar()
        if (char.isLetterOrDigit() && code < ASCII_LIMIT || char in "-_.") {
            append(char)
        } else {
            append('%').append(code.toString(HEX_RADIX).uppercase().padStart(2, '0'))
        }
    }
}

private const val ANDROID_PACKAGE = "com.cloudbasepredictor"
private const val ANDROID_APP_PAGE_URL = "https://cloudbasepredictor.github.io/landing/#install"
private const val BYTE_MASK = 0xFF
private const val ASCII_LIMIT = 0x80
private const val HEX_RADIX = 16

@Preview(name = "Share favorites", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WebShareFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        WebShareFavoritesDialog(
            favorites = WebDestinationPreviewData.favoritePlaces,
            onDismiss = {},
            canShare = false,
        )
    }
}

@Preview(name = "Add shared favorites", showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun WebAddSharedFavoritesDialogPreview() {
    CloudbasePredictorTheme {
        WebAddSharedFavoritesDialog(
            plan = WebDestinationPreviewData.sharedFavoritesImport,
            incoming = WebDestinationPreviewData.sharedFavoritesImport.newPlaces,
            offersAndroidApp = true,
            onAdd = {},
            onDismiss = {},
        )
    }
}
