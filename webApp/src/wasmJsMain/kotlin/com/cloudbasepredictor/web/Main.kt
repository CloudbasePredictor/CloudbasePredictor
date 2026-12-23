@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.cloudbasepredictor.ui.panes.windowLayout
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.events.Event

internal const val WEB_APP_ROOT_ID: String = "cloudbase-app"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val environment = createWebAppEnvironment()
    ComposeViewport(findWebAppRoot()) {
        var routeState by remember {
            val opened = WebRouteStateCodec.decode(
                fragment = window.location.hash,
                defaultModel = environment.preferences.state.value.forecastModel,
            )
            val started = startRoute(
                route = opened,
                fragment = window.location.hash,
                layout = windowLayout(window.innerWidth.toFloat(), window.innerHeight.toFloat()),
                panes = environment.panePreferences,
            )
            if (started != opened) replaceRoute(started)
            mutableStateOf(started)
        }

        // The page that its Back button is leaving, until the browser has gone back.
        var leftRoute by remember { mutableStateOf<WebRouteState?>(null) }

        DisposableEffect(Unit) {
            val listener: (Event) -> Unit = {
                val opened = WebRouteStateCodec.decode(
                    fragment = window.location.hash,
                    defaultModel = environment.preferences.state.value.forecastModel,
                )
                val left = leftRoute
                leftRoute = null
                routeState = if (left == null) opened else opened.reenteredFrom(left)
                if (routeState != opened) replaceRoute(routeState)
            }
            window.addEventListener("hashchange", listener)
            onDispose {
                window.removeEventListener("hashchange", listener)
                environment.close()
            }
        }

        val navigate = { newState: WebRouteState, isMapMove: Boolean ->
            writeHistory(routeState, newState, isMapMove)
            routeState = newState
        }

        CloudbaseWebApp(
            environment = environment,
            routeState = routeState,
            onNavigate = { navigate(it, false) },
            onMapMove = { navigate(it, true) },
            onBack = { parent ->
                if (window.history.state == null) {
                    // Opened by a link: the entry before this one can be another site.
                    routeState = parent
                    replaceRoute(parent)
                } else if (leftRoute == null) {
                    leftRoute = routeState
                    window.history.back()
                }
            },
        )
    }
}

/**
 * Real navigations (destination/location changes) push a history entry; transient view-state changes
 * (model/mode/day/hour) replace it so Back leaves the screen in one step instead of stepping through every
 * chip tap. Both use the History API rather than assigning `location.hash`, which would also fire
 * `hashchange` and apply the route twice.
 */
private fun writeHistory(previous: WebRouteState, next: WebRouteState, isMapMove: Boolean) {
    if (addsHistoryEntry(previous, next, isMapMove, isMapMoveEntry())) {
        val mark = if (isMapMove) OPENED_BY_MAP_MOVE else OPENED_BY_APP
        window.history.pushState(mark.toJsString(), "", WebRouteStateCodec.encodeFragment(next))
    } else {
        replaceRoute(next)
    }
}

/** Keeps the mark of an entry that the app itself has added. */
private fun replaceRoute(route: WebRouteState) {
    window.history.replaceState(window.history.state, "", WebRouteStateCodec.encodeFragment(route))
}

/** Marks a history entry with a page of this app before it. */
private const val OPENED_BY_APP = "app"

/** The same for a place that the user reached by moving the map. */
private const val OPENED_BY_MAP_MOVE = "map-move"

private fun isMapMoveEntry(): Boolean =
    window.history.state?.unsafeCast<JsString>()?.toString() == OPENED_BY_MAP_MOVE

internal fun findWebAppRoot(): Element = requireNotNull(document.getElementById(WEB_APP_ROOT_ID)) {
    "Missing #$WEB_APP_ROOT_ID application root"
}
