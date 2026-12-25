package com.cloudbasepredictor.ui.favorites

/**
 * The texts of [ShareFavoritesDialog] and [AddSharedFavoritesDialog], from the resources on Android and
 * from the web strings in the browser. [addCount] and [alreadySaved] carry one `%s`.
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
    /** `%s` is the number of places. */
    val addCount: String,
    /** `%s` is the list of names. */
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
