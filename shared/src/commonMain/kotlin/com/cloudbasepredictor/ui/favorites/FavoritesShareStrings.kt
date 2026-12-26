package com.cloudbasepredictor.ui.favorites

/**
 * The texts of [ShareFavoritesDialog] and [AddSharedFavoritesDialog], from the resources on Android and
 * from the web strings in the browser. [addSelected] and [addPlace] carry one `%s`.
 */
data class FavoritesShareStrings(
    /** The title of the window and the button that opens it. */
    val shareFavorites: String,
    val shareNote: String,
    val shareLink: String,
    val showQrCode: String,
    val hideQrCode: String,
    val qrCodeNote: String,
    val qrCodeTooLarge: String,
    val qrCodeContentDescription: String,
    val addFavorites: String,
    val fromLink: String,
    /** `%s` is the number of ticked places. */
    val addSelected: String,
    /** The check box of one place; `%s` is its name. */
    val addPlace: String,
    /** What a tap on the name of a place does: it opens the forecast once, without saving the place. */
    val showForecast: String,
    /** Above the places of the link that are saved already. */
    val alreadySaved: String,
    val allAlreadySaved: String,
    /** Shown instead of the places when a link was cut short. */
    val incompleteLink: String,
    val close: String,
    val cancel: String,
)

/** Copies the link where the platform has no share menu of its own: [label] on the button, then [copiedMessage]. */
class LinkCopyAction(
    val label: String,
    val copiedMessage: String,
    val onCopy: () -> Unit,
)
