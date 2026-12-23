@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.cloudbasepredictor.web

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.events.Event

internal const val WEB_APP_ROOT_ID: String = "cloudbase-app"
private const val STARTUP_SCREEN_ID = "cloudbase-startup"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val environment = createWebAppEnvironment()
    ComposeViewport(findWebAppRoot()) {
        var routeState by remember {
            mutableStateOf(
                WebRouteStateCodec.decode(
                    fragment = window.location.hash,
                    defaultModel = environment.preferences.state.value.forecastModel,
                ),
            )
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

        LaunchedEffect(Unit) {
            // The first frame composes the app; the second one follows once that one is on the screen.
            repeat(2) { withFrameNanos {} }
            removeStartupScreen()
        }

        CloudbaseWebApp(
            environment = environment,
            routeState = routeState,
            onNavigate = { newState ->
                val previous = routeState
                routeState = newState
                // Real navigations (destination/location changes) push a history entry; transient
                // view-state changes (model/mode/day/hour) replace it so Back leaves the screen in
                // one step instead of stepping through every chip tap. Both use the History API
                // rather than assigning `location.hash`, which would also fire `hashchange` and
                // double-apply the route we just set here.
                if (isRouteNavigation(previous, newState)) {
                    val fragment = WebRouteStateCodec.encodeFragment(newState)
                    window.history.pushState(OPENED_BY_APP.toJsString(), "", fragment)
                } else {
                    replaceRoute(newState)
                }
            },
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

/** Ends the loading screen of index.html, which from then on leaves the page alone. */
private fun removeStartupScreen() {
    document.getElementById(STARTUP_SCREEN_ID)?.remove()
}

/** Keeps the mark of an entry that the app itself has added. */
private fun replaceRoute(route: WebRouteState) {
    window.history.replaceState(window.history.state, "", WebRouteStateCodec.encodeFragment(route))
}

/** Marks a history entry with a page of this app before it. */
private const val OPENED_BY_APP = "app"

internal fun findWebAppRoot(): Element = requireNotNull(document.getElementById(WEB_APP_ROOT_ID)) {
    "Missing #$WEB_APP_ROOT_ID application root"
}
