package com.cloudbasepredictor.web

/** Puts the link to [routeState] on the clipboard, see [copyWebText]. */
expect fun copyWebShareUrl(routeState: WebRouteState, onResult: (isCopied: Boolean) -> Unit)

/** Puts [value] on the clipboard of the browser; [onResult] hears whether the browser accepted it. */
expect fun copyWebText(value: String, onResult: (isCopied: Boolean) -> Unit)

/** Whether the browser has a share menu of its own, as on phones. */
expect fun canShareWebLink(): Boolean

/** Opens the share menu of the browser with [url]; see [canShareWebLink]. */
expect fun shareWebLink(title: String, url: String)

/** Goes to [url] in this tab, as an `intent:` link that hands over to an app needs. */
expect fun openInThisTab(url: String)
