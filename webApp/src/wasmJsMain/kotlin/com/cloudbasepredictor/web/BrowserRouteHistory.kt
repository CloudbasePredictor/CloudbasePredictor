@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:Suppress("TooGenericExceptionCaught")

package com.cloudbasepredictor.web

import kotlinx.browser.window

/**
 * Writes the route into the address bar. Safari throws after 100 history calls in 10 seconds, which
 * moving the hour slider back and forth can reach, and an uncaught error there stops the whole app.
 */
internal class BrowserRouteHistory {
    private var pendingReplace: Int? = null

    /** The routes that the browser has refused so far, by the address that their entry still has. */
    private val refusedRoutes = mutableMapOf<String, WebRouteState>()

    /** Adds an entry for a new page of the app. */
    fun push(route: WebRouteState) {
        cancelPendingReplace()
        val fragment = WebRouteStateCodec.encodeFragment(route)
        try {
            window.history.pushState(OPENED_BY_APP.toJsString(), "", fragment)
        } catch (_: Throwable) {
            window.location.hash = fragment
        }
    }

    /** Updates the current entry and keeps the mark of one that the app itself has added. */
    fun replace(route: WebRouteState) {
        cancelPendingReplace()
        val fragment = WebRouteStateCodec.encodeFragment(route)
        val currentFragment = window.location.hash
        refusedRoutes.remove(currentFragment)
        if (fragment == currentFragment) return
        try {
            window.history.replaceState(window.history.state, "", fragment)
        } catch (_: Throwable) {
            refusedRoutes[currentFragment] = route
            pendingReplace = window.setTimeout({ replace(route); null }, RETRY_MILLIS)
        }
    }

    /**
     * Call when the browser has moved to another entry: a late update must not overwrite that one.
     * Returns the last route of this entry when the browser had refused to write it into the address.
     */
    fun onEntryOpened(): WebRouteState? {
        cancelPendingReplace()
        return refusedRoutes.remove(window.location.hash)
    }

    private fun cancelPendingReplace() {
        pendingReplace?.let(window::clearTimeout)
        pendingReplace = null
    }

    private companion object {
        /** Marks a history entry with a page of this app before it. */
        const val OPENED_BY_APP = "app"
        const val RETRY_MILLIS = 1_000
    }
}
