@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
// Detekt cannot see parameters referenced from Kotlin/Wasm js(...) bodies.
@file:Suppress("UnusedParameter")

package com.cloudbasepredictor.web

import kotlinx.browser.window

actual fun copyWebShareUrl(routeState: WebRouteState, onResult: (isCopied: Boolean) -> Unit) {
    val fragment = WebRouteStateCodec.encodeFragment(routeState)
    val url = window.location.href.substringBefore('#') + fragment
    copyBrowserText(url, onResult)
}

actual fun copyWebText(value: String, onResult: (isCopied: Boolean) -> Unit) = copyBrowserText(value, onResult)

actual fun canShareWebLink(): Boolean = hasBrowserShare()

actual fun shareWebLink(title: String, url: String) = shareBrowserLink(title, url)

actual fun openInThisTab(url: String) = assignBrowserLocation(url)

private fun assignBrowserLocation(url: String): Unit = js("void globalThis.location.assign(url)")

private fun hasBrowserShare(): Boolean = js("typeof globalThis.navigator?.share === 'function'")

// A share menu that the user closes rejects the promise; there is nothing to tell them then.
private fun shareBrowserLink(title: String, url: String): Unit = js(
    "void globalThis.navigator.share({ title: title, url: url }).catch(() => {})",
)

// Asked within the click, as Safari wants it. A page without https has no clipboard at all.
private fun copyBrowserText(value: String, onResult: (Boolean) -> Unit): Unit = js(
    """{
        let written;
        try {
            written = Promise.resolve(globalThis.navigator.clipboard.writeText(value));
        } catch (error) {
            written = Promise.reject(error);
        }
        written.then(() => onResult(true), () => onResult(false));
    }""",
)
