package com.cloudbasepredictor.web.map

import com.cloudbasepredictor.web.i18n.WebStrings
import kotlinx.browser.document
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLDivElement
import org.w3c.dom.events.Event

/**
 * The message box over the map. A map error stays with its Retry button until the map recovers;
 * short notices, such as the search for the location, come and go in a line above it.
 */
internal class WebMapStatus(private val strings: WebStrings, onRetry: () -> Unit) {
    private val noticeLine = document.createElement("div") as HTMLDivElement
    private val errorLine = document.createElement("div") as HTMLDivElement
    private val retryButton = (document.createElement("button") as HTMLButtonElement).apply {
        type = "button"
        className = "cloudbase-map-retry"
        textContent = strings.actionRetry
        addEventListener("click", { _: Event -> onRetry() })
    }
    private var notice = ""
    private var isNoticeError = false
    private var mapError = ""

    val element: HTMLDivElement = (document.createElement("div") as HTMLDivElement).apply {
        appendChild(noticeLine)
    }

    init {
        render()
    }

    fun showNotice(text: String, isError: Boolean = false) {
        notice = text
        isNoticeError = isError
        render()
    }

    /** Takes [text] away unless another notice has replaced it. */
    fun clearNotice(text: String) {
        if (notice == text) showNotice("")
    }

    fun showMapError(text: String) {
        // A broken map reports every tile; the message and the focus on Retry must survive that.
        if (mapError == text) return
        clearNotice(strings.loadingMap)
        if (mapError.isEmpty()) {
            element.appendChild(errorLine)
            element.appendChild(retryButton)
        }
        mapError = text
        render()
    }

    fun clearMapError() {
        if (mapError.isEmpty()) return
        mapError = ""
        element.removeChild(errorLine)
        element.removeChild(retryButton)
        render()
    }

    private fun render() {
        val isError = isNoticeError || mapError.isNotEmpty()
        noticeLine.textContent = notice
        errorLine.textContent = mapError
        element.className = "cloudbase-map-status" + if (isError) " error" else ""
        element.setAttribute("role", if (isError) "alert" else "status")
        element.style.display = if (notice.isEmpty() && mapError.isEmpty()) "none" else "block"
    }
}
