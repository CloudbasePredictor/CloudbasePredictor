package com.cloudbasepredictor.web

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import com.cloudbasepredictor.ui.panes.windowLayout
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.events.Event

internal const val WEB_APP_ROOT_ID: String = "cloudbase-app"

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val environment = createWebAppEnvironment()
    val history = BrowserRouteHistory()
    ComposeViewport(findWebAppRoot()) {
        val scope = rememberCoroutineScope()
        var routeState by remember {
            val started = environment.startedRoute(history)
            if (history.isFirstOpenedByAddress()) scope.launch { environment.recordAddressed(started) }
            mutableStateOf(started)
        }

        var addressOpens by remember { mutableStateOf(0) }
        // The page that its Back button is leaving, until the browser has gone back.
        var leftRoute by remember { mutableStateOf<WebRouteState?>(null) }

        DisposableEffect(Unit) {
            val listener: (Event) -> Unit = {
                if (history.isOpenedByUser()) {
                    val refused = history.refusedRoute()
                    val opened = refused ?: environment.addressedRoute()
                    val left = leftRoute
                    leftRoute = null
                    routeState = if (left == null) opened else opened.reenteredFrom(left)
                    addressOpens++
                    if (refused != null || routeState != opened) history.replace(routeState)
                    if (history.isFirstOpenedByAddress()) scope.launch { environment.recordAddressed(opened) }
                }
            }
            window.addEventListener("hashchange", listener)
            onDispose {
                window.removeEventListener("hashchange", listener)
                environment.close()
            }
        }

        LaunchedEffect(Unit) { finishStartup() }

        val navigate = { newState: WebRouteState, isMapMove: Boolean ->
            history.write(routeState, newState, isMapMove)
            routeState = newState
        }

        CloudbaseWebApp(
            environment = environment,
            routeState = routeState,
            addressOpens = addressOpens,
            onNavigate = { navigate(it, false) },
            onMapMove = { navigate(it, true) },
            onBack = { parent ->
                if (!history.hasPageBefore) {
                    // Opened by a link: the entry before this one can be another site.
                    routeState = parent
                    history.replace(parent)
                } else if (leftRoute == null) {
                    leftRoute = routeState
                    window.history.back()
                }
            },
        )
    }
}

private fun WebAppEnvironment.startedRoute(history: BrowserRouteHistory): WebRouteState {
    val opened = addressedRoute()
    val started = startRoute(
        route = opened,
        fragment = window.location.hash,
        layout = windowLayout(window.innerWidth.toFloat(), window.innerHeight.toFloat()),
        panes = panePreferences,
    )
    // A link of favorites is read once: Back or a reload must not offer its places again.
    if (started != opened || SharedFavoritesRoute.isIn(window.location.hash)) history.replace(started)
    return started
}

private fun WebAppEnvironment.addressedRoute(): WebRouteState =
    WebRouteStateCodec.decode(window.location.hash, defaultModel = preferences.forecastModel.value)

/**
 * The app fills the page, so there is nothing for the browser to scroll. Compose lets it pan all the same, and it
 * then cancels a touch as soon as the finger moves, for example on the handle of the map panel.
 */
private fun keepTouchesFromBrowser() {
    val elements = findWebAppRoot().querySelectorAll("*")
    for (index in 0 until elements.length) {
        val canvas = (elements.item(index) as? Element)?.shadowRoot?.querySelector("canvas") as? HTMLCanvasElement
        canvas?.style?.setProperty("touch-action", "none")
    }
}

/**
 * Gives the keyboard to the canvas of the app, as after a click on a chip of the map that opens a sheet: the
 * chip is an element of the page and would keep the focus, so Escape would never reach the sheet.
 */
internal fun focusAppCanvas() {
    val elements = findWebAppRoot().querySelectorAll("*")
    for (index in 0 until elements.length) {
        val canvas = (elements.item(index) as? Element)?.shadowRoot?.querySelector("canvas") as? HTMLCanvasElement
        if (canvas != null) {
            canvas.focus()
            return
        }
    }
}

private suspend fun finishStartup() {
    keepTouchesFromBrowser()
    // The first frame composes the app; the second one follows once that one is on the screen.
    repeat(2) { withFrameNanos {} }
    removeStartupScreen()
}

/** Ends the loading screen of index.html, which from then on leaves the page alone. */
private fun removeStartupScreen() {
    document.getElementById(STARTUP_SCREEN_ID)?.remove()
}

private const val STARTUP_SCREEN_ID = "cloudbase-startup"

internal fun findWebAppRoot(): Element = requireNotNull(document.getElementById(WEB_APP_ROOT_ID)) {
    "Missing #$WEB_APP_ROOT_ID application root"
}
