package com.cloudbasepredictor.ui.screens.about

import com.cloudbasepredictor.shared.generated.resources.Res
import kotlinx.browser.window
import kotlinx.coroutines.await
import org.w3c.fetch.Response

// Res.readBytes would log a deprecation error of the Compose library to the browser console.
internal actual suspend fun readResourceText(path: String): String {
    val response = window.fetch(Res.getUri(path)).await<Response>()
    check(response.ok) { "No $path: status ${response.status}" }
    return response.text().await<JsString>().toString()
}
