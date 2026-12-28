@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:Suppress("TooGenericExceptionCaught")

package com.cloudbasepredictor.web

import kotlinx.browser.window

/**
 * Writes the route into the address bar and the history of the browser. Safari throws after 100 history
 * calls in 10 seconds, which moving the hour slider or the map can reach, and an uncaught error there
 * stops the whole app. What it refuses is kept here and written once it allows it again.
 */
internal class BrowserRouteHistory {
    /** What the browser has refused to write, by the address that the entry still has. */
    private val refusedEntries = mutableMapOf<String, Entry>()
    private var retry: Int? = null
    private var ownHashChanges = 0

    /** False for a page opened by a link: the entry before it can be another site. */
    val hasPageBefore: Boolean get() = currentMark().let { it == OPENED_BY_APP || it == OPENED_BY_MAP_MOVE }

    /**
     * True the first time for an entry that a link, a bookmark or an address typed in has opened. A reload, a
     * restored session, Back and Forward find the mark that this leaves on the entry.
     */
    fun isFirstOpenedByAddress(): Boolean {
        if (currentMark() != null) return false
        try {
            window.history.replaceState(OPENED_BY_ADDRESS.toJsString(), "", window.location.href)
        } catch (_: Throwable) {
            // Safari's limit: a reload then takes the entry for a new one.
        }
        return true
    }

    /**
     * Real navigations (destination/location changes) add a history entry; transient view-state changes
     * (model/mode/day/hour) replace it so Back leaves the screen in one step instead of stepping through
     * every chip tap. All moves of the map in a row share one entry. Both use the History API rather than
     * assigning `location.hash`, which would also fire `hashchange` and apply the route twice.
     */
    fun write(previous: WebRouteState, next: WebRouteState, isMapMove: Boolean) {
        if (addsHistoryEntry(previous, next, isMapMove, currentMark() == OPENED_BY_MAP_MOVE)) {
            push(Entry(next, if (isMapMove) OPENED_BY_MAP_MOVE else OPENED_BY_APP))
        } else {
            replace(next)
        }
    }

    /** Updates the current entry and keeps the mark of one that the app itself has added. */
    fun replace(route: WebRouteState) {
        cancelRetry()
        val address = window.location.hash
        val entry = Entry(route, currentMark())
        refusedEntries.remove(address)
        val fragment = WebRouteStateCodec.encodeFragment(route)
        if (fragment == address && entry.mark == storedMark()) return
        try {
            window.history.replaceState(entry.mark?.toJsString(), "", fragment)
        } catch (_: Throwable) {
            keepForRetry(entry)
        }
    }

    /**
     * Call for each `hashchange`. Returns false for one that [write] has caused itself; the route is known
     * then, and what is refused must stay.
     */
    fun isOpenedByUser(): Boolean {
        if (ownHashChanges > 0) {
            ownHashChanges--
            return false
        }
        // A late update must not overwrite the entry that is open now.
        cancelRetry()
        return true
    }

    /** The last route of the current entry when the browser had refused to write it into the address. */
    fun refusedRoute(): WebRouteState? = refusedEntries[window.location.hash]?.route

    private fun push(entry: Entry) {
        cancelRetry()
        val fragment = WebRouteStateCodec.encodeFragment(entry.route)
        try {
            window.history.pushState(entry.mark?.toJsString(), "", fragment)
            refusedEntries.remove(window.location.hash)
        } catch (_: Throwable) {
            // This adds an entry as well, but without the mark.
            val address = window.location.hash
            window.location.hash = fragment
            if (window.location.hash != address) ownHashChanges++
            keepForRetry(entry)
        }
    }

    private fun keepForRetry(entry: Entry) {
        refusedEntries[window.location.hash] = entry
        retry = window.setTimeout({ replace(entry.route); null }, RETRY_MILLIS)
    }

    private fun cancelRetry() {
        retry?.let(window::clearTimeout)
        retry = null
    }

    private fun currentMark(): String? {
        val refused = refusedEntries[window.location.hash]
        return if (refused != null) refused.mark else storedMark()
    }

    private fun storedMark(): String? = window.history.state?.unsafeCast<JsString>()?.toString()

    private class Entry(val route: WebRouteState, val mark: String?)

    private companion object {
        /** Marks a history entry with a page of this app before it. */
        const val OPENED_BY_APP = "app"

        /** The same for a place that the user reached by moving the map. */
        const val OPENED_BY_MAP_MOVE = "map-move"

        /** An entry without a page of this app before it, which has been seen before. */
        const val OPENED_BY_ADDRESS = "address"
        const val RETRY_MILLIS = 1_000
    }
}
