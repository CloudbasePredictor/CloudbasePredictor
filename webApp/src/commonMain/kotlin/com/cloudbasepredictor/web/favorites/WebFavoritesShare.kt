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
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.model.SharedFavorite
import com.cloudbasepredictor.model.SharedFavoritesSelection
import com.cloudbasepredictor.model.planFavoritesImport
import com.cloudbasepredictor.ui.favorites.AddSharedFavoritesDialog
import com.cloudbasepredictor.ui.favorites.LinkCopyAction
import com.cloudbasepredictor.ui.favorites.ShareFavoritesDialog
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.WebDestination
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.canShareWebLink
import com.cloudbasepredictor.web.copyWebText
import com.cloudbasepredictor.web.forecast.WebForecastScreenPlatform
import com.cloudbasepredictor.web.isRouteNavigation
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
        copyAction = LinkCopyAction(strings.copyLink, strings.linkCopied, strings.linkNotCopied) { onResult ->
            copyWebText(link, onResult)
        },
        onDismiss = onDismiss,
    )
}

/**
 * The places of the link of favorites that opened the page, until the user adds them or not, and which
 * of them are ticked. While the forecast of one of them is open, the list waits for the way back.
 */
@Stable
internal class IncomingFavoritesState(places: List<SharedFavorite>?) {
    var places by mutableStateOf(places)
        private set

    var selection by mutableStateOf(SharedFavoritesSelection())

    /** The page that a place of the link was opened from; null while the list is shown. */
    private var openedFrom by mutableStateOf<WebRouteState?>(null)

    /** Whether the list is up: there are places, and none of them shows its forecast. */
    val isAsking: Boolean get() = places != null && openedFrom == null

    /** A place of the link shows its forecast once, opened from [route]. */
    fun openPlace(route: WebRouteState) {
        openedFrom = route
    }

    /**
     * The list comes back once [route] has left the forecast of the place: Back to the page it was opened
     * from, or to the map alone. A forecast that follows the map, or another day, keeps it away.
     */
    fun onRoute(route: WebRouteState) {
        val from = openedFrom ?: return
        val isBack = !isRouteNavigation(from, route) ||
            route.destination == WebDestination.Map || route.location == null
        if (isBack) openedFrom = null
    }

    fun close() {
        places = null
        openedFrom = null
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
    onOpenPlace: (PlaceLocation) -> Unit,
) {
    val incoming = state.places ?: return
    val plan by produceState<FavoritesImportPlan?>(null, incoming, favoritePlaces) {
        value = planFavoritesImport(saved = store.readAll(), incoming = incoming)
    }
    plan?.let {
        WebAddSharedFavoritesDialog(
            plan = it,
            incoming = incoming,
            selection = state.selection,
            onSelectionChange = { selection -> state.selection = selection },
            offersAndroidApp = offersAndroidApp,
            onAdd = onAdd,
            onOpenPlace = onOpenPlace,
            onDismiss = state::close,
        )
    }
}

/** Adds [places] of a link, first in the list and in the order of the link; the favorites already saved stay. */
internal suspend fun WebFavoritePlaceStore.addShared(places: List<SharedFavorite>) {
    addAll(places.map(SharedFavorite::toSavedPlace))
}

/**
 * Asks before the places of a received link become favorites in this browser. On an Android phone
 * it offers to hand the link to the app instead, which keeps them better.
 */
@Composable
internal fun WebAddSharedFavoritesDialog(
    plan: FavoritesImportPlan,
    incoming: List<SharedFavorite>,
    selection: SharedFavoritesSelection,
    onSelectionChange: (SharedFavoritesSelection) -> Unit,
    offersAndroidApp: Boolean,
    onAdd: (List<SharedFavorite>) -> Unit,
    onOpenPlace: (PlaceLocation) -> Unit,
    onDismiss: () -> Unit,
) {
    val webStrings = LocalWebStrings.current
    val strings = webStrings.favoritesShare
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
        // The browser hears of no check box state: the name carries it, as on the other choices here.
        strings = strings.share.copy(
            selectedState = webStrings.stateSelected,
            notSelectedState = webStrings.stateNotSelected,
        ),
        platform = WebForecastScreenPlatform,
        plan = plan,
        selection = selection,
        onSelectionChange = onSelectionChange,
        onAdd = onAdd,
        onOpenPlace = onOpenPlace,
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
            selection = WebDestinationPreviewData.sharedFavoritesSelection,
            onSelectionChange = {},
            offersAndroidApp = true,
            onAdd = {},
            onOpenPlace = {},
            onDismiss = {},
        )
    }
}
