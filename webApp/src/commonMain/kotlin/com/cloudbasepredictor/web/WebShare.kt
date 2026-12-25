package com.cloudbasepredictor.web

expect fun copyWebShareUrl(routeState: WebRouteState)

/** Puts [value] on the clipboard of the browser. */
expect fun copyWebText(value: String)

/** Whether the browser has a share menu of its own, as on phones. */
expect fun canShareWebLink(): Boolean

/** Opens the share menu of the browser with [url]; see [canShareWebLink]. */
expect fun shareWebLink(title: String, url: String)

/** Goes to [url] in this tab, as an `intent:` link that hands over to an app needs. */
expect fun openInThisTab(url: String)
